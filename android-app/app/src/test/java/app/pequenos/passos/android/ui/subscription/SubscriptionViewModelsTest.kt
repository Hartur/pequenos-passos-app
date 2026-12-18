package app.pequenos.passos.android.ui.subscription

import app.pequenos.passos.android.data.db.AccountPlanState
import app.pequenos.passos.android.data.remote.ApiCodes
import app.pequenos.passos.android.data.remote.ApiError
import app.pequenos.passos.android.domain.model.PlanLimits
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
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

private val END = Instant.parse("2027-01-17T10:00:00Z")

private class FakePlanGateway : SubscriptionGateway, ChoiceGateway {
    override val plan = MutableStateFlow(AccountPlanState())
    override val pending = plan.map { it.choicePending }
    override val unsyncedCount = MutableStateFlow(0)
    var info = SubscriptionInfo(null, false, "Pagamento simulado do servidor.")
    var failure: Throwable? = null
    var loadFailure: Throwable? = null
    val calls = mutableListOf<String>()

    private fun act(name: String): SubscriptionInfo {
        calls += name
        failure?.let { throw it }
        return info
    }

    override suspend fun load(): SubscriptionInfo {
        calls += "load"
        loadFailure?.let { throw it }
        return info
    }

    override suspend fun subscribe(): SubscriptionInfo {
        act("subscribe")
        plan.value = AccountPlanState(premium = true, limits = PlanLimits.PREMIUM)
        info = SubscriptionInfo(END, false, null)
        return info
    }

    override suspend fun cancel(): SubscriptionInfo { act("cancel"); info = info.copy(cancelAtPeriodEnd = true); return info }
    override suspend fun resume(): SubscriptionInfo { act("resume"); info = info.copy(cancelAtPeriodEnd = false); return info }

    var choice = ChoiceInfo(true, END, listOf(ChoiceCandidate("a", "Leitura", "leitura", LocalDate.of(2026, 12, 1)), ChoiceCandidate("b", "Caminhada", null, null)))
    var chooseFailure: Throwable? = null
    var signOuts = 0

    override suspend fun loadChoice(): ChoiceInfo {
        loadFailure?.let { throw it }
        return choice
    }

    override suspend fun choose(habitId: String) {
        calls += "choose:$habitId"
        chooseFailure?.let { throw it }
    }

    override suspend fun signOut() { signOuts++ }
}

@OptIn(ExperimentalCoroutinesApi::class)
class SubscriptionViewModelTest {
    private val gateway = FakePlanGateway()

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    private fun vm(): SubscriptionViewModel = SubscriptionViewModel(gateway)

    private suspend fun SubscriptionViewModel.await(predicate: (SubscriptionUiState) -> Boolean) =
        withTimeout(10_000) { state.first(predicate) }

    @Test fun loadsTheSubscriptionAndShowsTheServerNotice() = runBlocking {
        val vm = vm()
        val s = vm.await { !it.loading }
        assertEquals("Pagamento simulado do servidor.", s.info?.paymentNotice)
        assertFalse(s.plan.premium)
    }

    @Test fun loadFailureCanBeRetriedWithoutLosingThePlan() = runBlocking {
        gateway.loadFailure = ApiError.Network(IOException("sem rede"))
        val vm = vm()
        assertTrue(vm.await { !it.loading }.loadFailed)
        gateway.loadFailure = null
        vm.load()
        val s = vm.await { !it.loading && !it.loadFailed }
        assertNotNull(s.info)
    }

    @Test fun subscribingNeedsConfirmationAndThenFollowsTheAccountPlan() = runBlocking {
        val vm = vm()
        vm.await { !it.loading }
        vm.request(SubscriptionAction.SUBSCRIBE)
        assertEquals(SubscriptionAction.SUBSCRIBE, vm.state.value.confirming)
        assertFalse(gateway.calls.contains("subscribe"))
        vm.confirm()
        val s = vm.await { it.done != null }
        assertEquals(SubscriptionDone.SUBSCRIBED, s.done)
        assertTrue(s.plan.premium)
        assertEquals(30, s.plan.limits.activeHabits)
        assertEquals(5, s.plan.limits.logsPerHabitPerDay)
        assertNull(s.confirming)
        assertEquals(END, s.info?.periodEnd)
    }

    @Test fun dismissingTheConfirmationCallsNothing() = runBlocking {
        val vm = vm()
        vm.await { !it.loading }
        vm.request(SubscriptionAction.SUBSCRIBE)
        vm.dismissConfirm()
        vm.confirm()
        assertFalse(gateway.calls.contains("subscribe"))
        assertNull(vm.state.value.confirming)
    }

    @Test fun subscribingAgainTellsHiddenHabitsCameBack() = runBlocking {
        gateway.plan.value = AccountPlanState(hiddenHabitCount = 2, removalAt = END)
        val vm = vm()
        vm.await { !it.loading }
        vm.request(SubscriptionAction.SUBSCRIBE)
        vm.confirm()
        assertEquals(SubscriptionDone.SUBSCRIBED_RESTORED, vm.await { it.done != null }.done)
    }

    @Test fun cancelAndResumeUpdateTheState() = runBlocking {
        gateway.plan.value = AccountPlanState(premium = true, limits = PlanLimits.PREMIUM)
        gateway.info = SubscriptionInfo(END, false, null)
        val vm = vm()
        vm.await { !it.loading }
        vm.request(SubscriptionAction.CANCEL)
        vm.confirm()
        val canceled = vm.await { it.done == SubscriptionDone.CANCELED }
        assertTrue(canceled.info!!.cancelAtPeriodEnd)
        vm.request(SubscriptionAction.RESUME)
        vm.confirm()
        val resumed = vm.await { it.done == SubscriptionDone.RESUMED }
        assertFalse(resumed.info!!.cancelAtPeriodEnd)
    }

