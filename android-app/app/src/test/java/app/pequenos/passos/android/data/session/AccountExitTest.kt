package app.pequenos.passos.android.data.session

import app.pequenos.passos.android.data.MutableClock
import app.pequenos.passos.android.data.db.AccountPlanLimits
import app.pequenos.passos.android.data.db.AppDatabase
import app.pequenos.passos.android.data.db.DataScopeKey
import app.pequenos.passos.android.data.db.ModeHolder
import app.pequenos.passos.android.data.db.ModeScope
import app.pequenos.passos.android.data.inMemoryDatabase
import app.pequenos.passos.android.data.remote.ApiError
import app.pequenos.passos.android.data.repository.HabitLogRepository
import app.pequenos.passos.android.data.repository.HabitRepository
import app.pequenos.passos.android.data.repository.PreferencesRepository
import app.pequenos.passos.android.data.repository.RecordsRepository
import app.pequenos.passos.android.domain.model.HabitDraft
import app.pequenos.passos.android.domain.model.HabitResult
import app.pequenos.passos.android.domain.model.PlanLimits
import app.pequenos.passos.android.domain.model.PlanLimitsProvider
import app.pequenos.passos.android.reminders.FakeAlarms
import app.pequenos.passos.android.reminders.FakeNotifier
import app.pequenos.passos.android.reminders.ReminderHabits
import app.pequenos.passos.android.reminders.ReminderScheduler
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.LocalTime
import java.util.UUID
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Sair e excluir a conta: limpeza local, lembretes e dados do modo sem conta intactos. */
@RunWith(RobolectricTestRunner::class)
class AccountExitTest {
    @get:Rule val folder = TemporaryFolder()
    private val clock = MutableClock(Instant.parse("2026-12-16T12:00:00Z"))
    private val alarms = FakeAlarms()
    private val notifier = FakeNotifier()
    private val databases = mutableMapOf<DataScopeKey, AppDatabase>()
    private val account = DataScopeKey.Account("acc-1")
    private lateinit var scheduler: ReminderScheduler
    private lateinit var holder: ModeHolder
    private lateinit var session: SessionStore
    private lateinit var exit: AccountExit
    private val calls = mutableListOf<String>()
    private val deletedFiles = mutableListOf<DataScopeKey>()
    private var remoteFailure: Exception? = null

    @Before fun setUp() {
        val active = object : ReminderHabits {
            override suspend fun find(id: UUID) = holder.current.reminderHabits.find(id)
            override suspend fun all() = holder.current.reminderHabits.all()
        }
        scheduler = ReminderScheduler(active, alarms, notifier, { true }, clock)
        holder = ModeHolder(::open, account) { previous -> scheduler.reschedule(previous) }
        session = SessionStore(File(folder.root, "session.bin"), FakeTokenCipher()).also {
            it.signIn(Tokens("access", "refresh"))
            it.bindAccount("acc-1")
        }
        exit = AccountExit(
            holder, session,
            revokeSession = { calls += "revoke"; session.clear() },
            deleteRemote = { password -> remoteFailure?.let { throw it }; calls += "delete:$password" },
            cancelSync = { calls += "cancelSync" },
            whileSyncIdle = { it() },
            deleteDatabase = { deletedFiles += it },
        )
    }

    @After fun tearDown() = databases.values.forEach { if (it.isOpen) it.close() }

    private fun open(key: DataScopeKey): ModeScope {
        val db = inMemoryDatabase().also { databases[key] = it }
        val isAccount = key is DataScopeKey.Account
        val limits: PlanLimitsProvider = if (isAccount) AccountPlanLimits(db.syncMetaDao()) else PlanLimits.FREE_NO_ACCOUNT
        return ModeScope(
            key, db,
            HabitRepository(db, limits, clock, changes = scheduler, accountMode = isAccount),
            HabitLogRepository(db, limits, clock, accountMode = isAccount),
            RecordsRepository(db), PreferencesRepository(db),
        )
    }

    private suspend fun createHabit(key: DataScopeKey, name: String): UUID {
        val repository = (if (key == holder.current.key) holder.current else holder.scopeFor(key)).habitRepository
        return (repository.create(HabitDraft(name = name, reminderEnabled = true, reminderTime = LocalTime.of(20, 0))) as HabitResult.Saved).habit.id
    }

