package app.pequenos.passos.android.ui

import app.pequenos.passos.android.data.MutableClock
import app.pequenos.passos.android.data.db.AccountPlanLimits
import app.pequenos.passos.android.data.db.AccountPlanState
import app.pequenos.passos.android.data.db.AppDatabase
import app.pequenos.passos.android.data.db.SyncMetaEntity
import app.pequenos.passos.android.data.inMemoryDatabase
import app.pequenos.passos.android.data.repository.HabitLogRepository
import app.pequenos.passos.android.data.repository.HabitRepository
import app.pequenos.passos.android.data.repository.PreferencesRepository
import app.pequenos.passos.android.domain.model.HabitDraft
import app.pequenos.passos.android.domain.model.HabitResult
import app.pequenos.passos.android.domain.model.LogDraft
import app.pequenos.passos.android.domain.model.LogResult
import app.pequenos.passos.android.domain.model.LogStatus
import app.pequenos.passos.android.domain.model.PlanLimits
import app.pequenos.passos.android.ui.habits.HabitDetailViewModel
import app.pequenos.passos.android.ui.habits.HabitsViewModel
import app.pequenos.passos.android.ui.more.MoreViewModel
import app.pequenos.passos.android.ui.today.TodayViewModel
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Plano e limites da conta: o que a API informa em `account` passa a valer no aparelho, nas regras e nas telas. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class PlanFollowsAccountTest {
    private val clock = MutableClock(Instant.parse("2026-12-16T12:00:00Z"))
    private val day = LocalDate.of(2026, 12, 16)
    private lateinit var db: AppDatabase
    private lateinit var limits: AccountPlanLimits
    private lateinit var habits: HabitRepository
    private lateinit var logs: HabitLogRepository

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        db = inMemoryDatabase()
        limits = AccountPlanLimits(db.syncMetaDao())
        habits = HabitRepository(db, limits, clock, accountMode = true)
        logs = HabitLogRepository(db, limits, clock, accountMode = true)
    }

    @After fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    private suspend fun savePlan(premium: Boolean) {
        val plan = if (premium) PlanLimits.PREMIUM else PlanLimits.FREE
        db.syncMetaDao().put(
            SyncMetaEntity(plan = if (premium) "PREMIUM" else "FREE", activeHabitsLimit = plan.activeHabits, dailyLogsLimit = plan.logsPerHabitPerDay),
        )
    }

    private suspend fun newHabit(name: String): UUID = (habits.create(HabitDraft(name = name)) as HabitResult.Saved).habit.id

    private suspend fun log(habit: UUID) = logs.upsert(habit, UUID.randomUUID(), LogDraft(date = day, status = LogStatus.DONE))

    @Test fun withoutAPlanTheFreeLimitsApply() = runBlocking {
        val habit = newHabit("Leitura")
        assertTrue(habits.create(HabitDraft(name = "Outro")) is HabitResult.LimitReached)
        assertTrue(log(habit) is LogResult.Saved)
        assertTrue(log(habit) is LogResult.LimitReached)
    }

    @Test fun premiumFromTheAccountRaisesBothLimitsLocally() = runBlocking {
        savePlan(premium = true)
        val ids = (1..30).map { newHabit("Hábito $it") }
        assertTrue(habits.create(HabitDraft(name = "31")) is HabitResult.LimitReached)
        repeat(5) { assertTrue(log(ids.first()) is LogResult.Saved) }
        assertTrue(log(ids.first()) is LogResult.LimitReached)
    }

    @Test fun backToFreeTheLimitsDropAndNothingExistingIsDeleted() = runBlocking {
        savePlan(premium = true)
        val ids = (1..3).map { newHabit("Hábito $it") }
        repeat(2) { log(ids.first()) }
        savePlan(premium = false)
        assertTrue(log(ids.first()) is LogResult.LimitReached)
        assertTrue(habits.create(HabitDraft(name = "Novo")) is HabitResult.LimitReached)
        assertEquals(2, logs.logsOn(ids.first(), day).size)
        assertEquals(3, habits.observeHabits().first().size)
    }

    @Test fun planStateReadsPremiumHiddenCountAndRemovalDate() {
        val removal = Instant.parse("2027-03-18T10:00:00Z")
        val state = AccountPlanState.of(SyncMetaEntity(plan = "FREE", activeHabitsLimit = 1, dailyLogsLimit = 1, activeHabitChoicePending = true, hiddenHabitCount = 2, removalAt = removal))
        assertFalse(state.premium)
        assertTrue(state.choicePending)
        assertEquals(2, state.hiddenHabitCount)
        assertEquals(removal, state.removalAt)
        assertEquals(AccountPlanState(), AccountPlanState.of(null))
        assertTrue(AccountPlanState.of(SyncMetaEntity(plan = "PREMIUM", activeHabitsLimit = 30, dailyLogsLimit = 5)).premium)
    }

    // As telas acompanham a mudança sem refazer os ViewModels.

    @Test fun habitsScreenLimitFollowsThePlanFlow() = runBlocking {
        val flow = MutableStateFlow(PlanLimits.FREE)
        val vm = HabitsViewModel(habits, flow)
        assertEquals(1, withTimeout(10_000) { vm.state.first { !it.loading } }.activeLimit)
        flow.value = PlanLimits.PREMIUM
        assertEquals(30, withTimeout(10_000) { vm.state.first { it.activeLimit == 30 } }.activeLimit)
    }

    @Test fun todayLogLimitFollowsThePlanFlow() = runBlocking {
        val flow = MutableStateFlow(PlanLimits.FREE)
        val vm = TodayViewModel(habits, logs, flow, clock)
        assertEquals(1, withTimeout(10_000) { vm.state.first { !it.loading } }.logLimit)
        flow.value = PlanLimits.PREMIUM
        assertEquals(5, withTimeout(10_000) { vm.state.first { it.logLimit == 5 } }.logLimit)
    }

    @Test fun moreShowsPremiumAndTheLiveLimit() = runBlocking {
        val flow = MutableStateFlow(PlanLimits.FREE)
        val premium = MutableStateFlow(false)
        val vm = MoreViewModel(habits, PreferencesRepository(db), flow, premium)
        assertFalse(withTimeout(10_000) { vm.state.first { !it.loading } }.premium)
        flow.value = PlanLimits.PREMIUM
        premium.value = true
        val s = withTimeout(10_000) { vm.state.first { it.premium } }
        assertEquals(30, s.activeLimit)
    }

    @Test fun habitDetailLimitFollowsThePlanFlow() = runBlocking {
        val id = newHabit("Leitura")
        val flow = MutableStateFlow(1)
        val vm = HabitDetailViewModel(id, habits, logs, flow)
        assertEquals(1, withTimeout(10_000) { vm.state.first { !it.loading } }.activeLimit)
        flow.value = 30
        assertEquals(30, withTimeout(10_000) { vm.state.first { it.activeLimit == 30 } }.activeLimit)
    }

    @Test fun todayShowsEveryLogOfTheDayInPremiumAndActsOnlyOnTheLatestOne() = runBlocking {
        savePlan(premium = true)
        val habit = newHabit("Leitura")
        // Dois registros do dia, por exemplo criados na web.
        assertTrue(log(habit) is LogResult.Saved)
        assertTrue(log(habit) is LogResult.Saved)
        val vm = TodayViewModel(habits, logs, MutableStateFlow(PlanLimits.PREMIUM), clock)
        val item = withTimeout(10_000) { vm.state.first { !it.loading && it.items.isNotEmpty() } }.items.single()
        assertEquals(2, item.logs.size)
        // Desmarcar atua só no registro mais recente (o outro fica) e nenhuma ação da tela cria um terceiro.
        vm.toggle(habit)
        withTimeout(10_000) { vm.state.first { it.items.singleOrNull()?.logs?.size == 1 } }
        assertEquals(1, logs.logsOn(habit, day).size)
        assertEquals(PlanLimits.PREMIUM.logsPerHabitPerDay, vm.state.value.logLimit)
    }
}
