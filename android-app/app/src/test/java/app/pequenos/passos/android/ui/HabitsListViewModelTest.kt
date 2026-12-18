package app.pequenos.passos.android.ui

import app.pequenos.passos.android.data.MutableClock
import app.pequenos.passos.android.data.db.AppDatabase
import app.pequenos.passos.android.data.inMemoryDatabase
import app.pequenos.passos.android.data.repository.HabitChangeListener
import app.pequenos.passos.android.data.repository.HabitRepository
import app.pequenos.passos.android.domain.model.HabitDraft
import app.pequenos.passos.android.domain.model.HabitResult
import app.pequenos.passos.android.domain.model.PlanLimits
import app.pequenos.passos.android.domain.rules.FieldError
import app.pequenos.passos.android.ui.habits.HabitsUiState
import app.pequenos.passos.android.ui.habits.HabitsViewModel
import java.math.BigDecimal
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Edição rápida e modo "Remover vários" da lista de hábitos. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class HabitsListViewModelTest {
    private val clock = MutableClock(Instant.parse("2026-12-16T12:00:00Z"))
    private val notified = mutableListOf<UUID>()
    private lateinit var db: AppDatabase
    private lateinit var habits: HabitRepository
    private lateinit var vm: HabitsViewModel

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        db = inMemoryDatabase()
        habits = HabitRepository(db, PlanLimits.FREE_NO_ACCOUNT, clock, HabitChangeListener { notified += it })
        vm = HabitsViewModel(habits, PlanLimits.FREE_NO_ACCOUNT)
    }

    @After fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    private suspend fun awaitState(predicate: (HabitsUiState) -> Boolean): HabitsUiState =
        withTimeout(10_000) { vm.state.first { !it.loading && predicate(it) } }

    private suspend fun create(name: String, archive: Boolean = false, draft: HabitDraft = HabitDraft(name = name)): UUID {
        val id = (habits.create(draft) as HabitResult.Saved).habit.id
        if (archive) habits.archive(id)
        return id
    }

    @Test fun `quick edit toggles a weekday and reschedules reminders`() = runBlocking {
        val id = create("Leitura", draft = HabitDraft(name = "Leitura", reminderEnabled = true, reminderTime = LocalTime.of(8, 0)))
        notified.clear()
        vm.quickToggleDay(id, DayOfWeek.SUNDAY)
        val habit = awaitState { s -> s.active.single().daysOfWeek.size == 6 }.active.single()
        assertEquals(DayOfWeek.entries.toSet() - DayOfWeek.SUNDAY, habit.daysOfWeek)
        assertEquals(listOf(id), notified)
        // Os campos que o card não mostra continuam como estavam.
        assertTrue(habit.reminderEnabled)
        assertEquals(LocalTime.of(8, 0), habit.reminderTime)
        assertNull(vm.state.value.quickError)
    }

    @Test fun `quick edit refuses to remove the last weekday`() = runBlocking {
        val id = create("Leitura", draft = HabitDraft(name = "Leitura", daysOfWeek = setOf(DayOfWeek.MONDAY)))
        notified.clear()
        vm.quickToggleDay(id, DayOfWeek.MONDAY)
        val state = awaitState { it.quickError != null }
        assertEquals(FieldError.NO_DAYS_SELECTED, state.quickError?.error)
        assertEquals(id, state.quickError?.habitId)
        assertEquals(setOf(DayOfWeek.MONDAY), state.active.single().daysOfWeek)
        assertTrue(notified.isEmpty())
    }

    @Test fun `quick edit sets, clears and validates the goal`() = runBlocking {
        val id = create("Leitura")
        vm.quickSetGoal(id, "10,5")
        assertEquals(0, BigDecimal("10.5").compareTo(awaitState { it.active.single().goal != null }.active.single().goal))
        assertEquals(1, notified.count { it == id } - 1)

        vm.quickSetGoal(id, "dez")
        assertEquals(FieldError.GOAL_INVALID, awaitState { it.quickError != null }.quickError?.error)
        vm.quickSetGoal(id, "0")
        assertEquals(FieldError.GOAL_INVALID, awaitState { it.quickError != null }.quickError?.error)
        assertEquals(0, BigDecimal("10.5").compareTo(vm.state.value.active.single().goal))

        vm.dismissQuickError()
        vm.quickSetGoal(id, "  ")
        assertNull(awaitState { it.active.single().goal == null }.active.single().goal)
        assertNull(vm.state.value.quickError)
    }

    @Test fun `entering and cancelling the selection mode clears the selection`() = runBlocking {
        val a = create("A")
        assertFalse(awaitState { true }.selecting)
        vm.startSelecting()
        vm.toggleSelected(a)
        assertEquals(1, awaitState { it.selecting && it.selectedCount == 1 }.selectedCount)
        vm.cancelSelecting()
        val state = awaitState { !it.selecting }
        assertTrue(state.selected.isEmpty())
        // Fora do modo, tocar não seleciona.
        vm.toggleSelected(a)
        assertTrue(awaitState { true }.selected.isEmpty())
    }

    @Test fun `toggling selects and unselects and counts, with no delete while empty`() = runBlocking {
        val a = create("A", archive = true)
        val b = create("B")
        vm.startSelecting()
        val empty = awaitState { it.selecting }
        assertEquals(0, empty.selectedCount)
        assertFalse(empty.canDelete)

        vm.toggleSelected(a)
        vm.toggleSelected(b)
        val two = awaitState { it.selectedCount == 2 }
        assertTrue(two.canDelete)
        vm.toggleSelected(a)
        val one = awaitState { it.selectedCount == 1 }
        assertEquals(setOf(b), one.selected)
        vm.toggleSelected(b)
        assertFalse(awaitState { it.selectedCount == 0 }.canDelete)
    }

    @Test fun `deleting with nothing selected removes nothing`() = runBlocking {
        create("A")
        vm.startSelecting()
        vm.deleteSelected()
        assertEquals(1, awaitState { it.selecting }.active.size)
        assertEquals(1, habits.observeHabits().first().size)
    }

    @Test fun `confirmed deletion removes every selected habit, notifies reminders and leaves the mode`() = runBlocking {
        val archived = create("Arquivado", archive = true)
        val kept = create("Mantido", archive = true)
        val active = create("Ativo")
        notified.clear()
        vm.startSelecting()
        vm.toggleSelected(archived)
        vm.toggleSelected(active)
        awaitState { it.selectedCount == 2 }
        vm.deleteSelected()
        // O Room reemite a lista de forma assíncrona; espera os dois refletirem a exclusão.
        val state = awaitState { !it.selecting && (it.active + it.archived).size == 1 }
        assertEquals(listOf(kept), (state.active + state.archived).map { it.id })
        assertEquals(setOf(archived, active), notified.toSet())
        assertTrue(state.selected.isEmpty())
    }

    @Test fun `a single habit can be deleted from its card`() = runBlocking {
        val id = create("A")
        vm.delete(id)
        assertTrue(awaitState { it.active.isEmpty() }.archived.isEmpty())
        assertEquals(listOf(id), notified.filter { it == id }.distinct())
    }
}
