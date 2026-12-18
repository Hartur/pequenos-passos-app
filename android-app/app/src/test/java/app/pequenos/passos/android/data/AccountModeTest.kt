package app.pequenos.passos.android.data

import app.pequenos.passos.android.data.db.AccountPlanLimits
import app.pequenos.passos.android.data.db.AppDatabase
import app.pequenos.passos.android.data.repository.HabitLogRepository
import app.pequenos.passos.android.data.repository.HabitRepository
import app.pequenos.passos.android.domain.model.HabitDraft
import app.pequenos.passos.android.domain.model.HabitResult
import app.pequenos.passos.android.domain.model.LogDraft
import app.pequenos.passos.android.domain.model.LogResult
import app.pequenos.passos.android.domain.model.LogStatus
import app.pequenos.passos.android.domain.model.PlanLimits
import app.pequenos.passos.android.domain.model.SyncState
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Repositórios no banco da conta: marcação pendente, exclusão como marca e limites vindos do cache do plano. */
@RunWith(RobolectricTestRunner::class)
class AccountModeTest {
    private val clock = MutableClock(Instant.parse("2026-12-16T12:00:00Z"))
    private val today = LocalDate.parse("2026-12-16")
    private lateinit var db: AppDatabase
    private lateinit var planLimits: AccountPlanLimits
    private lateinit var habits: HabitRepository
    private lateinit var logs: HabitLogRepository

    @Before fun setUp() {
        db = inMemoryDatabase()
        planLimits = AccountPlanLimits(db.syncMetaDao())
        habits = HabitRepository(db, planLimits, clock, accountMode = true)
        logs = HabitLogRepository(db, planLimits, clock, accountMode = true)
    }

    @After fun tearDown() = db.close()

    private fun createHabit(): UUID = runBlocking { (habits.create(HabitDraft(name = "Ler")) as HabitResult.Saved).habit.id }

    private fun log(habitId: UUID, id: UUID = UUID.randomUUID()): LogResult =
        runBlocking { logs.upsert(habitId, id, LogDraft(date = today, status = LogStatus.DONE)) }

    /** Simula a confirmação do servidor. */
    private fun accept(habitId: UUID? = null, logId: UUID? = null) = runBlocking {
        habitId?.let { db.habitDao().update(db.habitDao().getById(it)!!.copy(serverVersion = 1, syncState = SyncState.SYNCED)) }
        logId?.let { db.habitLogDao().update(db.habitLogDao().getById(it)!!.copy(serverVersion = 1, syncState = SyncState.SYNCED)) }
    }

    @Test fun `writes in account mode are pending and never accepted by the server`() = runBlocking {
        val habitId = createHabit()
        val created = db.habitDao().getById(habitId)!!
        assertEquals(SyncState.PENDING, created.syncState)
        assertNull(created.serverVersion)
        accept(habitId)
        habits.update(habitId, HabitDraft(name = "Ler mais"))
        val edited = db.habitDao().getById(habitId)!!
        assertEquals(SyncState.PENDING, edited.syncState)
        assertEquals(1L, edited.serverVersion)
        assertEquals(2L, edited.version)
        accept(habitId)
        habits.archive(habitId)
        assertEquals(SyncState.PENDING, db.habitDao().getById(habitId)!!.syncState)
        accept(habitId)
        habits.unarchive(habitId)
        assertEquals(SyncState.PENDING, db.habitDao().getById(habitId)!!.syncState)
    }

    @Test fun `logs are pending on create and on correction`() = runBlocking {
        val habitId = createHabit()
        val logId = UUID.randomUUID()
        log(habitId, logId)
        assertEquals(SyncState.PENDING, db.habitLogDao().getById(logId)!!.syncState)
        accept(logId = logId)
        logs.upsert(habitId, logId, LogDraft(date = today, status = LogStatus.NOT_DONE))
        assertEquals(SyncState.PENDING, db.habitLogDao().getById(logId)!!.syncState)
        assertEquals(1, db.habitLogDao().observePendingCount().first())
    }

    @Test fun `deleting what the server never accepted is physical`() = runBlocking {
        val habitId = createHabit()
        val logId = UUID.randomUUID()
        log(habitId, logId)
        assertTrue(logs.delete(logId))
        assertNull(db.habitLogDao().getByIdIncludingDeleted(logId))
        assertTrue(habits.delete(habitId))
        assertNull(db.habitDao().getById(habitId))
        assertEquals(0, db.habitDao().observePendingCount().first())
    }

    @Test fun `deleting an accepted log leaves a pending tombstone hidden from queries`() = runBlocking {
        val habitId = createHabit()
        val logId = UUID.randomUUID()
        log(habitId, logId)
        accept(logId = logId)
        assertTrue(logs.delete(logId))
        val mark = db.habitLogDao().getByIdIncludingDeleted(logId)!!
        assertNotNull(mark.deletedAt)
        assertEquals(SyncState.PENDING, mark.syncState)
        assertEquals(1L, mark.serverVersion)
        assertNull(db.habitLogDao().getById(logId))
        assertTrue(logs.logsOn(habitId, today).isEmpty())
        assertEquals(false, logs.delete(logId))
    }

    @Test fun `recreating a log with the id of a pending deletion reuses the row`() = runBlocking {
        val habitId = createHabit()
        val logId = UUID.randomUUID()
        log(habitId, logId)
        accept(logId = logId)
        logs.delete(logId)
        val result = logs.upsert(habitId, logId, LogDraft(date = today, status = LogStatus.NOT_DONE)) as LogResult.Saved
        assertTrue(result.created)
        val row = db.habitLogDao().getById(logId)!!
        assertNull(row.deletedAt)
        assertEquals(1L, row.serverVersion)
        assertEquals(SyncState.PENDING, row.syncState)
        assertEquals(LogStatus.NOT_DONE, row.status)
        assertEquals(1, db.habitLogDao().getForDay(habitId, today).size)
    }

    @Test fun `deleting an accepted habit marks it and drops its logs from the device`() = runBlocking {
        val habitId = createHabit()
        val logId = UUID.randomUUID()
        log(habitId, logId)
        accept(habitId, logId)
        assertTrue(habits.delete(habitId))
        assertNull(db.habitDao().getById(habitId))
        assertEquals(0, db.habitDao().countActive())
        assertNull(db.habitLogDao().getByIdIncludingDeleted(logId))
        assertEquals(1, db.habitDao().observePendingCount().first())
        assertTrue(habits.observeHabits().first().isEmpty())
    }

    @Test fun `limits come from the cached plan and default to free`() = runBlocking {
        assertEquals(PlanLimits.FREE, planLimits.current())
        val first = createHabit()
        assertTrue(habits.create(HabitDraft(name = "Outro")) is HabitResult.LimitReached)
        log(first)
        assertTrue(log(first) is LogResult.LimitReached)

        planLimits.save("PREMIUM", PlanLimits.PREMIUM)
        assertEquals(PlanLimits(30, 5), planLimits.current())
        repeat(29) { assertTrue(habits.create(HabitDraft(name = "H$it")) is HabitResult.Saved) }
        assertTrue(habits.create(HabitDraft(name = "H30")) is HabitResult.LimitReached)
        repeat(4) { assertTrue(log(first) is LogResult.Saved) }
        assertTrue(log(first) is LogResult.LimitReached)
    }
}
