package app.pequenos.passos.android.ui.mydata

import app.pequenos.passos.android.data.remote.ApiCodes
import app.pequenos.passos.android.data.remote.ApiError
import app.pequenos.passos.android.data.remote.SinkException
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

private val NOW = Instant.parse("2026-12-18T12:00:00Z")
private val UNTIL = Instant.parse("2026-12-25T12:00:00Z")

private class FakeDataGateway : DataRequestGateway {
    var storedRequest: DataRequestInfo? = null
    var requestResult: DataRequestInfo = DataRequestInfo("r1", DataRequestStatus.PENDING, UNTIL)
    var statusResult: DataRequestInfo = requestResult
    var failure: Throwable? = null
    var downloadFailure: Throwable? = null
    var forgotten = 0
    var remembered: DataRequestInfo? = null
    val calls = mutableListOf<String>()
    val sink = ByteArrayOutputStream()

    override suspend fun stored() = storedRequest
    override suspend fun request(): DataRequestInfo { calls += "request"; failure?.let { throw it }; return requestResult }
    override suspend fun status(id: String): DataRequestInfo { calls += "status:$id"; failure?.let { throw it }; return statusResult }
    override suspend fun download(id: String, open: () -> OutputStream?) {
        calls += "download:$id"
        downloadFailure?.let { throw it }
        open()!!.use { it.write("zip".toByteArray()) }
    }
    override suspend fun forget() { forgotten++ }
    override suspend fun remember(info: DataRequestInfo) { remembered = info }
}

@OptIn(ExperimentalCoroutinesApi::class)
class DataRequestViewModelTest {
    private val gateway = FakeDataGateway()

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    private fun vm() = DataRequestViewModel(gateway) { NOW }

    @Test fun withoutAStoredRequestTheScreenOffersToAsk() {
        val s = vm().state.value
        assertFalse(s.loading)
        assertNull(s.request)
    }

    @Test fun askingRecordsThePendingRequestWithoutBlaming() {
        val vm = vm()
        vm.ask()
        val s = vm.state.value
        assertEquals(DataRequestStatus.PENDING, s.request?.status)
        assertEquals(DataRequestNotice.REQUESTED, s.notice)
        assertNull(s.error)
        assertFalse(s.busy)
    }

    @Test fun theRateLimitShowsANeutralMessageAndKeepsTheScreen() {
        gateway.failure = ApiError.Http(429, ApiCodes.DATA_EXPORT_RATE_LIMITED, "x")
        val vm = vm()
        vm.ask()
        assertEquals(DataRequestError.RATE_LIMITED, vm.state.value.error)
        assertNull(vm.state.value.request)
        assertFalse(vm.state.value.busy)
    }

    @Test fun aStoredPendingRequestIsCheckedOnOpening() {
        gateway.storedRequest = DataRequestInfo("r1", DataRequestStatus.PENDING, UNTIL)
        gateway.statusResult = DataRequestInfo("r1", DataRequestStatus.READY, UNTIL)
        val vm = vm()
        assertEquals(listOf("status:r1"), gateway.calls)
        assertEquals(DataRequestStatus.READY, vm.state.value.request?.status)
    }

    @Test fun aStoredReadyRequestIsNotCheckedAgain() {
        gateway.storedRequest = DataRequestInfo("r1", DataRequestStatus.READY, UNTIL)
        val vm = vm()
        assertTrue(gateway.calls.isEmpty())
        assertEquals(DataRequestStatus.READY, vm.state.value.request?.status)
    }

    @Test fun aStoredRequestPastItsDeadlineIsForgotten() {
        gateway.storedRequest = DataRequestInfo("r1", DataRequestStatus.READY, NOW)
        val vm = vm()
        assertNull(vm.state.value.request)
        assertEquals(1, gateway.forgotten)
    }

    @Test fun checkingWhilePendingExplainsItIsStillBeingPrepared() {
        gateway.storedRequest = DataRequestInfo("r1", DataRequestStatus.PENDING, UNTIL)
        val vm = vm()
        assertEquals(DataRequestNotice.STILL_PENDING, vm.state.value.notice)
        vm.dismissMessages()
        vm.check()
        assertEquals(DataRequestNotice.STILL_PENDING, vm.state.value.notice)
        assertEquals(DataRequestStatus.PENDING, vm.state.value.request?.status)
        assertNull(vm.state.value.error)
    }

