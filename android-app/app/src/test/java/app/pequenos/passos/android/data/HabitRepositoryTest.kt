package app.pequenos.passos.android.data

import app.pequenos.passos.android.data.db.AppDatabase
import app.pequenos.passos.android.data.repository.HabitLogRepository
import app.pequenos.passos.android.data.repository.HabitRepository
import app.pequenos.passos.android.data.repository.PreferencesRepository
import app.pequenos.passos.android.data.repository.RecordsRepository
import app.pequenos.passos.android.domain.model.HabitDraft
import app.pequenos.passos.android.domain.model.HabitFrequency
import app.pequenos.passos.android.domain.model.HabitResult
import app.pequenos.passos.android.domain.model.LogDraft
import app.pequenos.passos.android.domain.model.LogOrigin
import app.pequenos.passos.android.domain.model.LogResult
import app.pequenos.passos.android.domain.model.LogStatus
import app.pequenos.passos.android.domain.model.RecordState
import app.pequenos.passos.android.domain.report.Period
import app.pequenos.passos.android.domain.rules.FieldError
import java.math.BigDecimal
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Room em memória com Robolectric (SQLite real) para testar limites, transações e consultas. */
@RunWith(RobolectricTestRunner::class)
class HabitRepositoryTest {
    private val clock = MutableClock(Instant.parse("2026-12-16T12:00:00Z"))
    private lateinit var db: AppDatabase
    private lateinit var habits: HabitRepository
    private lateinit var logs: HabitLogRepository
    private val today = LocalDate.parse("2026-12-16")

    @Before fun setUp() {
        db = inMemoryDatabase()
        habits = HabitRepository(db, clock = clock)
        logs = HabitLogRepository(db, clock = clock)
    }

    @After fun tearDown() = db.close()

    private fun createHabit(name: String = "Ler"): UUID = runBlocking {
        (habits.create(HabitDraft(name = name, goal = BigDecimal("10"), unit = "páginas")) as HabitResult.Saved).habit.id
    }

    private fun draft(status: LogStatus = LogStatus.DONE, date: LocalDate = today, quantity: String? = null) =
        LogDraft(date = date, status = status, quantity = quantity?.let(::BigDecimal))

    @Test fun `creates a habit with defaults and keeps the fields`() = runBlocking {
        val result = habits.create(
            HabitDraft(
                name = "  Ler  ", description = " ", category = "Leitura", unit = "páginas", goal = BigDecimal("10.5"),
                daysOfWeek = setOf(DayOfWeek.MONDAY, DayOfWeek.FRIDAY), preferredTime = LocalTime.of(7, 30),
                reminderEnabled = true, reminderTime = LocalTime.of(7, 0),
            ),
        ) as HabitResult.Saved
        val habit = habits.observeHabit(result.habit.id).first()!!
        assertEquals("Ler", habit.name)
        assertNull(habit.description)
        assertEquals(BigDecimal("10.5"), habit.goal)
        assertEquals(HabitFrequency.SELECTED_DAYS, habit.frequency)
        assertEquals(setOf(DayOfWeek.MONDAY, DayOfWeek.FRIDAY), habit.daysOfWeek)
        assertEquals(today, habit.startDate)
        assertTrue(habit.reminderEnabled)
        assertEquals(LocalTime.of(7, 0), habit.reminderTime)
    }

    @Test fun `seven days are stored as daily`() = runBlocking {
        val saved = habits.create(HabitDraft(name = "x")) as HabitResult.Saved
        assertEquals(HabitFrequency.DAILY, saved.habit.frequency)
        assertTrue(saved.habit.daysOfWeek.isEmpty())
    }

    @Test fun `rejects an invalid habit`() = runBlocking {
        assertEquals(HabitResult.Invalid(listOf(FieldError.NAME_BLANK)), habits.create(HabitDraft(name = "")))
    }

    @Test fun `the free plan without account allows a single active habit`() = runBlocking {
        createHabit()
        assertEquals(HabitResult.LimitReached(1), habits.create(HabitDraft(name = "Outro")))
    }

    @Test fun `archiving frees the limit and unarchiving is limited again`() = runBlocking {
        val first = createHabit()
        habits.archive(first)
        val second = createHabit("Outro")
        assertEquals(HabitResult.LimitReached(1), habits.unarchive(first))
        habits.archive(second)
        assertTrue(habits.unarchive(first) is HabitResult.Saved)
        assertEquals(listOf(first, second), habits.observeHabits().first().map { it.id })
    }

    @Test fun `editing keeps creation data and bumps nothing visible to the plan`() = runBlocking {
        val id = createHabit()
        clock.advanceSeconds(60)
        val updated = habits.update(id, HabitDraft(name = "Ler mais", goal = BigDecimal("20"))) as HabitResult.Saved
        assertEquals("Ler mais", updated.habit.name)
        assertEquals(Instant.parse("2026-12-16T12:00:00Z"), updated.habit.createdAt)
        assertEquals(Instant.parse("2026-12-16T12:01:00Z"), updated.habit.updatedAt)
        assertEquals(HabitResult.NotFound, habits.update(UUID.randomUUID(), HabitDraft(name = "x")))
    }

    @Test fun `deleting a habit removes its logs`() = runBlocking {
        val id = createHabit()
        logs.upsert(id, UUID.randomUUID(), draft())
        assertTrue(habits.delete(id))
        assertFalse(habits.delete(id))
        assertTrue(logs.observeBetween(today, today).first().isEmpty())
    }

