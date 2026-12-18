package app.pequenos.passos.android.ui

import app.pequenos.passos.android.data.MutableClock
import app.pequenos.passos.android.data.db.AppDatabase
import app.pequenos.passos.android.data.inMemoryDatabase
import app.pequenos.passos.android.data.repository.HabitLogRepository
import app.pequenos.passos.android.data.repository.HabitRepository
import app.pequenos.passos.android.data.repository.RecordsRepository
import app.pequenos.passos.android.domain.model.HabitDraft
import app.pequenos.passos.android.domain.model.HabitResult
import app.pequenos.passos.android.domain.model.LogDraft
import app.pequenos.passos.android.domain.model.LogStatus
import app.pequenos.passos.android.domain.model.PlanLimits
import app.pequenos.passos.android.domain.model.RecordState
import app.pequenos.passos.android.domain.report.Period
import app.pequenos.passos.android.ui.records.RecordsUiState
import app.pequenos.passos.android.ui.records.RecordsViewModel
import java.time.Instant
import java.time.LocalDate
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

/** Registros sobre Room em memória. Quarta-feira, 16/12/2026; a semana vai de 14 a 20/12. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class RecordsViewModelTest {
    private val clock = MutableClock(Instant.parse("2026-12-16T12:00:00Z"))
    private val today = LocalDate.of(2026, 12, 16)
    private val limits = PlanLimits(activeHabits = 5, logsPerHabitPerDay = 1)
    private lateinit var db: AppDatabase
    private lateinit var habits: HabitRepository
    private lateinit var logs: HabitLogRepository
    private lateinit var vm: RecordsViewModel

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        db = inMemoryDatabase()
        habits = HabitRepository(db, limits, clock)
        logs = HabitLogRepository(db, limits, clock)
        vm = RecordsViewModel(habits, RecordsRepository(db), clock)
    }

    @After fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    private suspend fun await(predicate: (RecordsUiState) -> Boolean): RecordsUiState =
        withTimeout(10_000) { vm.state.first { !it.loading && predicate(it) } }

    private suspend fun createHabit(name: String, start: LocalDate = LocalDate.of(2026, 12, 1)): UUID =
        (habits.create(HabitDraft(name = name, category = "leitura", startDate = start)) as HabitResult.Saved).habit.id

    private suspend fun log(habit: UUID, date: LocalDate, status: LogStatus) {
        logs.upsert(habit, UUID.randomUUID(), LogDraft(date, status))
    }

    @Test fun `starts on the week period with no habit filter`() = runBlocking {
        vm.state.value // inicia a coleta
        createHabit("Leitura")
        val state = await { it.report != null }
        assertEquals(Period.WEEK, state.period)
        assertNull(state.selected)
        assertEquals(LocalDate.of(2026, 12, 14), state.report!!.start)
        assertEquals(7, state.report!!.buckets.size)
    }

    @Test fun `switching the period changes the buckets`() = runBlocking {
        createHabit("Leitura")
        val collector = vm.state
        await { it.report != null }
        vm.selectPeriod(Period.MONTH)
        assertEquals(31, await { it.period == Period.MONTH && it.report?.period == Period.MONTH }.report!!.buckets.size)
        vm.selectPeriod(Period.YEAR)
        assertEquals(12, await { it.report?.period == Period.YEAR }.report!!.buckets.size)
        vm.selectPeriod(Period.WEEK)
        assertEquals(7, await { it.report?.period == Period.WEEK }.report!!.buckets.size)
        assertNotNull(collector)
    }

    @Test fun `counts done and partial days and computes the rate over considered days`() = runBlocking {
        val id = createHabit("Leitura")
        log(id, today, LogStatus.DONE)
        log(id, today.minusDays(1), LogStatus.PARTIALLY_DONE)
        val report = await { it.report?.counts?.done == 1 && it.report.counts.partial == 1 }.report!!
        // Seg 14 (sem registro), ter 15 (parcial), qua 16 (completo): 3 dias considerados.
        assertEquals(3, report.total)
        assertEquals(1, report.counts.none)
        assertEquals(33, report.rate)
        assertEquals(RecordState.DONE, report.recent.first().state)
    }

    @Test fun `days without a log are not failures and no rate appears without considered days`() = runBlocking {
        createHabit("Futuro", start = LocalDate.of(2026, 12, 30))
        val state = await { it.report != null }
        assertEquals(0, state.report!!.total)
        assertNull(state.report!!.rate)
        assertTrue(state.periodIsEmpty)
        assertEquals(0, state.report!!.counts.notDone)

        val habit = createHabit("Leitura")
        val other = await { it.report?.total != 0 }
        assertEquals(0, other.report!!.counts.notDone)
        assertEquals(0, other.report!!.counts.done)
        assertNotNull(habit)
    }

    @Test fun `filters by habit and returns to all habits`() = runBlocking {
        val reading = createHabit("Leitura")
        val walking = createHabit("Caminhada")
        log(reading, today, LogStatus.DONE)
        assertEquals(1, await { it.report?.counts?.done == 1 }.report!!.counts.done)
        vm.selectHabit(walking)
        val filtered = await { it.selected == walking && it.report != null }
        assertEquals(0, filtered.report!!.counts.done)
        assertEquals("Caminhada", filtered.selectedHabit?.name)
        vm.selectHabit(reading)
        assertEquals(1, await { it.selected == reading && it.report?.counts?.done == 1 }.report!!.counts.done)
        vm.selectHabit(null)
        assertEquals(1, await { it.selected == null && it.report?.counts?.done == 1 }.report!!.counts.done)
    }

    @Test fun `archived habits leave the chips and the report and reset the filter`() = runBlocking {
        val reading = createHabit("Leitura")
        val walking = createHabit("Caminhada")
        log(reading, today, LogStatus.DONE)
        vm.selectHabit(reading)
        await { it.selected == reading && it.report?.counts?.done == 1 }
        habits.archive(reading)
        val state = await { it.habits.size == 1 }
        assertEquals(listOf(walking), state.habits.map { it.id })
        assertNull(state.selected)
        assertEquals(0, state.report!!.counts.done)
    }

    @Test fun `legend has the four states in a fixed order`() = runBlocking {
        createHabit("Leitura")
        val legend = await { it.report != null }.legend
        assertEquals(listOf(RecordState.DONE, RecordState.PARTIAL, RecordState.NOT_DONE, RecordState.NONE), legend.map { it.state })
        assertFalse(legend.isEmpty())
    }

    @Test fun `without active habits there is nothing to chart`() = runBlocking {
        val state = await { true }
        assertFalse(state.hasActiveHabits)
    }
}
