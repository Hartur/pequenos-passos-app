package app.pequenos.passos.android.data.migration

import app.pequenos.passos.android.data.MutableClock
import app.pequenos.passos.android.data.db.AccountPlanLimits
import app.pequenos.passos.android.data.db.AppDatabase
import app.pequenos.passos.android.data.inMemoryDatabase
import app.pequenos.passos.android.data.sync.NOW
import app.pequenos.passos.android.data.sync.habitRow
import app.pequenos.passos.android.data.sync.logRow
import app.pequenos.passos.android.domain.model.LogOrigin
import app.pequenos.passos.android.domain.model.PlanLimits
import app.pequenos.passos.android.domain.model.SyncState
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Migração com os dois bancos Room reais (Robolectric): o API é representado pelo estado `PENDING` na conta. */
@RunWith(RobolectricTestRunner::class)
class LocalDataMigratorTest {
    private lateinit var local: AppDatabase
    private lateinit var account: AppDatabase
    private val changed = CopyOnWriteArrayList<UUID>()
    private val clock = MutableClock(NOW.plusSeconds(3600))

    @Before fun setUp() { local = inMemoryDatabase(); account = inMemoryDatabase() }

    @After fun tearDown() { local.close(); account.close() }

    private fun migrator(limits: PlanLimits = PlanLimits.FREE) =
        LocalDataMigrator(local, account, limits, clock) { changed += it }

    private suspend fun localHabit(archived: Boolean = false, name: String = "Ler", createdOffset: Long = 0) =
        habitRow(state = SyncState.LOCAL_ONLY, name = name).copy(
            archivedAt = if (archived) NOW else null, createdAt = NOW.plusSeconds(createdOffset),
        ).also { local.habitDao().insert(it) }

    private suspend fun accountHabit(name: String = "Correr", archived: Boolean = false) =
        habitRow(state = SyncState.SYNCED, serverVersion = 3, version = 3, name = name)
            .copy(archivedAt = if (archived) NOW else null).also { account.habitDao().insert(it) }

    @Test fun emptyAccountMovesHabitsAndLogsKeepingIdsAndDeclaredData() = runBlocking {
        val habit = localHabit()
        val log = logRow(habit.id, state = SyncState.LOCAL_ONLY, origin = LogOrigin.NOTIFICATION)
        local.habitLogDao().insert(log)

        val offer = migrator().inspect()!!
        assertFalse(offer.needsChoice)
        assertEquals(1, offer.habitCount); assertEquals(1, offer.logCount)

        val result = migrator().migrate(null) as MigrationResult.Migrated
        assertEquals(1, result.habits); assertEquals(1, result.logs)

        val moved = account.habitDao().getById(habit.id)!!
        assertEquals(SyncState.PENDING, moved.syncState); assertNull(moved.serverVersion); assertNull(moved.archivedAt)
        val movedLog = account.habitLogDao().getById(log.id)!!
        assertEquals(SyncState.PENDING, movedLog.syncState); assertNull(movedLog.serverVersion)
        assertEquals(log.declaredAt, movedLog.declaredAt); assertEquals(LogOrigin.NOTIFICATION, movedLog.origin)
        assertEquals(log.timezone, movedLog.timezone)
        assertTrue(local.habitDao().getAll().isEmpty())
        assertNull(local.habitLogDao().getById(log.id))
        assertTrue(habit.id in changed)
    }

    @Test fun archivedLocalHabitKeepsItsHistoryAndNeverNeedsAChoice() = runBlocking {
        accountHabit()
        val archived = localHabit(archived = true)
        local.habitLogDao().insert(logRow(archived.id, state = SyncState.LOCAL_ONLY))
        local.habitLogDao().insert(logRow(archived.id, date = LocalDate.parse("2026-12-15"), state = SyncState.LOCAL_ONLY))

        assertFalse(migrator().inspect()!!.needsChoice)
        migrator().migrate(null)

        assertNotNull(account.habitDao().getById(archived.id)!!.archivedAt)
        assertEquals(2, account.habitLogDao().getByHabitIncludingDeleted(archived.id).size)
        assertEquals(1, account.habitDao().getAll().count { it.archivedAt == null })
    }

    @Test fun freeAccountWithActiveHabitAsksAndLocalChoiceArchivesTheAccountHabit() = runBlocking {
        val remote = accountHabit()
        val mine = localHabit()
        assertTrue(migrator().inspect()!!.needsChoice)

        val result = migrator().migrate(ActiveChoice.LOCAL) as MigrationResult.Migrated
        assertEquals(1, result.archivedAccount)
        val archivedRemote = account.habitDao().getById(remote.id)!!
        assertNotNull(archivedRemote.archivedAt)
        assertEquals(SyncState.PENDING, archivedRemote.syncState); assertEquals(4, archivedRemote.version)
        assertEquals(3L, archivedRemote.serverVersion) // base para o envio
        assertNull(account.habitDao().getById(mine.id)!!.archivedAt)
        assertTrue(remote.id in changed)
    }