    @Test fun `a second log on the same day is refused, and repeating the same id is a correction`() = runBlocking {
        val habit = createHabit()
        val id = UUID.randomUUID()
        val created = logs.upsert(habit, id, draft(LogStatus.NOT_DONE)) as LogResult.Saved
        assertTrue(created.created)
        assertEquals(LogResult.LimitReached(1), logs.upsert(habit, UUID.randomUUID(), draft()))
        val repeated = logs.upsert(habit, id, draft(LogStatus.NOT_DONE)) as LogResult.Saved
        assertFalse(repeated.created)
        assertEquals(1, logs.observeBetween(today, today).first().size)
    }

    @Test fun `correcting a log keeps declaredAt, updates the rest and does not use the limit`() = runBlocking {
        val habit = createHabit()
        val id = UUID.randomUUID()
        val created = (logs.upsert(habit, id, draft(LogStatus.DONE)) as LogResult.Saved).log
        clock.advanceSeconds(3600)
        val corrected = (
            logs.upsert(
                habit, id,
                LogDraft(today, LogStatus.PARTIALLY_DONE, BigDecimal("5"), observation = " Capítulo 2 ", origin = LogOrigin.NOTIFICATION),
            ) as LogResult.Saved
            ).log
        assertEquals(created.declaredAt, corrected.declaredAt)
        assertEquals(created.declaredAt.plusSeconds(3600), corrected.updatedAt)
        assertEquals(LogStatus.PARTIALLY_DONE, corrected.status)
        assertEquals(BigDecimal("5"), corrected.quantity)
        assertEquals("Capítulo 2", corrected.observation)
        assertEquals(LogOrigin.NOTIFICATION, corrected.origin)
    }

    @Test fun `deleting a log frees the day`() = runBlocking {
        val habit = createHabit()
        val id = UUID.randomUUID()
        logs.upsert(habit, id, draft())
        assertTrue(logs.delete(id))
        assertFalse(logs.delete(id))
        assertTrue(logs.upsert(habit, UUID.randomUUID(), draft(LogStatus.NOT_DONE)) is LogResult.Saved)
    }

    @Test fun `moving a log to a day that already has one is refused`() = runBlocking {
        val habit = createHabit()
        val id = UUID.randomUUID()
        logs.upsert(habit, id, draft(date = today))
        logs.upsert(habit, UUID.randomUUID(), draft(date = today.minusDays(1)))
        assertEquals(LogResult.LimitReached(1), logs.upsert(habit, id, draft(date = today.minusDays(1))))
        assertTrue(logs.upsert(habit, id, draft(date = today.minusDays(2))) is LogResult.Saved)
    }

    @Test fun `archived habits accept corrections but not new logs`() = runBlocking {
        val habit = createHabit()
        val id = UUID.randomUUID()
        logs.upsert(habit, id, draft())
        habits.archive(habit)
        assertEquals(LogResult.HabitArchived, logs.upsert(habit, UUID.randomUUID(), draft(date = today.minusDays(1))))
        assertTrue(logs.upsert(habit, id, draft(LogStatus.NOT_DONE)) is LogResult.Saved)
    }

    @Test fun `unknown habits, invalid and far future logs are refused`() = runBlocking {
        val habit = createHabit()
        assertEquals(LogResult.HabitNotFound, logs.upsert(UUID.randomUUID(), UUID.randomUUID(), draft()))
        assertEquals(
            LogResult.Invalid(listOf(FieldError.DATE_TOO_FAR_IN_FUTURE)),
            logs.upsert(habit, UUID.randomUUID(), draft(date = today.plusDays(2))),
        )
        assertEquals(
            LogResult.Invalid(listOf(FieldError.QUANTITY_INVALID)),
            logs.upsert(habit, UUID.randomUUID(), draft(quantity = "-1")),
        )
    }

    @Test fun `a log id belonging to another habit is refused`() = runBlocking {
        val first = createHabit()
        habits.archive(first)
        val second = createHabit("Outro")
        val id = UUID.randomUUID()
        logs.upsert(second, id, draft())
        assertEquals(LogResult.IdInUse, logs.upsert(first, id, draft(date = today.minusDays(1))))
    }

    @Test fun `today lists due habits with their log and the latest state`() = runBlocking {
        val habit = createHabit()
        assertEquals(RecordState.NONE, logs.observeToday(today).first().single().state)
        logs.upsert(habit, UUID.randomUUID(), draft(LogStatus.PARTIALLY_DONE, quantity = "4"))
        val item = logs.observeToday(today).first().single()
        assertEquals(RecordState.PARTIAL, item.state)
        assertEquals(BigDecimal("4"), item.latest!!.quantity)
        // O hábito começou hoje: ontem ele não estava programado.
        assertTrue(logs.observeToday(today.minusDays(1)).first().isEmpty())
    }

    @Test fun `the report reads local data`() = runBlocking {
        val habit = createHabit()
        logs.upsert(habit, UUID.randomUUID(), draft(LogStatus.DONE))
        val report = RecordsRepository(db).observeReport(Period.WEEK, today).first()
        assertEquals(1, report.counts.done)
        assertEquals(100, report.rate)
    }

    @Test fun `the notification preference defaults to on and persists`() = runBlocking {
        val preferences = PreferencesRepository(db)
        assertTrue(preferences.observeOpenDetailsAfterNotification().first())
        preferences.setOpenDetailsAfterNotification(false)
        assertFalse(preferences.observeOpenDetailsAfterNotification().first())
        preferences.setOpenDetailsAfterNotification(true)
        assertTrue(preferences.observeOpenDetailsAfterNotification().first())
    }
}