    @Test fun aFailedPreparationOffersANewRequest() {
        gateway.storedRequest = DataRequestInfo("r1", DataRequestStatus.PENDING, UNTIL)
        gateway.statusResult = DataRequestInfo("r1", DataRequestStatus.FAILED, UNTIL)
        val vm = vm()
        assertEquals(DataRequestStatus.FAILED, vm.state.value.request?.status)
        gateway.requestResult = DataRequestInfo("r2", DataRequestStatus.PENDING, UNTIL)
        vm.ask()
        assertEquals("r2", vm.state.value.request?.id)
    }

    @Test fun anExpiredRequestIsForgottenAndTheErrorIsExplained() {
        gateway.storedRequest = DataRequestInfo("r1", DataRequestStatus.READY, UNTIL)
        val vm = vm()
        gateway.downloadFailure = ApiError.Http(410, ApiCodes.DATA_EXPORT_EXPIRED, "x")
        vm.save({ ByteArrayOutputStream() }, {})
        assertEquals(DataRequestError.EXPIRED, vm.state.value.error)
        assertNull(vm.state.value.request)
        assertEquals(1, gateway.forgotten)
    }

    @Test fun savingWritesTheFileToTheChosenPlace() {
        gateway.storedRequest = DataRequestInfo("r1", DataRequestStatus.READY, UNTIL)
        val vm = vm()
        val out = ByteArrayOutputStream()
        var discarded = false
        vm.save({ out }, { discarded = true })
        assertEquals("zip", out.toString())
        assertEquals(DataRequestNotice.SAVED, vm.state.value.notice)
        assertFalse(discarded)
        assertEquals(listOf("download:r1"), gateway.calls)
    }

    @Test fun aFailedDestinationIsDiscardedAndReported() {
        gateway.storedRequest = DataRequestInfo("r1", DataRequestStatus.READY, UNTIL)
        gateway.downloadFailure = SinkException(IOException("cheio"))
        val vm = vm()
        var discarded = false
        vm.save({ ByteArrayOutputStream() }, { discarded = true })
        assertTrue(discarded)
        assertEquals(DataRequestError.SAVE_FAILED, vm.state.value.error)
        assertEquals(DataRequestStatus.READY, vm.state.value.request?.status)
    }

    @Test fun aDownloadInterruptedByLeavingTheScreenDiscardsTheIncompleteFile() {
        gateway.storedRequest = DataRequestInfo("r1", DataRequestStatus.READY, UNTIL)
        gateway.downloadFailure = kotlinx.coroutines.CancellationException("tela fechada")
        val vm = vm()
        var discarded = false
        vm.save({ ByteArrayOutputStream() }, { discarded = true })
        assertTrue(discarded)
    }

    @Test fun networkAndSessionErrorsKeepTheRequest() {
        gateway.storedRequest = DataRequestInfo("r1", DataRequestStatus.READY, UNTIL)
        val vm = vm()
        gateway.downloadFailure = ApiError.Network(IOException("sem rede"))
        vm.save({ ByteArrayOutputStream() }, {})
        assertEquals(DataRequestError.NETWORK, vm.state.value.error)
        gateway.downloadFailure = ApiError.SessionExpired()
        vm.save({ ByteArrayOutputStream() }, {})
        assertEquals(DataRequestError.SESSION_EXPIRED, vm.state.value.error)
        assertEquals("r1", vm.state.value.request?.id)
    }

    @Test fun aDownloadRefusedAsNotReadyGoesBackToPending() {
        gateway.storedRequest = DataRequestInfo("r1", DataRequestStatus.READY, UNTIL)
        gateway.downloadFailure = ApiError.Http(409, ApiCodes.DATA_EXPORT_NOT_READY, "x")
        val vm = vm()
        vm.save({ ByteArrayOutputStream() }, {})
        assertEquals(DataRequestStatus.PENDING, vm.state.value.request?.status)
        assertEquals(DataRequestStatus.PENDING, gateway.remembered?.status)
        assertNull(vm.state.value.error)
    }

    @Test fun aDownloadRefusedAsFailedOffersANewRequest() {
        gateway.storedRequest = DataRequestInfo("r1", DataRequestStatus.READY, UNTIL)
        gateway.downloadFailure = ApiError.Http(409, ApiCodes.DATA_EXPORT_FAILED, "x")
        val vm = vm()
        vm.save({ ByteArrayOutputStream() }, {})
        assertEquals(DataRequestStatus.FAILED, vm.state.value.request?.status)
    }

    @Test fun savingIsIgnoredUnlessTheFileIsReady() {
        gateway.storedRequest = DataRequestInfo("r1", DataRequestStatus.FAILED, UNTIL)
        val vm = vm()
        vm.save({ ByteArrayOutputStream() }, {})
        assertTrue(gateway.calls.isEmpty())
    }
}
