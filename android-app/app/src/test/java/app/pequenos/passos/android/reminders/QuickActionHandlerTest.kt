package app.pequenos.passos.android.reminders

import app.pequenos.passos.android.data.MutableClock
import app.pequenos.passos.android.data.db.AppDatabase
import app.pequenos.passos.android.data.inMemoryDatabase
import app.pequenos.passos.android.data.repository.HabitLogRepository
import app.pequenos.passos.android.data.repository.HabitRepository
import app.pequenos.passos.android.domain.model.HabitDraft
import app.pequenos.passos.android.domain.model.HabitResult
import app.pequenos.passos.android.domain.model.LogDraft
import app.pequenos.passos.android.domain.model.LogOrigin
import app.pequenos.passos.android.domain.model.LogResult
import app.pequenos.passos.android.domain.model.LogStatus
import app.pequenos.passos.android.ui.today.TodayRoutes
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class QuickActionHandlerTest {
    private val clock = MutableClock(Instant.parse("2026-12-16T20:00:00Z"))
    private val alarms = FakeAlarms()
    private val notifier = FakeNotifier()
    private val today = LocalDate.parse("2026-12-16")
    private var openDetails = true
    private var choicePending = false
    private lateinit var db: AppDatabase
    private lateinit var logs: HabitLogRepository
    private lateinit var habits: HabitRepository
    private lateinit var scheduler: ReminderScheduler
    private lateinit var handler: QuickActionHandler
    private lateinit var id: UUID

    @Before fun setUp() {
        db = inMemoryDatabase()
        val reminderHabits = RoomReminderHabits(db.habitDao())
        scheduler = ReminderScheduler(reminderHabits, alarms, notifier, { openDetails }, clock)
        habits = HabitRepository(db, clock = clock, changes = scheduler)
        logs = HabitLogRepository(db, clock = clock)
        handler = QuickActionHandler(reminderHabits, logs, notifier, { openDetails }, { choicePending })
        id = runBlocking {
            (habits.create(HabitDraft(name = "Leitura", reminderEnabled = true, reminderTime = LocalTime.of(20, 0))) as HabitResult.Saved).habit.id
        }
    }

    @After fun tearDown() = db.close()

    private fun record(action: QuickAction, interactive: Boolean = true, date: LocalDate = today) =
        runBlocking { handler.record(action, id, date, interactive) }

    private fun dayLogs(date: LocalDate = today) = runBlocking { logs.logsOn(id, date) }

    @Test fun pendingChoiceRefusesTheActionWithANeutralNoticeAndCreatesNothing() {
        choicePending = true
        for (action in QuickAction.values()) {
            assertEquals(QuickActionOutcome.ChoiceRequired, record(action, interactive = false))
        }
        assertTrue(dayLogs().isEmpty())
        assertEquals("choice", notifier.visible[id])
        // Aberto no aplicativo, a porta de entrada mostra a escolha; também não registra e não precisa de rota.
        assertEquals(QuickActionOutcome.ChoiceRequired, record(QuickAction.DONE, interactive = true))
        assertTrue(dayLogs().isEmpty())
        assertEquals(null, QuickActionOutcome.ChoiceRequired.route)
    }

    @Test fun afterTheChoiceTheActionRecordsAgain() {
        choicePending = true
        record(QuickAction.DONE, interactive = false)
        choicePending = false
        assertTrue(record(QuickAction.DONE) is QuickActionOutcome.Saved)
        assertEquals(1, dayLogs().size)
    }

    @Test fun doneCreatesOnePersistentLogWithNotificationOrigin() {
        val outcome = record(QuickAction.DONE)
        val saved = dayLogs().single()
        assertEquals(LogStatus.DONE, saved.status)
        assertEquals(LogOrigin.NOTIFICATION, saved.origin)
        assertEquals(today, saved.date)
        assertEquals(QuickActionOutcome.Saved(TodayRoutes.detail(id, today)), outcome)
    }

    @Test fun notDoneIsExplicitAndDistinctFromNoRecord() {
        record(QuickAction.NOT_DONE)
        assertEquals(LogStatus.NOT_DONE, dayLogs().single().status)
    }

    @Test fun repeatedTapsNeverCreateDuplicates() {
        record(QuickAction.DONE)
        val second = record(QuickAction.DONE)
        val third = record(QuickAction.DONE, interactive = false)
        assertEquals(QuickActionOutcome.AlreadyHandled, second)
        assertEquals(QuickActionOutcome.AlreadyHandled, third)
        assertEquals(1, dayLogs().size)
    }

    @Test fun aStaleNotDoneAfterDoneDoesNotOverwriteTheResult() {
        record(QuickAction.DONE)
        record(QuickAction.NOT_DONE)
        assertEquals(LogStatus.DONE, dayLogs().single().status)
    }

    @Test fun concurrentTapsStillCreateASingleLog() {
        runBlocking {
            val jobs = List(6) { async(Dispatchers.IO) { handler.record(QuickAction.DONE, id, today, true) } }
            jobs.forEach { it.await() }
        }
        assertEquals(1, dayLogs().size)
    }

    @Test fun routeFollowsThePreference() {
        openDetails = true
        assertEquals(TodayRoutes.detail(id, today), record(QuickAction.DONE).route)
        // Preferência desligada: salva e encerra, sem rota.
        val other = today.minusDays(1)
        openDetails = false
        val off = record(QuickAction.NOT_DONE, date = other)
        assertEquals(QuickActionOutcome.Saved(null), off)
        assertEquals(1, dayLogs(other).size)
    }

    @Test fun backgroundActionNeverAsksToOpenTheApp() {
        assertEquals(QuickActionOutcome.Saved(null), record(QuickAction.DONE, interactive = false))
    }

    @Test fun actionDismissesTheNotification() {
        runBlocking { scheduler.onAlarm(id, today, snoozed = false) }
        assertTrue(notifier.visible.containsKey(id))
        record(QuickAction.DONE)
        assertFalse(notifier.visible.containsKey(id))
    }

    @Test fun limitReachedKeepsTheExistingLogAndOpensItWithAnExplanation() {
        val existing = runBlocking {
            val result = logs.upsert(id, UUID.randomUUID(), LogDraft(today, LogStatus.PARTIALLY_DONE)) as LogResult.Saved
            result.log
        }
        val outcome = record(QuickAction.NOT_DONE)
        assertEquals(QuickActionOutcome.LimitReached(TodayRoutes.detail(id, today, limitReached = true)), outcome)
        val after = dayLogs().single()
        assertEquals(existing.id, after.id)
        assertEquals(LogStatus.PARTIALLY_DONE, after.status)
        assertTrue(TodayRoutes.detail(id, today, limitReached = true).endsWith("?limit=true"))
    }

    @Test fun limitReachedInTheBackgroundReplacesTheNotificationWithANeutralNotice() {
        runBlocking { logs.upsert(id, UUID.randomUUID(), LogDraft(today, LogStatus.DONE)) }
        val outcome = record(QuickAction.DONE, interactive = false)
        assertEquals(QuickActionOutcome.LimitReached(null), outcome)
        assertEquals("limit:$today", notifier.visible[id])
        assertEquals(1, dayLogs().size)
    }

    @Test fun snoozeCreatesNoLog() {
        runBlocking { scheduler.onAlarm(id, today, snoozed = false) }
        runBlocking { scheduler.snooze(id, today) }
        assertTrue(dayLogs().isEmpty())
        assertEquals(1, alarms.snoozes.size)
    }

    @Test fun actionOnADeletedOrArchivedHabitDoesNothingHarmful() {
        runBlocking { habits.delete(id) }
        assertEquals(QuickActionOutcome.HabitUnavailable, record(QuickAction.DONE))
        val again = runBlocking { (habits.create(HabitDraft(name = "Outro")) as HabitResult.Saved).habit.id }
        runBlocking { habits.archive(again) }
        assertEquals(QuickActionOutcome.HabitUnavailable, runBlocking { handler.record(QuickAction.DONE, again, today, true) })
        assertTrue(runBlocking { logs.logsOn(again, today) }.isEmpty())
    }

    @Test fun eachReminderDayHasItsOwnKey() {
        assertNotEquals(QuickActionHandler.logId(id, today), QuickActionHandler.logId(id, today.minusDays(1)))
        assertEquals(QuickActionHandler.logId(id, today), QuickActionHandler.logId(id, today))
    }
}
