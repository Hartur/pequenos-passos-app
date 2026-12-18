package app.pequenos.passos.android.data.sync

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import app.pequenos.passos.android.data.db.AccountPlanLimits
import app.pequenos.passos.android.data.db.DataScopeKey
import app.pequenos.passos.android.data.db.ModeScope
import app.pequenos.passos.android.data.repository.HabitLogRepository
import app.pequenos.passos.android.data.repository.HabitRepository
import app.pequenos.passos.android.data.repository.PreferencesRepository
import app.pequenos.passos.android.data.repository.RecordsRepository
import app.pequenos.passos.android.data.session.SessionState
import app.pequenos.passos.android.domain.model.HabitDraft
import app.pequenos.passos.android.domain.model.HabitResult
import app.pequenos.passos.android.domain.model.SyncState
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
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
import org.robolectric.annotation.Config

/** Aplicação de teste: entrega ao [SyncWorker] o controlador montado pelo teste. */
class SyncTestApplication : Application(), SyncControllerProvider {
    override val syncController: SyncController get() = controller

    companion object {
        lateinit var controller: SyncController
    }
}

/** Gatilhos, trabalho em segundo plano e estado da sincronização. */
@RunWith(RobolectricTestRunner::class)
@Config(application = SyncTestApplication::class)
class SyncSchedulingTest {
    @get:Rule val folder = TemporaryFolder()
    private lateinit var context: Context
    private lateinit var h: SyncHarness
    private lateinit var scope: ModeScope
    private lateinit var scopes: MutableStateFlow<ModeScope>
    private val writes = mutableListOf<Unit>()
    private val calls = mutableListOf<String>()

    private val recordingScheduler = object : SyncScheduler {
        override fun ensurePeriodic() { calls += "periodic" }
        override fun requestSync(debounced: Boolean) { calls += if (debounced) "debounced" else "now" }
        override fun cancelAll() { calls += "cancel" }
    }