    @Test fun accountChoiceImportsTheLocalHabitArchivedWithItsLogs() = runBlocking {
        val remote = accountHabit()
        val mine = localHabit()
        local.habitLogDao().insert(logRow(mine.id, state = SyncState.LOCAL_ONLY))

        val result = migrator().migrate(ActiveChoice.ACCOUNT) as MigrationResult.Migrated
        assertEquals(1, result.archivedLocal)
        assertNull(account.habitDao().getById(remote.id)!!.archivedAt)
        val imported = account.habitDao().getById(mine.id)!!
        assertEquals(clock.instant(), imported.archivedAt)
        assertEquals(1, account.habitLogDao().getByHabitIncludingDeleted(mine.id).size)
        assertTrue(local.habitDao().getAll().isEmpty())
    }

    @Test fun premiumAccountWithRoomKeepsBothActiveWithoutAsking() = runBlocking {
        accountHabit()
        val mine = localHabit()
        assertFalse(migrator(PlanLimits.PREMIUM).inspect()!!.needsChoice)
        migrator(PlanLimits.PREMIUM).migrate(null)
        assertNull(account.habitDao().getById(mine.id)!!.archivedAt)
    }

    @Test fun fullPremiumAccountImportsTheLocalHabitArchivedWithoutAsking() = runBlocking {
        repeat(30) { accountHabit(name = "H$it") }
        val mine = localHabit()
        assertFalse(migrator(PlanLimits.PREMIUM).inspect()!!.needsChoice)
        migrator(PlanLimits.PREMIUM).migrate(ActiveChoice.LOCAL) // escolha ignorada: não há pergunta nesse caso
        assertNotNull(account.habitDao().getById(mine.id)!!.archivedAt)
        assertEquals(30, account.habitDao().getAll().count { it.archivedAt == null })
    }

    @Test fun repeatingAfterAFailureDoesNotDuplicateOrLoseData() = runBlocking {
        val habit = localHabit()
        val log = logRow(habit.id, state = SyncState.LOCAL_ONLY)
        local.habitLogDao().insert(log)
        // Cópia gravada na conta, mas o aplicativo fechou antes de esvaziar o banco sem conta.
        account.habitDao().insert(habit.copy(syncState = SyncState.PENDING, version = 1))
        account.habitLogDao().insert(log.copy(syncState = SyncState.PENDING))

        assertNull(migrator().inspect()) // nada novo: conclui a limpeza
        assertTrue(local.habitDao().getAll().isEmpty())
        assertEquals(1, account.habitDao().getAll().size)
        assertEquals(1, account.habitLogDao().getByHabitIncludingDeleted(habit.id).size)
    }

    @Test fun repeatingKeepsRowsAlreadySyncedInTheAccount() = runBlocking {
        val habit = localHabit()
        val synced = habit.copy(syncState = SyncState.SYNCED, serverVersion = 1)
        account.habitDao().insert(synced)
        local.habitLogDao().insert(logRow(habit.id, state = SyncState.LOCAL_ONLY))

        val result = migrator().migrate(null) as MigrationResult.Migrated
        assertEquals(0, result.habits); assertEquals(1, result.logs)
        assertEquals(SyncState.SYNCED, account.habitDao().getById(habit.id)!!.syncState)
        assertEquals(1, account.habitLogDao().getByHabitIncludingDeleted(habit.id).size)
        assertTrue(local.habitDao().getAll().isEmpty())
    }

    @Test fun failedCopyLeavesTheLocalDatabaseIntact() = runBlocking {
        val habit = localHabit()
        local.habitLogDao().insert(logRow(habit.id, state = SyncState.LOCAL_ONLY))
        account.close() // a gravação na conta falha
        try {
            migrator().migrate(null)
            org.junit.Assert.fail()
        } catch (_: Exception) {
        }
        assertNotNull(local.habitDao().getById(habit.id))
        assertEquals(1, local.habitLogDao().getByHabitIncludingDeleted(habit.id).size)
        account = inMemoryDatabase()
    }

    @Test fun inspectDoesNotTouchAnything() = runBlocking {
        val habit = localHabit()
        migrator().inspect()
        assertNotNull(local.habitDao().getById(habit.id))
        assertTrue(account.habitDao().getAll().isEmpty())
    }

    @Test fun usesTheCachedAccountPlanWhenProvidedByTheDatabase() = runBlocking {
        accountHabit()
        localHabit()
        val provider = AccountPlanLimits(account.syncMetaDao())
        provider.save("PREMIUM", PlanLimits.PREMIUM)
        val offer = LocalDataMigrator(local, account, provider, clock).inspect()!!
        assertFalse(offer.needsChoice)
    }
}
