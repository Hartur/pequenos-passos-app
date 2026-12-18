package app.pequenos.passos.android.data.remote

import app.pequenos.passos.android.data.session.FakeTokenCipher
import app.pequenos.passos.android.data.session.SessionStore
import app.pequenos.passos.android.data.session.Tokens
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DataRequestApiTest {
    @get:Rule val folder = TemporaryFolder()
    private lateinit var server: MockWebServer
    private lateinit var api: DataRequestApi

    @Before fun setUp() {
        server = MockWebServer().apply { start() }
        val store = SessionStore(File(folder.root, "session.bin"), FakeTokenCipher())
        store.signIn(Tokens("ACCESS", "REFRESH"))
        api = DataRequestApi(ApiClient(server.url("/api/v1/"), store))
    }

    @After fun tearDown() = server.shutdown()

    private fun json(body: String, code: Int = 200) =
        MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body)

    @Test fun requestPostsAuthenticatedAndReadsTheAcceptedRequest() = runBlocking {
        server.enqueue(json("""{"id":"r1","status":"PENDING","createdAt":"2026-12-18T10:00:00Z","expiresAt":"2026-12-25T10:00:00Z","downloadPath":null}""", 202))
        val request = api.request()
        assertEquals("r1", request.id)
        assertEquals("PENDING", request.status)
        assertEquals("2026-12-25T10:00:00Z", request.expiresAt)
        val sent = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("POST", sent.method)
        assertEquals("/api/v1/me/data-requests", sent.path)
        assertEquals("Bearer ACCESS", sent.getHeader("Authorization"))
    }

    @Test fun statusKeepsAnUnknownStateAsText() = runBlocking {
        server.enqueue(json("""{"id":"r1","status":"SOMETHING_NEW"}"""))
        assertEquals("SOMETHING_NEW", api.status("r1").status)
        assertEquals("/api/v1/me/data-requests/r1", server.takeRequest(2, TimeUnit.SECONDS)!!.path)
    }

    @Test fun rateLimitIsAStableCode() = runBlocking {
        server.enqueue(json("""{"title":"x","status":429,"detail":"d","code":"DATA_EXPORT_RATE_LIMITED"}""", 429))
        val error = runCatching { api.request() }.exceptionOrNull() as ApiError
        assertEquals(ApiCodes.DATA_EXPORT_RATE_LIMITED, error.code)
    }

    @Test fun downloadWritesTheFileBytesToTheChosenDestination() = runBlocking {
        val bytes = ByteArray(100_000) { (it % 251).toByte() }
        server.enqueue(MockResponse().setHeader("Content-Type", "application/zip").setBody(Buffer().write(bytes)))
        val out = ByteArrayOutputStream()
        val written = api.download("r1") { out }
        assertEquals(bytes.size.toLong(), written)
        assertArrayEquals(bytes, out.toByteArray())
        val sent = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("/api/v1/me/data-requests/r1/download", sent.path)
        assertEquals("Bearer ACCESS", sent.getHeader("Authorization"))
    }

    @Test fun aRefusedDownloadFailsWithTheCodeAndNeverOpensTheDestination() = runBlocking {
        server.enqueue(json("""{"title":"x","status":410,"detail":"d","code":"DATA_EXPORT_EXPIRED"}""", 410))
        var opened = false
        val error = runCatching { api.download("r1") { opened = true; ByteArrayOutputStream() } }.exceptionOrNull() as ApiError
        assertEquals(ApiCodes.DATA_EXPORT_EXPIRED, error.code)
        assertFalse(opened)
    }

    @Test fun aDestinationThatCannotBeOpenedOrWrittenIsASinkFailureNotAnApiOne() = runBlocking {
        server.enqueue(MockResponse().setBody("zip"))
        assertTrue(runCatching { api.download("r1") { null } }.exceptionOrNull() is SinkException)
        server.enqueue(MockResponse().setBody("zip"))
        val broken = object : OutputStream() {
            override fun write(b: Int) = throw IOException("sem espaço")
        }
        assertTrue(runCatching { api.download("r1") { broken } }.exceptionOrNull() is SinkException)
    }
}
