package app.pequenos.passos.android.ui

import app.pequenos.passos.android.data.remote.ApiError
import app.pequenos.passos.android.data.sync.SyncOutcome
import app.pequenos.passos.android.data.sync.SyncStatus
import app.pequenos.passos.android.ui.more.AccountMoreGateway
import app.pequenos.passos.android.ui.more.AccountMoreViewModel
import app.pequenos.passos.android.ui.more.DeleteError
import app.pequenos.passos.android.ui.more.ExitDialog
import app.pequenos.passos.android.ui.more.IssueKind
import app.pequenos.passos.android.ui.more.SyncIssue
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

private class FakeAccountGateway : AccountMoreGateway {
    override val status = MutableStateFlow<SyncStatus>(SyncStatus.Synced(null))
    override val lastSyncAt = MutableStateFlow<Instant?>(null)
    override val unsyncedCount = MutableStateFlow(0)
    override val issues = MutableStateFlow<List<SyncIssue>>(emptyList())
    var syncGate: CompletableDeferred<Unit>? = null
    var syncCalls = 0
    val dismissed = mutableListOf<Long>()
    var signOutCalls = 0
    var signOutFailure: Exception? = null
    var deleteFailure: Exception? = null
    val deletePasswords = mutableListOf<String>()

    override suspend fun syncNow(): SyncOutcome {
        syncCalls++
        syncGate?.await()
        return SyncOutcome.Completed(0, 0)
    }

    override suspend fun dismissIssue(id: Long) {
        dismissed += id
        issues.value = issues.value.filterNot { it.id == id }
    }

    override suspend fun signOut() {
        signOutCalls++
        signOutFailure?.let { throw it }
    }

