package app.pequenos.passos.android.data.remote

import app.pequenos.passos.android.data.session.FakeTokenCipher
import app.pequenos.passos.android.data.session.SessionStore
import app.pequenos.passos.android.data.session.Tokens
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SubscriptionApiTest {
    @get:Rule val folder = TemporaryFolder()
    private lateinit var server: MockWebServer
    private lateinit var api: SubscriptionApi

    @Before fun setUp() {
        server = MockWebServer().apply { start() }
        val store = SessionStore(File(folder.root, "session.bin"), FakeTokenCipher())
        store.signIn(Tokens("ACCESS", "REFRESH"))
        api = SubscriptionApi(ApiClient(server.url("/api/v1/"), store))
    }

    @After fun tearDown() = server.shutdown()

    private fun json(body: String, code: Int = 200) =
        MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body)

    @Test fun getReadsAnAccountWithoutSubscription() = runBlocking {
        server.enqueue(json("""{"id":null,"status":null,"provider":null,"periodStartAt":null,"periodEndAt":null,"cancelAtPeriodEnd":null,"paymentSimulated":true,"hiddenHabitCount":2,"removalAt":"2027-03-18T10:00:00Z","paymentNotice":"Pagamento simulado."}"""))
        val subscription = api.get()
        assertNull(subscription.status)
        assertEquals(2, subscription.hiddenHabitCount)
        assertEquals("Pagamento simulado.", subscription.paymentNotice)
        val request = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("GET", request.method)
        assertEquals("/api/v1/me/subscription", request.path)
        assertEquals("Bearer ACCESS", request.getHeader("Authorization"))
    }

    @Test fun subscribeCancelAndResumePostAuthenticatedWithAnEmptyObject() = runBlocking {
        repeat(3) {
            server.enqueue(json("""{"status":"UNKNOWN_FUTURE_VALUE","periodEndAt":"2027-01-17T10:00:00Z","cancelAtPeriodEnd":${it == 1},"hiddenHabitCount":0}"""))
        }
        assertEquals(false, api.subscribe().cancelAtPeriodEnd)
        assertEquals(true, api.cancel().cancelAtPeriodEnd)
        api.resume()
        val expected = listOf("/api/v1/me/subscription", "/api/v1/me/subscription/cancel", "/api/v1/me/subscription/resume")
        for (path in expected) {
            val request = server.takeRequest(2, TimeUnit.SECONDS)!!
            assertEquals("POST", request.method)
            assertEquals(path, request.path)
            assertEquals("Bearer ACCESS", request.getHeader("Authorization"))
            assertEquals("{}", request.body.readUtf8())
        }
    }

    @Test fun activeHabitChoiceListsCandidatesAndChoosing() = runBlocking {
        server.enqueue(json("""{"pending":true,"removalAt":"2027-03-18T10:00:00Z","candidates":[{"id":"h1","name":"Leitura","category":"leitura","lastLogDate":"2026-12-10","removalScheduledAt":"2027-03-18T10:00:00Z"},{"id":"h2","name":"Caminhada","category":null,"lastLogDate":null}]}"""))
        server.enqueue(MockResponse().setResponseCode(204))
        val choice = api.activeHabitChoice()
        assertTrue(choice.pending)
        assertEquals(listOf("Leitura", "Caminhada"), choice.candidates.map { it.name })
        api.chooseHabit("h2")
        server.takeRequest(2, TimeUnit.SECONDS)
        val post = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("/api/v1/me/active-habit", post.path)
        assertEquals("""{"habitId":"h2"}""", post.body.readUtf8())
        assertEquals("Bearer ACCESS", post.getHeader("Authorization"))
    }

    @Test fun alreadyChosenIsAStableCode() = runBlocking {
        server.enqueue(json("""{"title":"x","status":409,"detail":"d","code":"ACTIVE_HABIT_ALREADY_CHOSEN"}""", 409))
        val error = runCatching { api.chooseHabit("h1") }.exceptionOrNull() as ApiError
        assertEquals(ApiCodes.ACTIVE_HABIT_ALREADY_CHOSEN, error.code)
        assertFalse(error is ApiError.Network)
    }
}
