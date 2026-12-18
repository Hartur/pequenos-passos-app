package app.pequenos.passos.android.ui

import app.pequenos.passos.android.data.db.AppDatabase
import app.pequenos.passos.android.data.db.SyncIssueEntity
import app.pequenos.passos.android.data.db.SyncMetaEntity
import app.pequenos.passos.android.data.inMemoryDatabase
import app.pequenos.passos.android.data.session.AccountExit
import app.pequenos.passos.android.data.sync.NOW
import app.pequenos.passos.android.data.sync.SyncStatus
import app.pequenos.passos.android.data.sync.habitRow
import app.pequenos.passos.android.data.sync.logRow
import app.pequenos.passos.android.data.sync.SyncOutcome
import app.pequenos.passos.android.ui.more.AppAccountMoreGateway
import app.pequenos.passos.android.ui.more.IssueKind
import app.pequenos.passos.android.data.db.DataScopeKey
import app.pequenos.passos.android.data.db.ModeHolder
import app.pequenos.passos.android.data.db.ModeScope
import app.pequenos.passos.android.data.repository.HabitLogRepository
import app.pequenos.passos.android.data.repository.HabitRepository
import app.pequenos.passos.android.data.repository.PreferencesRepository
import app.pequenos.passos.android.data.repository.RecordsRepository
import app.pequenos.passos.android.data.session.FakeTokenCipher
import app.pequenos.passos.android.data.session.SessionStore
import app.pequenos.passos.android.domain.model.PlanLimits
import java.io.File
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Pendências e contagens lidas do banco da conta. */
@RunWith(RobolectricTestRunner::class)
class AppAccountMoreGatewayTest {
    @get:Rule val folder = TemporaryFolder()
    private lateinit var db: AppDatabase
    private lateinit var gateway: AppAccountMoreGateway

    @Before fun setUp() {
        db = inMemoryDatabase()
        val noAccount = DataScopeKey.NoAccount
        val holder = ModeHolder(
            { key -> ModeScope(key, db, HabitRepository(db, PlanLimits.FREE_NO_ACCOUNT), HabitLogRepository(db, PlanLimits.FREE_NO_ACCOUNT), RecordsRepository(db), PreferencesRepository(db)) },
            noAccount,
        )
        val exit = AccountExit(
            modeHolder = holder,
            session = SessionStore(File(folder.root, "session.bin"), FakeTokenCipher()),
            revokeSession = {}, deleteRemote = {}, cancelSync = {}, whileSyncIdle = { it() }, deleteDatabase = {},
        )
        gateway = AppAccountMoreGateway(db, flowOf(SyncStatus.Synced(null)), { SyncOutcome.Completed(0, 0) }, exit)
    }

    @After fun tearDown() = db.close()

    private fun habitJson(name: String) =
        """{"type":"HABIT","op":"UPSERT","id":"${UUID.randomUUID()}","baseVersion":2,"habit":{"name":"$name","frequency":"DAILY","startDate":"2026-12-01"}}"""

    private fun logJson() =
        """{"type":"HABIT_LOG","op":"UPSERT","id":"${UUID.randomUUID()}","log":{"habitId":"${UUID.randomUUID()}","date":"2026-12-16","timezone":"UTC","status":"DONE","source":"ANDROID","declaredAt":"2026-12-16T20:00:00Z"}}"""

    private suspend fun issue(type: String, code: String, json: String) =
        db.syncMetaDao().insertIssue(SyncIssueEntity(entityType = type, entityId = UUID.randomUUID(), code = code, localJson = json, createdAt = NOW))

    @Test fun `issues carry the kind, the habit name and the log date`() = runBlocking {
        issue("HABIT", "VERSION_CONFLICT", habitJson("Leitura"))
        issue("HABIT_LOG", "PLAN_LIMIT_DAILY_LOGS", logJson())
        issue("HABIT_LOG", "HABIT_REMOVED", logJson())
        issue("HABIT", "SOMETHING_NEW", "não é json")
        val issues = gateway.issues.first { it.size == 4 }
        assertEquals(listOf(IssueKind.CONFLICT, IssueKind.LIMIT, IssueKind.REMOVED, IssueKind.OTHER), issues.map { it.kind })
        assertEquals("Leitura", issues[0].habitName)
        assertEquals(LocalDate.of(2026, 12, 16), issues[1].logDate)
        assertNull("conteúdo ilegível não derruba a lista", issues[3].habitName)
    }

    @Test fun `dismissing removes the issue and keeps the local item`() = runBlocking {
        val habit = habitRow()
        db.habitDao().insert(habit)
        val id = issue("HABIT", "VERSION_CONFLICT", habitJson("Leitura"))
        gateway.dismissIssue(id)
        assertEquals(0, gateway.issues.first().size)
        assertEquals(habit.id, db.habitDao().getById(habit.id)!!.id)
    }

    @Test fun `unsynced count adds pending habits and logs`() = runBlocking {
        val habit = habitRow()
        db.habitDao().insert(habit)
        db.habitLogDao().insert(logRow(habit.id))
        db.habitDao().insert(habitRow(state = app.pequenos.passos.android.domain.model.SyncState.SYNCED, serverVersion = 1))
        assertEquals(2, gateway.unsyncedCount.first())
    }

    @Test fun `unsynced count also includes refused items, which sign out discards even after the notice was dismissed`() = runBlocking {
        val blocked = habitRow(state = app.pequenos.passos.android.domain.model.SyncState.BLOCKED)
        db.habitDao().insert(blocked)
        db.habitLogDao().insert(logRow(blocked.id, state = app.pequenos.passos.android.domain.model.SyncState.BLOCKED))
        assertEquals(2, gateway.unsyncedCount.first())
    }

    @Test fun `last sync comes from the account state`() = runBlocking {
        assertNull(gateway.lastSyncAt.first())
        db.syncMetaDao().put(SyncMetaEntity(lastSyncAt = NOW))
        assertEquals(NOW, gateway.lastSyncAt.first { it != null })
    }
}
