package app.pequenos.passos.android.ui

import app.pequenos.passos.android.data.MutableClock
import app.pequenos.passos.android.data.db.AppDatabase
import app.pequenos.passos.android.data.inMemoryDatabase
import app.pequenos.passos.android.data.repository.HabitLogRepository
import app.pequenos.passos.android.data.repository.HabitRepository
import app.pequenos.passos.android.domain.model.HabitDraft
import app.pequenos.passos.android.domain.model.HabitResult
import app.pequenos.passos.android.domain.model.LogDraft
import app.pequenos.passos.android.domain.model.LogResult
import app.pequenos.passos.android.domain.model.LogStatus
import app.pequenos.passos.android.domain.model.PlanLimits
import app.pequenos.passos.android.domain.rules.FieldError
import app.pequenos.passos.android.ui.habits.CategoryChoice
import app.pequenos.passos.android.ui.habits.EditorOutcome
import app.pequenos.passos.android.ui.habits.HabitDetailViewModel
import app.pequenos.passos.android.ui.habits.HabitEditorViewModel
import app.pequenos.passos.android.ui.habits.HabitsNotice
import app.pequenos.passos.android.ui.habits.HabitsViewModel
import java.math.BigDecimal
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** ViewModels dos hábitos sobre Room em memória (Robolectric), com o limite do gratuito sem conta. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class HabitsViewModelsTest {
    private val clock = MutableClock(Instant.parse("2026-12-16T12:00:00Z"))
    private val limits = PlanLimits.FREE_NO_ACCOUNT
    private lateinit var db: AppDatabase
    private lateinit var habits: HabitRepository
    private lateinit var logs: HabitLogRepository

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        db = inMemoryDatabase()
        habits = HabitRepository(db, limits, clock)
        logs = HabitLogRepository(db, limits, clock)
    }

    @After fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    private suspend fun <T> StateFlow<T>.await(predicate: (T) -> Boolean): T =
        withTimeout(10_000) { first(predicate) }

    private fun editor(id: UUID? = null) = HabitEditorViewModel(id, habits)

    private suspend fun createHabit(name: String = "Leitura"): UUID =
        (habits.create(HabitDraft(name = name)) as HabitResult.Saved).habit.id

    @Test fun `editor creates a habit with the typed fields`() = runBlocking {
        val vm = editor()
        vm.onName("Leitura")
        vm.onCategory(CategoryChoice.READING)
        vm.onGoal("10,5")
        vm.onUnit("páginas")
        vm.onToggleDay(DayOfWeek.SUNDAY)
        vm.onReminderEnabled(true)
        vm.onReminderTime(LocalTime.of(7, 30))
        vm.save()
        val state = vm.state.await { it.outcome == EditorOutcome.SAVED }
        assertFalse(state.saving)
        val saved = habits.observeHabit(habits.observeHabits().first().single().id).first()!!
        assertEquals("Leitura", saved.name)
        assertEquals("Leitura", saved.category)
        assertEquals(0, BigDecimal("10.5").compareTo(saved.goal))
        assertEquals("páginas", saved.unit)
        assertEquals(DayOfWeek.entries.toSet() - DayOfWeek.SUNDAY, saved.daysOfWeek)
        assertEquals(LocalTime.of(7, 30), saved.reminderTime)
        assertTrue(saved.reminderEnabled)
    }

    @Test fun `editor shows validation errors in the state and does not save`() = runBlocking {
        val vm = editor()
        vm.onName("   ")
        DayOfWeek.entries.forEach { if (vm.state.value.days.contains(it)) vm.onToggleDay(it) }
        vm.save()
        val state = vm.state.await { it.errors.isNotEmpty() }
        assertEquals(setOf(FieldError.NAME_BLANK, FieldError.NO_DAYS_SELECTED), state.errors)
        assertTrue(habits.observeHabits().first().isEmpty())
        // Editar limpa os erros mostrados.
        vm.onName("Ok")
        assertTrue(vm.state.value.errors.isEmpty())
    }

    @Test fun `editor rejects a goal that is not a number`() = runBlocking {
        val vm = editor()
        vm.onName("Leitura")
        vm.onGoal("dez")
        vm.save()
        assertEquals(setOf(FieldError.GOAL_INVALID), vm.state.await { it.errors.isNotEmpty() }.errors)
        vm.onGoal("0")
        vm.save()
        assertEquals(setOf(FieldError.GOAL_INVALID), vm.state.await { it.errors.isNotEmpty() }.errors)
    }

    @Test fun `editor explains the limit when the free plan already has an active habit`() = runBlocking {
        createHabit()
        val vm = editor()
        vm.onName("Corrida")
        vm.save()
        val state = vm.state.await { it.limitReached != null }
        assertEquals(1, state.limitReached)
        assertEquals(EditorOutcome.NONE, state.outcome)
        assertEquals(1, habits.observeHabits().first().size)
    }

    @Test fun `editor edits an existing habit and keeps the fields it does not show`() = runBlocking {
        val id = (habits.create(
            HabitDraft(name = "Leitura", description = "Antes de dormir", category = "leitura", context = "Quarto"),
        ) as HabitResult.Saved).habit.id
        val vm = editor(id)
        val loaded = vm.state.await { !it.loading }
        assertEquals("Leitura", loaded.name)
        assertEquals(CategoryChoice.READING, loaded.category)
        vm.onName("Ler um pouco")
        vm.save()
        vm.state.await { it.outcome == EditorOutcome.SAVED }
        val saved = habits.observeHabit(id).first()!!
        assertEquals("Ler um pouco", saved.name)
        assertEquals("Antes de dormir", saved.description)
        assertEquals("Quarto", saved.context)
        assertEquals("leitura", saved.category)
    }

    @Test fun `editor reports a habit that no longer exists`() = runBlocking {
        val vm = editor(UUID.randomUUID())
        assertTrue(vm.state.await { !it.loading }.notFound)
    }

    @Test fun `editor deletes the habit and its logs`() = runBlocking {
        val id = createHabit()
        logs.upsert(id, UUID.randomUUID(), LogDraft(LocalDate.parse("2026-12-16"), LogStatus.DONE))
        val vm = editor(id)
        vm.state.await { !it.loading }
        vm.delete()
        vm.state.await { it.outcome == EditorOutcome.DELETED }
        assertTrue(habits.observeHabits().first().isEmpty())
        assertTrue(logs.observeHistory(id).first().isEmpty())
    }

    @Test fun `list separates active and archived habits and exposes the limit`() = runBlocking {
        val first = createHabit("A")
        val vm = HabitsViewModel(habits, limits)
        var state = vm.state.await { !it.loading }
        assertEquals(listOf(first), state.active.map { it.id })
        assertTrue(state.limitReached)
        assertEquals(1, state.activeLimit)

        vm.archive(first)
        state = vm.state.await { it.archived.isNotEmpty() }
        assertTrue(state.active.isEmpty())
        assertFalse(state.limitReached)
        assertEquals(first, state.archived.single().id)
    }

    @Test fun `list refuses to reactivate when the limit is reached and says so`() = runBlocking {
        val archived = createHabit("A")
        habits.archive(archived)
        createHabit("B")
        val vm = HabitsViewModel(habits, limits)
        vm.state.await { !it.loading && it.archived.isNotEmpty() }
        vm.unarchive(archived)
        var state = vm.state.await { it.notice != null }
        assertEquals(HabitsNotice.LIMIT_REACHED_ON_REACTIVATE, state.notice)
        assertEquals(1, state.archived.size)
        vm.dismissNotice()
        state = vm.state.await { it.notice == null }
        assertEquals(1, state.active.size)
    }

    @Test fun `list reactivates an archived habit when there is room`() = runBlocking {
        val id = createHabit()
        habits.archive(id)
        val vm = HabitsViewModel(habits, limits)
        vm.state.await { it.archived.isNotEmpty() }
        vm.unarchive(id)
        val state = vm.state.await { it.active.isNotEmpty() }
        assertTrue(state.archived.isEmpty())
        assertNull(state.notice)
    }

    @Test fun `detail shows the history newest first and archives with a confirmation done by the screen`() = runBlocking {
        val id = createHabit()
        logs.upsert(id, UUID.randomUUID(), LogDraft(LocalDate.parse("2026-12-14"), LogStatus.PARTIALLY_DONE, BigDecimal("5")))
        logs.upsert(id, UUID.randomUUID(), LogDraft(LocalDate.parse("2026-12-15"), LogStatus.NOT_DONE, observation = "Cansaço"))
        logs.upsert(id, UUID.randomUUID(), LogDraft(LocalDate.parse("2026-12-16"), LogStatus.DONE))
        val vm = HabitDetailViewModel(id, habits, logs, limits.activeHabits)
        var state = vm.state.await { !it.loading }
        assertEquals(listOf("2026-12-16", "2026-12-15", "2026-12-14"), state.history.map { it.date.toString() })
        assertNull(state.history[0].quantity)
        assertEquals("Cansaço", state.history[1].observation)

        vm.archive()
        state = vm.state.await { it.habit?.isArchived == true }
        assertEquals(3, state.history.size) // arquivado continua consultável
        vm.unarchive()
        assertFalse(vm.state.await { it.habit?.isArchived == false }.habit!!.isArchived)
    }

    @Test fun `detail reactivation respects the limit`() = runBlocking {
        val archived = createHabit("A")
        habits.archive(archived)
        createHabit("B")
        val vm = HabitDetailViewModel(archived, habits, logs, limits.activeHabits)
        vm.state.await { !it.loading }
        vm.unarchive()
        val state = vm.state.await { it.notice != null }
        assertEquals(HabitsNotice.LIMIT_REACHED_ON_REACTIVATE, state.notice)
        assertTrue(state.habit!!.isArchived)
    }

    @Test fun `detail of a missing habit has no habit`() = runBlocking {
        val vm = HabitDetailViewModel(UUID.randomUUID(), habits, logs, 1)
        assertNull(vm.state.await { !it.loading }.habit)
    }

    @Test fun `archived habit does not accept new logs but history stays`() = runBlocking {
        val id = createHabit()
        habits.archive(id)
        val result = logs.upsert(id, UUID.randomUUID(), LogDraft(LocalDate.parse("2026-12-16"), LogStatus.DONE))
        assertEquals(LogResult.HabitArchived, result)
        assertNotNull(habits.observeHabit(id).first())
    }
}