    @Test fun failuresAreExplainedAndNothingChanges() = runBlocking {
        val vm = vm()
        vm.await { !it.loading }
        val cases = listOf(
            ApiError.Network(IOException("x")) to SubscriptionError.NETWORK,
            ApiError.SessionExpired() to SubscriptionError.SESSION_EXPIRED,
            ApiError.Http(409, ApiCodes.SUBSCRIPTION_NOT_ACTIVE, null) to SubscriptionError.NOT_ACTIVE,
            ApiError.Http(409, ApiCodes.SUBSCRIPTION_NOT_RESUMABLE, null) to SubscriptionError.NOT_RESUMABLE,
            ApiError.Http(409, ApiCodes.SUBSCRIPTION_PERIOD_ENDED, null) to SubscriptionError.PERIOD_ENDED,
            ApiError.Http(402, ApiCodes.PREMIUM_PAYMENT_NOT_APPROVED, null) to SubscriptionError.NOT_APPROVED,
            ApiError.Http(500, null, null) to SubscriptionError.GENERIC,
        )
        for ((failure, expected) in cases) {
            gateway.failure = failure
            vm.request(SubscriptionAction.SUBSCRIBE)
            vm.confirm()
            val s = vm.await { it.error == expected }
            assertFalse(s.busy)
            assertFalse(s.plan.premium)
            assertNull(s.done)
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ChoiceViewModelTest {
    private val gateway = FakePlanGateway()

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    private suspend fun ChoiceViewModel.await(predicate: (ChoiceUiState) -> Boolean) =
        withTimeout(10_000) { state.first(predicate) }

    @Test fun listsTheCandidatesAndNothingIsChosenYet() = runBlocking {
        val vm = ChoiceViewModel(gateway)
        val s = vm.await { !it.loading }
        assertEquals(listOf("Leitura", "Caminhada"), s.info!!.candidates.map { it.name })
        assertNull(s.candidate)
        vm.askConfirm() // sem seleção, nada abre
        assertFalse(vm.state.value.confirming)
    }

    @Test fun choosingNeedsSelectionAndConfirmation() = runBlocking {
        val vm = ChoiceViewModel(gateway)
        vm.await { !it.loading }
        vm.select("b")
        vm.askConfirm()
        assertTrue(vm.state.value.confirming)
        assertFalse(gateway.calls.any { it.startsWith("choose") })
        vm.confirm()
        val s = vm.await { it.chosen }
        assertEquals(listOf("choose:b"), gateway.calls.filter { it.startsWith("choose") })
        assertFalse(s.confirming)
        assertNull(s.saveError)
    }

    @Test fun cancellingTheConfirmationKeepsTheSelectionAndSendsNothing() = runBlocking {
        val vm = ChoiceViewModel(gateway)
        vm.await { !it.loading }
        vm.select("a")
        vm.askConfirm()
        vm.dismissConfirm()
        assertEquals("a", vm.state.value.selected)
        assertTrue(gateway.calls.none { it.startsWith("choose") })
    }

    @Test fun offlineLoadIsNeutralAndCanBeRetried() = runBlocking {
        gateway.loadFailure = ApiError.Network(IOException("sem rede"))
        val vm = ChoiceViewModel(gateway)
        assertEquals(ChoiceError.NETWORK, vm.await { !it.loading }.loadError)
        gateway.loadFailure = null
        vm.load()
        assertNull(vm.await { !it.loading && it.loadError == null }.loadError)
    }

    @Test fun saveFailureKeepsTheChoiceOpenForRetry() = runBlocking {
        val vm = ChoiceViewModel(gateway)
        vm.await { !it.loading }
        vm.select("a")
        vm.askConfirm()
        gateway.chooseFailure = ApiError.Network(IOException("x"))
        vm.confirm()
        val s = vm.await { it.saveError != null }
        assertEquals(ChoiceError.NETWORK, s.saveError)
        assertFalse(s.chosen)
        assertEquals("a", s.selected)
        gateway.chooseFailure = null
        vm.askConfirm()
        vm.confirm()
        assertTrue(vm.await { it.chosen }.chosen)
    }

    @Test fun alreadyResolvedAccountSkipsTheChoice() = runBlocking {
        gateway.choice = ChoiceInfo(false, null, emptyList())
        val vm = ChoiceViewModel(gateway)
        assertTrue(vm.await { !it.loading }.chosen)
    }

    @Test fun signOutWarnsAboutUnsyncedChangesBeforeDiscardingThem() = runBlocking {
        gateway.unsyncedCount.value = 3
        val vm = ChoiceViewModel(gateway)
        vm.await { !it.loading }
        vm.requestSignOut()
        val s = vm.await { it.signOutDialog }
        assertEquals(3, s.unsynced)
        assertEquals(0, gateway.signOuts)
        gateway.unsyncedCount.value = 0
        assertEquals(0, vm.await { it.unsynced == 0 }.unsynced)
    }

    @Test fun signOutIsConfirmedFirst() = runBlocking {
        val vm = ChoiceViewModel(gateway)
        vm.await { !it.loading }
        vm.requestSignOut()
        assertTrue(vm.state.value.signOutDialog)
        assertEquals(0, gateway.signOuts)
        vm.confirmSignOut()
        assertEquals(1, gateway.signOuts)
    }
}