    override suspend fun deleteAccount(password: String) {
        deletePasswords += password
        deleteFailure?.let { throw it }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class AccountMoreViewModelTest {
    private lateinit var gateway: FakeAccountGateway
    private lateinit var vm: AccountMoreViewModel

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        gateway = FakeAccountGateway()
        vm = AccountMoreViewModel(gateway)
    }

    @After fun tearDown() = Dispatchers.resetMain()

    private suspend fun await(predicate: (app.pequenos.passos.android.ui.more.AccountMoreState) -> Boolean) =
        withTimeout(10_000) { vm.state.first(predicate) }

    private fun issue(id: Long, kind: IssueKind = IssueKind.CONFLICT) =
        SyncIssue(id, kind, isHabit = true, habitName = "Leitura", logDate = null, createdAt = Instant.EPOCH)

    @Test fun `shows the real sync status, the last sync and the pending count`() = runBlocking {
        val last = Instant.parse("2026-12-17T10:00:00Z")
        gateway.status.value = SyncStatus.Synced(last)
        gateway.lastSyncAt.value = last
        assertEquals(last, await { it.lastSyncAt == last }.lastSyncAt)

        gateway.status.value = SyncStatus.Pending(3)
        gateway.unsyncedCount.value = 3
        val pending = await { it.unsynced == 3 }
        assertEquals(SyncStatus.Pending(3), pending.status)

        gateway.status.value = SyncStatus.Unavailable
        assertEquals(SyncStatus.Unavailable, await { it.status == SyncStatus.Unavailable }.status)
        gateway.status.value = SyncStatus.SessionExpired
        assertEquals(SyncStatus.SessionExpired, await { it.status == SyncStatus.SessionExpired }.status)
    }

    @Test fun `sync now runs once at a time and shows progress`() = runBlocking {
        await { true }
        gateway.syncGate = CompletableDeferred()
        vm.syncNow()
        assertTrue(await { it.syncing }.syncing)
        vm.syncNow()
        assertEquals(1, gateway.syncCalls)
        gateway.syncGate!!.complete(Unit)
        assertFalse(await { !it.syncing }.syncing)
    }

    @Test fun `dismissing an issue removes only that one`() = runBlocking {
        gateway.issues.value = listOf(issue(1), issue(2, IssueKind.LIMIT))
        assertEquals(2, await { it.issues.size == 2 }.issues.size)
        vm.dismissIssue(1)
        assertEquals(listOf(2L), await { it.issues.size == 1 }.issues.map { it.id })
        assertEquals(listOf(1L), gateway.dismissed)
    }

    @Test fun `sign out asks first and cancelling changes nothing`() = runBlocking {
        gateway.unsyncedCount.value = 2
        await { it.unsynced == 2 }
        vm.requestSignOut()
        val s = await { it.dialog == ExitDialog.SIGN_OUT }
        assertEquals(2, s.unsynced)
        vm.cancelDialog()
        assertEquals(ExitDialog.NONE, await { it.dialog == ExitDialog.NONE }.dialog)
        assertEquals(0, gateway.signOutCalls)
    }

    @Test fun `sync from the sign out warning updates the pending count`() = runBlocking {
        gateway.unsyncedCount.value = 2
        vm.requestSignOut()
        await { it.dialog == ExitDialog.SIGN_OUT && it.unsynced == 2 }
        vm.syncNow()
        gateway.unsyncedCount.value = 0
        assertEquals(0, await { it.unsynced == 0 }.unsynced)
        assertEquals(ExitDialog.SIGN_OUT, vm.state.value.dialog)
    }

    @Test fun `confirming sign out without pending changes signs out`() = runBlocking {
        vm.requestSignOut()
        vm.confirmSignOut()
        assertEquals(1, gateway.signOutCalls)
        assertEquals(ExitDialog.NONE, await { !it.busy }.dialog)
    }

    @Test fun `confirming sign out with pending changes signs out anyway`() = runBlocking {
        gateway.unsyncedCount.value = 5
        await { it.unsynced == 5 }
        vm.requestSignOut()
        vm.confirmSignOut()
        assertEquals(1, gateway.signOutCalls)
    }

    @Test fun `a failed sign out keeps the screen usable and says so`() = runBlocking {
        gateway.signOutFailure = IllegalStateException("disco")
        vm.requestSignOut()
        vm.confirmSignOut()
        val s = await { it.exitFailed }
        assertFalse(s.busy)
        assertEquals(ExitDialog.NONE, s.dialog)
    }

    @Test fun `delete with the wrong password shows a neutral error and stays open`() = runBlocking {
        gateway.deleteFailure = ApiError.Http(401, "INVALID_CREDENTIALS", null)
        vm.requestDelete()
        vm.confirmDelete("errada")
        val s = await { it.deleteError != null }
        assertEquals(DeleteError.WRONG_PASSWORD, s.deleteError)
        assertEquals(ExitDialog.DELETE, s.dialog)
        assertFalse(s.busy)
    }

    @Test fun `delete without a connection and with an expired session have their own messages`() = runBlocking {
        vm.requestDelete()
        gateway.deleteFailure = ApiError.Network(IOException("sem rede"))
        vm.confirmDelete("senha-segura-123")
        assertEquals(DeleteError.NETWORK, await { it.deleteError != null }.deleteError)
        gateway.deleteFailure = ApiError.SessionExpired()
        vm.confirmDelete("senha-segura-123")
        assertEquals(DeleteError.SESSION_EXPIRED, await { it.deleteError == DeleteError.SESSION_EXPIRED }.deleteError)
        gateway.deleteFailure = ApiError.Http(500, null, null)
        vm.confirmDelete("senha-segura-123")
        assertEquals(DeleteError.GENERIC, await { it.deleteError == DeleteError.GENERIC }.deleteError)
    }

    @Test fun `an empty password is not sent`() = runBlocking {
        vm.requestDelete()
        vm.confirmDelete("")
        assertEquals(DeleteError.WRONG_PASSWORD, await { it.deleteError != null }.deleteError)
        assertTrue(gateway.deletePasswords.isEmpty())
    }

    @Test fun `delete sends the password and closes the dialog on success`() = runBlocking {
        vm.requestDelete()
        vm.confirmDelete("senha-segura-123")
        assertEquals(listOf("senha-segura-123"), gateway.deletePasswords)
        val s = await { !it.busy && it.dialog == ExitDialog.NONE }
        assertNull(s.deleteError)
    }
}
