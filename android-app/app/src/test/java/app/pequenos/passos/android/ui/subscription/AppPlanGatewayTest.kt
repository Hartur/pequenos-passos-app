package app.pequenos.passos.android.ui.subscription

import app.pequenos.passos.android.data.db.AccountPlanLimits
import app.pequenos.passos.android.data.db.AppDatabase
import app.pequenos.passos.android.data.db.SyncMetaEntity
import app.pequenos.passos.android.data.inMemoryDatabase
import app.pequenos.passos.android.data.remote.ApiClient
import app.pequenos.passos.android.data.remote.ApiError
import app.pequenos.passos.android.data.remote.SubscriptionApi
import app.pequenos.passos.android.data.session.FakeTokenCipher
import app.pequenos.passos.android.data.session.SessionStore
import app.pequenos.passos.android.data.session.Tokens
import app.pequenos.passos.android.data.sync.SyncOutcome
import app.pequenos.passos.android.domain.model.PlanLimits
import java.io.File
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AppPlanGatewayTest {
    @get:Rule val folder = TemporaryFolder()
    private lateinit var server: MockWebServer
    private lateinit var db: AppDatabase
    private lateinit var gateway: AppPlanGateway
    private var syncs = 0
    private var syncOutcome: SyncOutcome = SyncOutcome.Completed(0, 0)
    private var exits = 0

    @Before fun setUp() {
        server = MockWebServer().apply { start() }
        val store = SessionStore(File(folder.root, "session.bin"), FakeTokenCipher())
        store.signIn(Tokens("ACCESS", "REFRESH"))
        db = inMemoryDatabase()
        gateway = AppPlanGateway(SubscriptionApi(ApiClient(server.url("/api/v1/"), store)), db.syncMetaDao(), flowOf(0), { syncs++; syncOutcome }) { exits++ }
    }

    @After fun tearDown() {
        server.shutdown()
        db.close()
    }

    private fun json(body: String, code: Int = 200) =
        MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body)

    private val activeBody = """{"status":"ACTIVE","periodEndAt":"2027-01-17T10:00:00Z","cancelAtPeriodEnd":false,"hiddenHabitCount":0,"paymentNotice":"Simulado."}"""

    private fun meta() = runBlocking { db.syncMetaDao().get() }

    @Test fun planFollowsTheAccountBlockSavedByTheSync() = runBlocking {
        assertEquals(PlanLimits.FREE, gateway.plan.first().limits)
        db.syncMetaDao().put(
            SyncMetaEntity(plan = "PREMIUM", activeHabitsLimit = 30, dailyLogsLimit = 5, hiddenHabitCount = 2, removalAt = Instant.parse("2027-03-18T10:00:00Z")),
        )
        val plan = gateway.plan.first()
        assertTrue(plan.premium)
        assertEquals(PlanLimits.PREMIUM, plan.limits)
        assertEquals(PlanLimits.PREMIUM, AccountPlanLimits(db.syncMetaDao()).current())
        assertEquals(2, plan.hiddenHabitCount)
    }

    @Test fun subscribeSyncsSoThePlanComesFromTheAccount() = runBlocking {
        server.enqueue(json(activeBody))
        val info = gateway.subscribe()
        assertEquals(Instant.parse("2027-01-17T10:00:00Z"), info.periodEnd)
        assertEquals(1, syncs)
        // A sincronização completou: o plano vem dela, sem gravar nada por conta própria.
        assertEquals(null, meta())
    }

    @Test fun subscribeWithoutNetworkForTheSyncAppliesThePremiumLimitsLocally() = runBlocking {
        syncOutcome = SyncOutcome.Unavailable(RuntimeException("sem rede"))
        db.syncMetaDao().put(SyncMetaEntity(plan = "FREE", activeHabitsLimit = 1, dailyLogsLimit = 1, activeHabitChoicePending = true, hiddenHabitCount = 3))
        server.enqueue(json(activeBody))
        gateway.subscribe()
        val saved = meta()!!
        assertEquals("PREMIUM", saved.plan)
        assertEquals(30, saved.activeHabitsLimit)
        assertEquals(5, saved.dailyLogsLimit)
        assertFalse(saved.activeHabitChoicePending)
        assertEquals(3, saved.hiddenHabitCount)
    }

    @Test fun failedSubscribeChangesNothing() = runBlocking {
        server.enqueue(json("""{"title":"x","status":402,"detail":"d","code":"PREMIUM_PAYMENT_NOT_APPROVED"}""", 402))
        val failure = runCatching { gateway.subscribe() }.exceptionOrNull()
        assertTrue(failure is ApiError.Http)
        assertEquals(0, syncs)
        assertEquals(null, meta())
    }

    @Test fun cancelAndResumeSync() = runBlocking {
        server.enqueue(json(activeBody.replace("false", "true")))
        server.enqueue(json(activeBody))
        assertTrue(gateway.cancel().cancelAtPeriodEnd)
        assertFalse(gateway.resume().cancelAtPeriodEnd)
        assertEquals(2, syncs)
    }

    private val choiceBody = """{"pending":true,"removalAt":"2027-03-18T10:00:00Z","candidates":[{"id":"h1","name":"Leitura","category":"leitura","lastLogDate":"2026-12-10"}]}"""

    @Test fun choiceListsCandidatesWithoutTouchingThePendingFlag() = runBlocking {
        db.syncMetaDao().put(SyncMetaEntity(activeHabitChoicePending = true))
        server.enqueue(json(choiceBody))
        val info = gateway.loadChoice()
        assertEquals(LocalDate.of(2026, 12, 10), info.candidates.single().lastLogDate)
        assertTrue(meta()!!.activeHabitChoicePending)
        assertEquals(0, syncs)
    }

    @Test fun choosingClearsThePendingFlagRightAwayAndSyncs() = runBlocking {
        db.syncMetaDao().put(SyncMetaEntity(activeHabitChoicePending = true))
        server.enqueue(MockResponse().setResponseCode(204))
        gateway.choose("h1")
        assertFalse(meta()!!.activeHabitChoicePending)
        assertFalse(gateway.pending.first())
        assertEquals(1, syncs)
    }

    @Test fun alreadyChosenCountsAsDone() = runBlocking {
        db.syncMetaDao().put(SyncMetaEntity(activeHabitChoicePending = true))
        server.enqueue(json("""{"title":"x","status":409,"detail":"d","code":"ACTIVE_HABIT_ALREADY_CHOSEN"}""", 409))
        gateway.choose("h1")
        assertFalse(meta()!!.activeHabitChoicePending)
        assertEquals(1, syncs)
    }

    @Test fun otherChoiceFailuresKeepTheChoicePending() = runBlocking {
        db.syncMetaDao().put(SyncMetaEntity(activeHabitChoicePending = true))
        server.enqueue(json("""{"title":"x","status":404,"detail":"d","code":"HABIT_NOT_FOUND"}""", 404))
        assertTrue(runCatching { gateway.choose("h1") }.isFailure)
        assertTrue(meta()!!.activeHabitChoicePending)
        assertEquals(0, syncs)
    }

    @Test fun anAccountResolvedElsewhereClearsThePendingFlagOnLoad() = runBlocking {
        db.syncMetaDao().put(SyncMetaEntity(activeHabitChoicePending = true))
        server.enqueue(json("""{"pending":false,"removalAt":null,"candidates":[]}"""))
        assertFalse(gateway.loadChoice().pending)
        assertFalse(meta()!!.activeHabitChoicePending)
        assertEquals(1, syncs)
    }

    @Test fun signOutDelegatesToTheAccountExit() = runBlocking {
        gateway.signOut()
        assertEquals(1, exits)
    }
}
