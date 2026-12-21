package app.pequenos.passos.android.ui

import app.pequenos.passos.android.data.MutableClock
import app.pequenos.passos.android.data.db.AppDatabase
import app.pequenos.passos.android.data.inMemoryDatabase
import app.pequenos.passos.android.data.repository.HabitLogRepository
import app.pequenos.passos.android.data.repository.HabitRepository
import app.pequenos.passos.android.domain.model.HabitDraft
import app.pequenos.passos.android.domain.model.HabitLog
import app.pequenos.passos.android.domain.model.HabitResult
import app.pequenos.passos.android.domain.model.LogDraft
import app.pequenos.passos.android.domain.model.LogResult
import app.pequenos.passos.android.domain.model.LogStatus
import app.pequenos.passos.android.domain.model.PlanLimits
import app.pequenos.passos.android.domain.model.RecordState
import app.pequenos.passos.android.ui.today.ResultChoice
import app.pequenos.passos.android.ui.today.TodayNotice
import app.pequenos.passos.android.ui.today.TodayUiState
import app.pequenos.passos.android.ui.today.TodayViewModel
import java.math.BigDecimal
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Tela Hoje sobre Room em memória (Robolectric), com o limite do gratuito sem conta (1 registro por hábito por dia). */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class TodayViewModelTest {
    /** Quarta-feira, 16/12/2026. */
    private val clock = MutableClock(Instant.parse("2026-12-16T12:00:00Z"))
    private val today = LocalDate.of(2026, 12, 16)
    private lateinit var db: AppDatabase
    private lateinit var habits: HabitRepository
    private lateinit var logs: HabitLogRepository
    private lateinit var vm: TodayViewModel

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        db = inMemoryDatabase()
        habits = HabitRepository(db, PlanLimits.FREE_NO_ACCOUNT, clock)
        logs = HabitLogRepository(db, PlanLimits.FREE_NO_ACCOUNT, clock)
        vm = TodayViewModel(habits, logs, PlanLimits.FREE_NO_ACCOUNT, clock)
    }

    @After fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    private suspend fun <T> StateFlow<T>.await(predicate: (T) -> Boolean): T = withTimeout(10_000) { first(predicate) }

    /** O estado é montado em outra thread (Room); espera o valor esperado antes de comparar. */
    private suspend fun <T> assertSheet(expected: T, field: (app.pequenos.passos.android.ui.today.DetailSheetState) -> T) {
        runCatching { vm.state.await { it.sheet?.let(field) == expected && it.sheet != null } }
        assertEquals(expected, vm.state.value.sheet?.let(field))
    }

    private suspend fun createHabit(goal: String? = "10", unit: String? = "páginas"): UUID =
        (habits.create(HabitDraft(name = "Leitura", category = "leitura", goal = goal?.let(::BigDecimal), unit = unit, startDate = LocalDate.of(2026, 12, 1))) as HabitResult.Saved).habit.id

    private suspend fun logsOf(habitId: UUID, date: LocalDate = today): List<HabitLog> =
        logs.observeBetween(date, date).first().filter { it.habitId == habitId }

        @Test fun `lists the habits due on the focused day with the week and no record`() = runBlocking {
        val id = createHabit()
        val state = vm.state.await { !it.loading && it.items.isNotEmpty() }
        assertEquals(today, state.selected)
        assertEquals(LocalDate.of(2026, 12, 14), state.week.first())
        assertEquals(LocalDate.of(2026, 12, 20), state.week.last())
        assertEquals(id, state.items.single().habit.id)
        assertEquals(RecordState.NONE, state.items.single().state)
        assertEquals(1, state.summary.none)
        assertEquals(0, state.summary.done)
    }

    @Test fun `check completes the habit with the goal and a second tap deletes the log without a negative result`() = runBlocking {
        val id = createHabit()
        vm.toggle(id)
        val done = vm.state.await { it.items.singleOrNull()?.state == RecordState.DONE }
        val log = logsOf(id).single()
        assertEquals(LogStatus.DONE, log.status)
        assertEquals(0, BigDecimal("10").compareTo(log.quantity))
        assertEquals(1, done.summary.done)
        assertEquals(RecordState.DONE, done.weekStates[2])

        vm.toggle(id)
        vm.state.await { it.items.singleOrNull()?.state == RecordState.NONE }
        assertTrue(logsOf(id).isEmpty())
        // O dia continua sem registro (e não "não realizado").
        assertEquals(RecordState.NONE, vm.state.value.weekStates[2])
    }

    @Test fun `check on a partial record completes the same log without using the limit`() = runBlocking {
        val id = createHabit()
        vm.openDetail(id)
        vm.state.await { it.sheet != null }
        vm.onQuantity("4")
        vm.saveDetail()
        vm.state.await { it.sheet == null && it.items.singleOrNull()?.state == RecordState.PARTIAL }
        val partialId = logsOf(id).single().id

        vm.toggle(id)
        vm.state.await { it.items.singleOrNull()?.state == RecordState.DONE }
        val log = logsOf(id).single()
        assertEquals(partialId, log.id)
        assertNull(vm.state.value.notice)
    }

    @Test fun `check without a goal completes the habit and keeps the observation`() = runBlocking {
        val id = createHabit(goal = null, unit = null)
        vm.toggle(id)
        vm.state.await { it.items.singleOrNull()?.state == RecordState.DONE }
        assertNull(logsOf(id).single().quantity)
    }

    @Test fun `Nao fiz saves a not done record that is distinct from no record`() = runBlocking {
        val id = createHabit()
        vm.openDetail(id)
        vm.state.await { it.sheet != null }
        vm.choose(ResultChoice.NOT_DONE)
        assertSheet("0") { it.quantityText }
        assertSheet(LogStatus.NOT_DONE) { it.status }
        vm.saveDetail()
        val state = vm.state.await { it.sheet == null && it.items.singleOrNull()?.state == RecordState.NOT_DONE }
        assertEquals(1, state.summary.notDone)
        assertEquals(0, state.summary.none)
        assertEquals(RecordState.NOT_DONE, state.weekStates[2])
        assertEquals(LogStatus.NOT_DONE, logsOf(id).single().status)
    }

    @Test fun `detail quantity decides the status and shortcuts fill zero half and the goal`() = runBlocking {
        val id = createHabit()
        vm.openDetail(id)
        vm.state.await { it.sheet != null }
        vm.choose(ResultChoice.PARTIAL)
        assertSheet("5") { it.quantityText }
        assertSheet(LogStatus.PARTIALLY_DONE) { it.status }
        assertSheet(50) { it.percent }
        vm.step(1)
        vm.step(1)
        vm.step(-1)
        assertSheet("6") { it.quantityText }
        vm.onQuantity("10,5")
        assertSheet(LogStatus.DONE) { it.status }
        vm.onQuantity("0")
        assertSheet(LogStatus.NOT_DONE) { it.status }
        vm.onQuantity("7")
        vm.onObservation("  Li no ônibus  ")
        vm.saveDetail()
        vm.state.await { it.sheet == null && it.items.singleOrNull()?.state == RecordState.PARTIAL }
        val log = logsOf(id).single()
        assertEquals(LogStatus.PARTIALLY_DONE, log.status)
        assertEquals(0, BigDecimal("7").compareTo(log.quantity))
        assertEquals("Li no ônibus", log.observation)
    }

    @Test fun `detail without a goal lets the chosen option define the result`() = runBlocking {
        val id = createHabit(goal = null, unit = null)
        vm.openDetail(id)
        vm.state.await { it.sheet != null }
        assertSheet(null) { it.status }
        vm.choose(ResultChoice.PARTIAL)
        assertSheet(LogStatus.PARTIALLY_DONE) { it.status }
        assertSheet("") { it.quantityText }
        vm.saveDetail()
        vm.state.await { it.sheet == null && it.items.singleOrNull()?.state == RecordState.PARTIAL }
        assertNull(logsOf(id).single().quantity)
    }

    @Test fun `saving the detail again updates the same log and does not consume the limit`() = runBlocking {
        val id = createHabit()
        vm.toggle(id)
        vm.state.await { it.items.singleOrNull()?.state == RecordState.DONE }
        val first = logsOf(id).single()

        vm.openDetail(id)
        val sheet = vm.state.await { it.sheet != null }.sheet!!
        assertEquals(first.id, sheet.existing!!.id)
        assertEquals("10", sheet.quantityText)
        assertTrue(sheet.limitApplies)
        vm.onQuantity("3")
        vm.saveDetail()
        vm.state.await { it.sheet == null && it.items.singleOrNull()?.state == RecordState.PARTIAL }
        val updated = logsOf(id).single()
        assertEquals(first.id, updated.id)
        assertEquals(first.declaredAt, updated.declaredAt)
        assertNull(vm.state.value.notice)
    }

    @Test fun `invalid quantity cannot be saved`() = runBlocking {
        val id = createHabit()
        vm.openDetail(id)
        vm.state.await { it.sheet != null }
        vm.onQuantity("1,2,3")
        assertSheet(true) { it.quantityInvalid }
        assertSheet(false) { it.canSave }
        vm.saveDetail()
        assertNotNull(vm.state.value.sheet)
        assertTrue(logsOf(id).isEmpty())
    }

    @Test fun `choosing a past day shows it and records on that day`() = runBlocking {
        val id = createHabit()
        val monday = LocalDate.of(2026, 12, 14)
        vm.selectDay(monday)
        val state = vm.state.await { it.selected == monday && it.items.isNotEmpty() }
        assertTrue(state.isPast)
        vm.toggle(id)
        vm.state.await { it.selected == monday && it.items.singleOrNull()?.state == RecordState.DONE }
        assertEquals(LogStatus.DONE, logsOf(id, monday).single().status)
        assertTrue(logsOf(id, today).isEmpty())
        assertEquals(RecordState.DONE, vm.state.value.weekStates[0])

        vm.backToToday()
        val back = vm.state.await { it.selected == today && it.items.singleOrNull()?.state == RecordState.NONE }
        assertTrue(!back.isPast)
    }

    @Test fun `a habit is not due before it started`() = runBlocking {
        habits.create(HabitDraft(name = "Novo", startDate = LocalDate.of(2026, 12, 15)))
        vm.selectDay(LocalDate.of(2026, 12, 14))
        val state = vm.state.await { it.selected == LocalDate.of(2026, 12, 14) && !it.loading }
        assertTrue(state.items.isEmpty())
        assertTrue(state.hasActiveHabits)
    }

    @Test fun `future days can be viewed but not logged`() = runBlocking {
        val id = createHabit()
        vm.state.await { it.items.isNotEmpty() }
        val tomorrow = today.plusDays(1)
        vm.selectDay(tomorrow)
        val state = vm.state.await { it.selected == tomorrow && it.items.isNotEmpty() }
        assertTrue(state.isFuture)
        vm.toggle(id)
        vm.openDetail(id)
        assertNull(vm.state.value.sheet)
        assertEquals(tomorrow, vm.state.value.selected)
        assertTrue(logs.observeBetween(today, today.plusDays(3)).first().isEmpty())
    }

    @Test fun `toggle reuses the existing log so the limit never refuses what is available`() = runBlocking {
        val id = createHabit()
        vm.toggle(id)
        vm.state.await { it.items.singleOrNull()?.state == RecordState.DONE }
        // Um registro novo no mesmo dia é recusado pelo limite do repositório.
        val another = logs.upsert(id, UUID.randomUUID(), LogDraft(today, LogStatus.DONE))
        assertTrue(another is LogResult.LimitReached)
        // Pela tela, o registro existente é reaproveitado, então nada é recusado nem duplicado.
        vm.toggle(id)
        vm.state.await { it.items.singleOrNull()?.state == RecordState.NONE }
        assertNull(vm.state.value.notice)
    }

    @Test fun `detail saved after the day log was replaced complements the new log instead of hitting the limit`() = runBlocking {
        val id = createHabit()
        vm.toggle(id)
        vm.state.await { it.items.singleOrNull()?.state == RecordState.DONE }
        val existing = logsOf(id).single()
        vm.openDetail(id)
        vm.state.await { it.sheet != null }
        logs.delete(existing.id)
        val rival = logs.upsert(id, UUID.randomUUID(), LogDraft(today, LogStatus.DONE))
        assertTrue(rival is LogResult.Saved)
        // A folha guardava o id antigo; ao salvar, relê o registro do dia e complementa o que existe agora.
        vm.onQuantity("2")
        vm.saveDetail()
        vm.state.await { it.sheet == null && it.items.singleOrNull()?.state == RecordState.PARTIAL }
        val log = logsOf(id).single()
        assertEquals((rival as LogResult.Saved).log.id, log.id)
        assertEquals(0, BigDecimal("2").compareTo(log.quantity))
        assertNull(vm.state.value.notice)
    }

    @Test fun `limit notice from a notification is shown and dismissed`() = runBlocking {
        vm.showLimitNotice()
        assertEquals(TodayNotice.LIMIT_REACHED, vm.state.await { it.notice != null }.notice)
        vm.dismissNotice()
        assertNull(vm.state.await { it.notice == null }.notice)
    }

    @Test fun `open detail for a habit and date selects that day and opens the sheet`() = runBlocking {
        val id = createHabit()
        val monday = LocalDate.of(2026, 12, 14)
        vm.openDetail(id, monday)
        // O dia em foco é recarregado do banco depois de a folha abrir: espera os dois, senão lê o dia anterior.
        val state = vm.state.await { it.sheet != null && it.selected == monday }
        assertEquals(monday, state.selected)
        assertEquals(monday, state.sheet!!.date)
        assertEquals(id, state.sheet!!.habit.id)
        vm.dismissDetail()
        assertNull(vm.state.value.sheet)
    }

    @Test fun `unknown habit does not open the sheet`() = runBlocking {
        createHabit()
        vm.openDetail(UUID.randomUUID())
        vm.state.await { !it.loading }
        assertNull(vm.state.value.sheet)
    }

    @Test fun `empty state tells apart no habits from no habits on the day`() = runBlocking {
        assertTrue(!vm.state.await { !it.loading }.hasActiveHabits)
        habits.create(HabitDraft(name = "Corrida", daysOfWeek = setOf(java.time.DayOfWeek.SUNDAY)))
        val state = vm.state.await { it.hasActiveHabits }
        assertTrue(state.items.isEmpty())
    }

    @Test fun `refresh keeps following today after midnight`() = runBlocking {
        vm.state.await { !it.loading }
        clock.advanceSeconds(24 * 3600)
        vm.refreshToday()
        val state = vm.state.await { it.today == today.plusDays(1) && it.selected == today.plusDays(1) }
        assertEquals(today.plusDays(1), state.selected)
    }

    @Test fun `detail saved after the notification created the day log complements that log`() = runBlocking {
        val id = createHabit()
        vm.openDetail(id)
        vm.state.await { it.sheet != null }
        // Enquanto a folha está aberta, a notificação registra o dia em segundo plano.
        val fromNotification = logs.upsert(id, UUID.randomUUID(), LogDraft(date = today, status = LogStatus.DONE))
        assertTrue(fromNotification is LogResult.Saved)
        vm.onQuantity("4")
        vm.onObservation("Li no ônibus")
        vm.saveDetail()
        vm.state.await { it.sheet == null && it.items.singleOrNull()?.state == RecordState.PARTIAL }
        val log = logsOf(id).single()
        assertEquals((fromNotification as LogResult.Saved).log.id, log.id)
        assertEquals("Li no ônibus", log.observation)
        assertNull(vm.state.value.notice)
    }
}
