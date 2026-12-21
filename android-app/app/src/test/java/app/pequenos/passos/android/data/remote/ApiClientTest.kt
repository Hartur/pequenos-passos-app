package app.pequenos.passos.android.data.remote

import app.pequenos.passos.android.data.session.FakeTokenCipher
import app.pequenos.passos.android.data.session.SessionState
import app.pequenos.passos.android.data.session.SessionStore
import app.pequenos.passos.android.data.session.Tokens
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ApiClientTest {
    @get:Rule val folder = TemporaryFolder()
    private lateinit var server: MockWebServer
    private lateinit var store: SessionStore
    private lateinit var client: ApiClient
    private lateinit var auth: AuthApi

    @Serializable
    data class Me(val email: String)

    @Before fun setUp() {
        server = MockWebServer().apply { start() }
        store = SessionStore(File(folder.root, "session.bin"), FakeTokenCipher())
        client = ApiClient(server.url("/api/v1/"), store)
        auth = AuthApi(client, store)
    }

    @After fun tearDown() = server.shutdown()

    private fun json(body: String, code: Int = 200) =
        MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body)

    private fun problem(status: Int, code: String) =
        MockResponse().setResponseCode(status).setHeader("Content-Type", "application/problem+json")
            .setBody("""{"type":"about:blank","title":"x","status":$status,"detail":"Detalhe","code":"$code"}""")

    private fun take(): RecordedRequest = server.takeRequest(2, TimeUnit.SECONDS)!!

    @Test fun registerSendsAndroidClientTypeAndNoAuthorization() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(201))
        auth.register("a@b.com", "senha-segura-123", "Ana", "America/Sao_Paulo")
        val r = take()
        assertEquals("/api/v1/auth/register", r.path)
        assertEquals("POST", r.method)
        assertNull(r.getHeader("Authorization"))
        assertTrue(r.getHeader("Content-Type")!!.startsWith("application/json"))
        assertEquals(
            """{"email":"a@b.com","password":"senha-segura-123","displayName":"Ana","timezone":"America/Sao_Paulo","acceptedTermsVersion":"2026-12-21","clientType":"ANDROID"}""",
            r.body.readUtf8(),
        )
    }

    @Test fun loginStoresSession() = runBlocking {
        server.enqueue(json("""{"accessToken":"A1","accessTokenExpiresAt":"2026-12-18T10:00:00Z","refreshToken":"R1"}"""))
        auth.login("a@b.com", "pw")
        assertEquals("""{"email":"a@b.com","password":"pw","clientType":"ANDROID"}""", take().body.readUtf8())
        assertEquals(SessionState.SignedIn, store.state.value)
        assertEquals("A1", store.current()?.accessToken)
        assertEquals("R1", store.current()?.refreshToken)
    }

    @Test fun loginWithUnconfirmedEmailMapsCode() = runBlocking {
        server.enqueue(problem(403, "EMAIL_NOT_CONFIRMED"))
        try {
            auth.login("a@b.com", "pw")
            fail()
        } catch (e: ApiError.Http) {
            assertEquals(403, e.status)
            assertEquals(ApiCodes.EMAIL_NOT_CONFIRMED, e.code)
            assertEquals("Detalhe", e.detail)
        }
        assertEquals(SessionState.SignedOut, store.state.value)
    }

    @Test fun errorWithoutProblemBodyHasNullCode() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(502).setBody("<html>bad gateway</html>"))
        try {
            auth.requestPasswordReset("a@b.com")
            fail()
        } catch (e: ApiError.Http) {
            assertEquals(502, e.status)
            assertNull(e.code)
        }
    }

    @Test fun networkFailureBecomesNetworkError() = runBlocking {
        server.shutdown()
        try {
            auth.resendEmailConfirmation("a@b.com")
            fail()
        } catch (e: ApiError.Network) {
            assertTrue(e.cause != null)
        }
    }

    @Test fun confirmAndResendEmail() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(204))
        server.enqueue(MockResponse().setResponseCode(204))
        auth.confirmEmail("a@b.com", "01234")
        auth.resendEmailConfirmation("a@b.com")
        val first = take()
        assertEquals("/api/v1/auth/email-confirmations/confirm", first.path)
        assertEquals("""{"email":"a@b.com","code":"01234"}""", first.body.readUtf8())
        val second = take()
        assertEquals("/api/v1/auth/email-confirmations", second.path)
        assertEquals("""{"email":"a@b.com"}""", second.body.readUtf8())
    }

    @Test fun invalidCodeMapsCode() = runBlocking {
        server.enqueue(problem(400, "INVALID_EMAIL_CONFIRMATION_CODE"))
        try {
            auth.confirmEmail("a@b.com", "00000")
            fail()
        } catch (e: ApiError) {
            assertEquals(ApiCodes.INVALID_EMAIL_CONFIRMATION_CODE, e.code)
        }
    }

    @Test fun passwordResetRequestAndConfirm() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(204))
        server.enqueue(MockResponse().setResponseCode(204))
        auth.requestPasswordReset("a@b.com")
        auth.confirmPasswordReset("a@b.com", "12345", "nova-senha-123")
        val first = take()
        assertEquals("/api/v1/auth/password-resets", first.path)
        assertEquals("""{"email":"a@b.com"}""", first.body.readUtf8())
        val second = take()
        assertEquals("/api/v1/auth/password-resets/confirm", second.path)
        assertEquals("""{"email":"a@b.com","code":"12345","newPassword":"nova-senha-123"}""", second.body.readUtf8())
    }

    @Test fun logoutRevokesRefreshAndClearsSession() = runBlocking {
        store.signIn(Tokens("A1", "R1"))
        server.enqueue(MockResponse().setResponseCode(204))
        assertTrue(auth.logout())
        val r = take()
        assertEquals("/api/v1/auth/logout", r.path)
        assertEquals("""{"refreshToken":"R1"}""", r.body.readUtf8())
        assertEquals(SessionState.SignedOut, store.state.value)
    }

    @Test fun logoutClearsSessionEvenWhenOffline() = runBlocking {
        store.signIn(Tokens("A1", "R1"))
        server.shutdown()
        assertEquals(false, auth.logout())
        assertEquals(SessionState.SignedOut, store.state.value)
    }

    @Test fun authenticatedCallSendsBearer() = runBlocking {
        store.signIn(Tokens("A1", "R1"))
        server.enqueue(json("""{"email":"a@b.com","extra":1}"""))
        assertEquals(Me("a@b.com"), client.get<Me>("me"))
        assertEquals("Bearer A1", take().getHeader("Authorization"))
    }

    @Test fun unauthorizedRefreshesOnceAndRetries() = runBlocking {
        store.signIn(Tokens("OLD", "R1"))
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                request.path == "/api/v1/auth/refresh" ->
                    json("""{"accessToken":"NEW","accessTokenExpiresAt":"2026-12-18T10:00:00Z","refreshToken":"R2"}""")
                request.getHeader("Authorization") == "Bearer NEW" -> json("""{"email":"a@b.com"}""")
                else -> problem(401, "UNAUTHORIZED")
            }
        }
        assertEquals(Me("a@b.com"), client.get<Me>("me"))
        take() // /me com token antigo
        val refresh = take()
        assertEquals("""{"refreshToken":"R1"}""", refresh.body.readUtf8())
        assertNull(refresh.getHeader("Authorization"))
        assertEquals("Bearer NEW", take().getHeader("Authorization"))
        assertEquals("R2", store.current()?.refreshToken)
        assertEquals(SessionState.SignedIn, store.state.value)
    }

    @Test fun concurrentUnauthorizedCallsRefreshOnlyOnce() = runBlocking {
        store.signIn(Tokens("OLD", "R1"))
        val refreshes = AtomicInteger()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                request.path == "/api/v1/auth/refresh" -> {
                    refreshes.incrementAndGet()
                    json("""{"accessToken":"NEW","accessTokenExpiresAt":"2026-12-18T10:00:00Z","refreshToken":"R2"}""")
                        .setBodyDelay(300, TimeUnit.MILLISECONDS)
                }
                request.getHeader("Authorization") == "Bearer NEW" -> json("""{"email":"a@b.com"}""")
                else -> problem(401, "UNAUTHORIZED")
            }
        }
        val results = (1..4).map { async(Dispatchers.IO) { client.get<Me>("me") } }.awaitAll()
        assertEquals(List(4) { Me("a@b.com") }, results)
        assertEquals(1, refreshes.get())
    }

    @Test fun refreshRefusedClearsSessionAndSignalsExpired() = runBlocking {
        store.signIn(Tokens("OLD", "R1"))
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) =
                if (request.path == "/api/v1/auth/refresh") problem(401, "INVALID_REFRESH_TOKEN") else problem(401, "UNAUTHORIZED")
        }
        try {
            client.get<Me>("me")
            fail()
        } catch (_: ApiError.SessionExpired) {
        }
        assertNull(store.current())
        assertEquals(SessionState.Expired, store.state.value)
    }

    @Test fun refreshNetworkFailureKeepsSession() = runBlocking {
        store.signIn(Tokens("OLD", "R1"))
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) =
                if (request.path == "/api/v1/auth/refresh") MockResponse().setResponseCode(503) else problem(401, "UNAUTHORIZED")
        }
        try {
            client.get<Me>("me")
            fail()
        } catch (e: ApiError.Http) {
            assertEquals(401, e.status)
        }
        assertEquals(SessionState.SignedIn, store.state.value)
        assertEquals("R1", store.current()?.refreshToken)
    }

    @Test fun retriedRequestThatStillFailsDoesNotLoop() = runBlocking {
        store.signIn(Tokens("OLD", "R1"))
        val refreshes = AtomicInteger()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                if (request.path == "/api/v1/auth/refresh") {
                    refreshes.incrementAndGet()
                    json("""{"accessToken":"NEW","refreshToken":"R2"}""")
                } else {
                    problem(401, "UNAUTHORIZED")
                }
        }
        try {
            client.get<Me>("me")
            fail()
        } catch (e: ApiError.Http) {
            assertEquals(401, e.status)
        }
        assertEquals(1, refreshes.get())
    }
}