    @Before fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, Configuration.Builder().build())
        h = SyncHarness(folder.root)
        val limits = AccountPlanLimits(h.db.syncMetaDao())
        scope = ModeScope(
            key = DataScopeKey.Account("acc"), database = h.db,
            habitRepository = HabitRepository(h.db, limits, h.clock, accountMode = true, onLocalWrite = { calls += "write" }),
            habitLogRepository = HabitLogRepository(h.db, limits, h.clock, accountMode = true, onLocalWrite = { calls += "write" }),
            recordsRepository = RecordsRepository(h.db), preferencesRepository = PreferencesRepository(h.db),
        )
        scopes = MutableStateFlow(scope)
    }

    @After fun tearDown() = h.close()

    private fun controller(scheduler: SyncScheduler = recordingScheduler) =
        SyncController(scopes, h.store, h.api, scheduler, h.clock)

    @Test fun `the scheduler keeps one periodic job every 6 hours that needs network with exponential backoff`() {
        val scheduler = WorkManagerSyncScheduler(context)
        scheduler.ensurePeriodic()
        scheduler.ensurePeriodic()

        val infos = WorkManager.getInstance(context).getWorkInfosForUniqueWork(WorkManagerSyncScheduler.PERIODIC).get()
        assertEquals(1, infos.size)
        val info = infos.single()
        assertEquals(WorkInfo.State.ENQUEUED, info.state)
        assertEquals(NetworkType.CONNECTED, info.constraints.requiredNetworkType)
        assertEquals(TimeUnit.HOURS.toMillis(6), info.periodicityInfo!!.repeatIntervalMillis)
    }

    @Test fun `a sync request is a single unique job that waits for network and debounces writes`() {
        val scheduler = WorkManagerSyncScheduler(context)
        scheduler.requestSync(debounced = true)
        scheduler.requestSync(debounced = true)
        scheduler.requestSync(debounced = false)

        val infos = WorkManager.getInstance(context).getWorkInfosForUniqueWork(WorkManagerSyncScheduler.NOW).get()
        assertEquals(1, infos.size)
        assertEquals(NetworkType.CONNECTED, infos.single().constraints.requiredNetworkType)
        assertTrue(infos.single().initialDelayMillis > 0)
    }

    @Test fun `cancelling removes both jobs`() {
        val scheduler = WorkManagerSyncScheduler(context)
        scheduler.ensurePeriodic()
        scheduler.requestSync(debounced = false)
        scheduler.cancelAll()

        val manager = WorkManager.getInstance(context)
        assertTrue(manager.getWorkInfosForUniqueWork(WorkManagerSyncScheduler.PERIODIC).get().all { it.state == WorkInfo.State.CANCELLED })
        assertTrue(manager.getWorkInfosForUniqueWork(WorkManagerSyncScheduler.NOW).get().all { it.state == WorkInfo.State.CANCELLED })
    }

    @Test fun `opening the app schedules the periodic job and an immediate sync`() {
        controller().onAppOpen()
        assertEquals(listOf("periodic", "now"), calls)
        controller().onSignedOut()
        assertEquals("cancel", calls.last())
    }

    @Test fun `account mode writes ask for a debounced sync without waiting for it`() = runBlocking {
        val ctrl = controller()
        val habits = HabitRepository(h.db, AccountPlanLimits(h.db.syncMetaDao()), h.clock, accountMode = true, onLocalWrite = ctrl::onLocalWrite)

        val saved = habits.create(HabitDraft(name = "Ler")) as HabitResult.Saved

        assertEquals(listOf("debounced"), calls)
        // A gravação é local e já está pendente; nenhuma chamada de rede foi feita.
        assertEquals(SyncState.PENDING, h.db.habitDao().getById(saved.habit.id)!!.syncState)
        assertEquals(0, h.fake.server.requestCount)
    }

    @Test fun `without an account nothing is scheduled by writes`() = runBlocking {
        val habits = HabitRepository(h.db, accountMode = false, onLocalWrite = { calls += "write" })
        habits.create(HabitDraft(name = "Ler"))
        assertTrue(calls.isEmpty())
    }

    @Test fun `the worker succeeds after syncing and retries when the server is unavailable`() = runBlocking {
        SyncTestApplication.controller = controller()
        val worker = TestListenableWorkerBuilder<SyncWorker>(context).build()

        assertEquals(ListenableWorker.Result.success(), worker.doWork())

        h.fake.failPushWith(503)
        h.db.habitDao().insert(habitRow())
        assertEquals(ListenableWorker.Result.retry(), TestListenableWorkerBuilder<SyncWorker>(context).build().doWork())
    }

    @Test fun `the worker does not retry when the session expired and leaves data pending`() = runBlocking {
        SyncTestApplication.controller = controller()
        val id = UUID.randomUUID()
        h.db.habitDao().insert(habitRow(id))
        h.fake.failPushWith(401)

        assertEquals(ListenableWorker.Result.success(), TestListenableWorkerBuilder<SyncWorker>(context).build().doWork())

        assertEquals(SessionState.Expired, h.store.state.value)
        assertEquals(SyncState.PENDING, h.db.habitDao().getById(id)!!.syncState)
        // Sem sessão, nenhuma nova chamada de rede é tentada.
        val requests = h.fake.server.requestCount
        assertEquals(SyncOutcome.SessionExpired, controller().syncNow())
        assertEquals(requests, h.fake.server.requestCount)
    }

    @Test fun `status follows pending count, last result and session`() = runBlocking {
        val ctrl = controller()
        assertEquals(SyncStatus.Synced(null), ctrl.status.first())

        h.db.habitDao().insert(habitRow())
        assertEquals(SyncStatus.Pending(1), ctrl.status.first())

        h.fake.failPushWith(503)
        ctrl.syncNow()
        assertEquals(SyncStatus.Unavailable, ctrl.status.first())

        h.fake.failPushWith(null)
        ctrl.syncNow()
        assertEquals(SyncStatus.Synced(h.clock.instant()), ctrl.status.first())

        h.store.markExpired()
        assertEquals(SyncStatus.SessionExpired, ctrl.status.first())
    }

    @Test fun `no account mode reports no account and does not sync`() = runBlocking {
        val noAccount = ModeScope(
            DataScopeKey.NoAccount, h.db, scope.habitRepository, scope.habitLogRepository, scope.recordsRepository, scope.preferencesRepository,
        )
        scopes.value = noAccount
        val ctrl = controller()

        assertEquals(SyncStatus.NoAccount, ctrl.status.first())
        assertEquals(SyncOutcome.NoAccount, ctrl.syncNow())
        assertEquals(0, h.fake.server.requestCount)
        assertFalse(calls.contains("now"))
    }

    @Test fun `a sync waiting behind sign out does not run on the account that left`() = runBlocking {
        val ctrl = controller()
        val noAccount = ModeScope(
            DataScopeKey.NoAccount, h.db, scope.habitRepository, scope.habitLogRepository, scope.recordsRepository, scope.preferencesRepository,
        )
        var outcome: SyncOutcome? = null
        ctrl.whileIdle {
            // O pedido passou pelas verificações e espera a vez; enquanto isso a conta sai.
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch { outcome = ctrl.syncNow() }
            kotlinx.coroutines.delay(200)
            h.store.clear()
            scopes.value = noAccount
        }
        kotlinx.coroutines.withTimeout(5_000) { while (outcome == null) kotlinx.coroutines.delay(10) }
        assertEquals(SyncOutcome.NoAccount, outcome)
        assertEquals(0, h.fake.server.requestCount)
    }
}