    @Test fun `sign out clears the session, the account database and the account reminders, and restores the local ones`() = runBlocking {
        val local = createHabit(DataScopeKey.NoAccount, "Sem conta")
        val remote = createHabit(account, "Da conta")
        assertNotNull(alarms.reminders[remote])

        exit.signOut()

        assertEquals(listOf("revoke", "cancelSync"), calls)
        assertEquals(SessionState.SignedOut, session.state.value)
        assertNull(session.accountId.value)
        assertEquals(DataScopeKey.NoAccount, holder.current.key)
        assertFalse("o banco da conta foi fechado", databases.getValue(account).isOpen)
        assertEquals(listOf<DataScopeKey>(account), deletedFiles)
        assertNull("o lembrete da conta foi cancelado", alarms.reminders[remote])
        assertNotNull("o lembrete sem conta foi restaurado", alarms.reminders[local])
    }

    @Test fun `sign out leaves the no-account data untouched`() = runBlocking {
        createHabit(DataScopeKey.NoAccount, "Sem conta")
        createHabit(account, "Da conta")
        exit.signOut()
        assertEquals(listOf("Sem conta"), holder.current.database.habitDao().getAll().map { it.name })
    }

    @Test fun `sign out discards unsynced changes together with the account database`() = runBlocking {
        createHabit(account, "Pendente")
        assertEquals(1, holder.current.database.habitDao().getPending().size)
        exit.signOut()
        assertTrue(deletedFiles.contains(account))
    }

    @Test fun `delete account removes the remote account first and then cleans up like sign out`() = runBlocking {
        createHabit(DataScopeKey.NoAccount, "Sem conta")
        val remote = createHabit(account, "Da conta")

        exit.deleteAccount("senha-segura-123")

        assertEquals(listOf("delete:senha-segura-123", "cancelSync"), calls)
        assertEquals(SessionState.SignedOut, session.state.value)
        assertEquals(DataScopeKey.NoAccount, holder.current.key)
        assertEquals(listOf<DataScopeKey>(account), deletedFiles)
        assertNull(alarms.reminders[remote])
        assertEquals(listOf("Sem conta"), holder.current.database.habitDao().getAll().map { it.name })
    }

    @Test fun `a refused deletion keeps the session and every local copy`() = runBlocking {
        createHabit(account, "Da conta")
        remoteFailure = ApiError.Http(401, "INVALID_CREDENTIALS", null)
        try {
            exit.deleteAccount("errada")
            fail("esperava ApiError")
        } catch (_: ApiError) {
        }
        assertEquals(SessionState.SignedIn, session.state.value)
        assertEquals(account, holder.current.key)
        assertTrue(databases.getValue(account).isOpen)
        assertTrue(deletedFiles.isEmpty())
        assertTrue(calls.isEmpty())
    }

    @Test fun `a network failure on deletion keeps everything too`() = runBlocking {
        remoteFailure = ApiError.Network(IOException("sem rede"))
        try {
            exit.deleteAccount("senha-segura-123")
            fail("esperava ApiError")
        } catch (_: ApiError) {
        }
        assertEquals(SessionState.SignedIn, session.state.value)
        assertTrue(deletedFiles.isEmpty())
    }

    @Test fun `signing out twice is harmless`() = runBlocking {
        exit.signOut()
        exit.signOut()
        assertEquals(listOf<DataScopeKey>(account), deletedFiles)
    }

    @Test fun `sign out finishes the cleanup even if the screen that asked for it is torn down`() = runBlocking {
        createHabit(account, "Da conta")
        var job: Job? = null
        val cancelling = AccountExit(
            holder, session,
            // Apagar a sessão troca o banco, o que desfaz a tela (e o escopo) de quem pediu a saída.
            revokeSession = { session.clear(); job?.cancel() },
            deleteRemote = { },
            cancelSync = { },
            whileSyncIdle = { it() },
            deleteDatabase = { deletedFiles += it },
        )
        job = launch { cancelling.signOut() }
        job.join()
        assertEquals(listOf<DataScopeKey>(account), deletedFiles)
        assertFalse(databases.getValue(account).isOpen)
    }
}
