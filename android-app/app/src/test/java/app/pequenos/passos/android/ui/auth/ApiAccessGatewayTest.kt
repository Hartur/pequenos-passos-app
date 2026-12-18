package app.pequenos.passos.android.ui.auth

import app.pequenos.passos.android.data.migration.LocalDataProbe
import app.pequenos.passos.android.data.remote.AccountApi
import app.pequenos.passos.android.data.remote.ApiClient
import app.pequenos.passos.android.data.remote.ApiError
import app.pequenos.passos.android.data.remote.AuthApi
import app.pequenos.passos.android.data.remote.code
import app.pequenos.passos.android.data.session.FakeTokenCipher
import app.pequenos.passos.android.data.session.SessionState
import app.pequenos.passos.android.data.session.SessionStore
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ApiAccessGatewayTest {
    @get:Rule val folder = TemporaryFolder()
    private lateinit var server: MockWebServer
    private lateinit var store: SessionStore
    private lateinit var gateway: ApiAccessGateway

    @Before fun setUp() {
        server = MockWebServer().apply { start() }
        store = SessionStore(File(folder.root, "session.bin"), FakeTokenCipher())
        val client = ApiClient(server.url("/api/v1/"), store)
        gateway = ApiAccessGateway(AuthApi(client, store), AccountApi(client), store)
    }

    @After fun tearDown() = server.shutdown()

    private fun json(body: String, code: Int = 200) =
        MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body)

    private fun problem(status: Int, code: String) =
        json("""{"title":"x","status":$status,"detail":"d","code":"$code"}""", status)

    @Test fun signInReadsTheProfileAndBindsTheAccount() = runBlocking {
        server.enqueue(json("""{"accessToken":"A1","refreshToken":"R1"}"""))
        server.enqueue(json("""{"id":"3f1c2a54-0000-4000-8000-000000000001","email":"ana@exemplo.com","displayName":"Ana","timezone":"UTC","emailConfirmed":true}"""))
        gateway.signIn("ana@exemplo.com", "senha-segura-123")
        assertEquals("/api/v1/auth/login", server.takeRequest(2, TimeUnit.SECONDS)!!.path)
        val me = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("/api/v1/me", me.path)
        assertEquals("Bearer A1", me.getHeader("Authorization"))
        assertEquals(SessionState.SignedIn, store.state.value)
        assertEquals("3f1c2a54-0000-4000-8000-000000000001", store.accountId.value)
    }

    private fun signInResponses() {
        server.enqueue(json("""{"accessToken":"A1","refreshToken":"R1"}"""))
        server.enqueue(json("""{"id":"3f1c2a54-0000-4000-8000-000000000001","email":"ana@exemplo.com","displayName":"Ana","timezone":"UTC","emailConfirmed":true}"""))
    }

    @Test fun signInOffersMigrationOnlyFromNoAccountWithLocalData() = runBlocking {
        val client = ApiClient(server.url("/api/v1/"), store)
        val withData = ApiAccessGateway(AuthApi(client, store), AccountApi(client), store, LocalDataProbe { true })
        signInResponses()
        assertEquals(SignInOutcome.OFFER_MIGRATION, withData.signIn("ana@exemplo.com", "senha-segura-123"))
        // Entrar de novo na mesma conta (sessão renovada) não pergunta outra vez.
        signInResponses()
        assertEquals(SignInOutcome.DONE, withData.signIn("ana@exemplo.com", "senha-segura-123"))
    }

    @Test fun signInMarksTheMigrationOfferBeforeSwitchingToTheAccount() = runBlocking {
        // A troca de banco refaz a tela de entrar: a oferta precisa estar marcada antes de ligar a conta.
        val client = ApiClient(server.url("/api/v1/"), store)
        val accountAtOffer = mutableListOf<String?>()
        val withData = ApiAccessGateway(AuthApi(client, store), AccountApi(client), store, LocalDataProbe { true }) {
            accountAtOffer += store.accountId.value
        }
        signInResponses()
        withData.signIn("ana@exemplo.com", "senha-segura-123")
        assertEquals(listOf<String?>(null), accountAtOffer)
    }

    @Test fun signInDoesNotMarkTheOfferWithoutLocalData() = runBlocking {
        val client = ApiClient(server.url("/api/v1/"), store)
        var offered = false
        val empty = ApiAccessGateway(AuthApi(client, store), AccountApi(client), store, LocalDataProbe { false }) { offered = true }
        signInResponses()
        empty.signIn("ana@exemplo.com", "senha-segura-123")
        assertEquals(false, offered)
    }

    @Test fun signInDoesNotOfferWithoutLocalData() = runBlocking {
        val client = ApiClient(server.url("/api/v1/"), store)
        val empty = ApiAccessGateway(AuthApi(client, store), AccountApi(client), store, LocalDataProbe { false })
        signInResponses()
        assertEquals(SignInOutcome.DONE, empty.signIn("ana@exemplo.com", "senha-segura-123"))
    }

    @Test fun wrongCredentialsLeaveNoSession() = runBlocking {
        server.enqueue(problem(401, "INVALID_CREDENTIALS"))
        try {
            gateway.signIn("ana@exemplo.com", "errada")
            fail()
        } catch (e: ApiError) {
            assertEquals("INVALID_CREDENTIALS", e.code)
        }
        assertEquals(SessionState.SignedOut, store.state.value)
        assertNull(store.accountId.value)
    }

    @Test fun unconfirmedEmailIsReported() = runBlocking {
        server.enqueue(problem(403, "EMAIL_NOT_CONFIRMED"))
        try {
            gateway.signIn("ana@exemplo.com", "senha-segura-123")
            fail()
        } catch (e: ApiError) {
            assertEquals(AccessError.EMAIL_NOT_CONFIRMED, AccessError.from(e))
        }
        assertEquals(SessionState.SignedOut, store.state.value)
    }

    @Test fun profileFailureUndoesTheSession() = runBlocking {
        server.enqueue(json("""{"accessToken":"A1","refreshToken":"R1"}"""))
        server.enqueue(MockResponse().setResponseCode(500))
        try {
            gateway.signIn("ana@exemplo.com", "senha-segura-123")
            fail()
        } catch (e: ApiError) {
            assertEquals(AccessError.GENERIC, AccessError.from(e))
        }
        assertEquals(SessionState.SignedOut, store.state.value)
        assertNull(store.current())
        assertNull(store.accountId.value)
    }

    @Test fun networkFailureIsReported() = runBlocking {
        server.shutdown()
        try {
            gateway.signIn("ana@exemplo.com", "senha-segura-123")
            fail()
        } catch (e: ApiError) {
            assertTrue(e is ApiError.Network)
        }
    }

    @Test fun codeFlowsUseTheAuthRoutes() = runBlocking {
        repeat(3) { server.enqueue(MockResponse().setResponseCode(204)) }
        gateway.confirmEmail("ana@exemplo.com", "00042")
        gateway.requestPasswordReset("ana@exemplo.com")
        gateway.resetPassword("ana@exemplo.com", "00042", "nova-senha-123")
        val paths = List(3) { server.takeRequest(2, TimeUnit.SECONDS)!!.path }
        assertEquals(
            listOf("/api/v1/auth/email-confirmations/confirm", "/api/v1/auth/password-resets", "/api/v1/auth/password-resets/confirm"),
            paths,
        )
    }

    private val ana = "3f1c2a54-0000-4000-8000-000000000001"
    private val bruno = "3f1c2a54-0000-4000-8000-000000000002"
    private fun profile(id: String) = json("""{"id":"$id","email":"x@exemplo.com","displayName":"X","timezone":"UTC","emailConfirmed":true}""")

    /** Sessão expirada de Ana: o aparelho guarda a conta dela, sem tokens. */
    private fun expiredSessionOf(id: String) {
        store.signIn(app.pequenos.passos.android.data.session.Tokens("A0", "R0"))
        store.bindAccount(id)
        store.markExpired()
        assertEquals(SessionState.Expired, store.state.value)
    }

    @Test fun reSignInToTheSameAccountRestoresTheSession() = runBlocking {
        expiredSessionOf(ana)
        server.enqueue(json("""{"accessToken":"A2","refreshToken":"R2"}"""))
        server.enqueue(profile(ana))
        assertEquals(SignInOutcome.DONE, gateway.signIn("ana@exemplo.com", "senha-segura-123"))
        assertEquals(SessionState.SignedIn, store.state.value)
        assertEquals("A2", store.current()!!.accessToken)
        assertEquals(ana, store.accountId.value)
    }

    @Test fun reSignInToAnotherAccountIsRefusedAndStoresNothing() = runBlocking {
        expiredSessionOf(ana)
        server.enqueue(json("""{"accessToken":"A2","refreshToken":"R2"}"""))
        server.enqueue(profile(bruno))
        server.enqueue(MockResponse().setResponseCode(204))
        try {
            gateway.signIn("bruno@exemplo.com", "senha-segura-123")
            fail()
        } catch (e: DifferentAccountException) {
            // esperado: a tela mostra AccessError.DIFFERENT_ACCOUNT (ver AccessViewModelsTest)
        }
        // A conta do aparelho e o estado "expirada" continuam; os tokens da outra conta não foram guardados.
        assertEquals(SessionState.Expired, store.state.value)
        assertNull(store.current())
        assertEquals(ana, store.accountId.value)
        server.takeRequest(2, TimeUnit.SECONDS) // login
        val me = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("Bearer A2", me.getHeader("Authorization"))
        // O refresh da outra conta é revogado no servidor.
        val logout = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("/api/v1/auth/logout", logout.path)
        assertTrue(logout.body.readUtf8().contains("R2"))
    }

    @Test fun reSignInWhenTheProfileCannotBeReadKeepsTheExpiredState() = runBlocking {
        expiredSessionOf(ana)
        server.enqueue(json("""{"accessToken":"A2","refreshToken":"R2"}"""))
        server.enqueue(MockResponse().setResponseCode(500))
        server.enqueue(MockResponse().setResponseCode(204))
        try {
            gateway.signIn("ana@exemplo.com", "senha-segura-123")
            fail()
        } catch (e: ApiError) {
            assertEquals(AccessError.GENERIC, AccessError.from(e))
        }
        assertEquals(SessionState.Expired, store.state.value)
        assertEquals(ana, store.accountId.value)
    }
}
