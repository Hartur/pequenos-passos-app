package app.pequenos.passos.android.data

import app.pequenos.passos.android.data.db.AccountPlanLimits
import app.pequenos.passos.android.data.db.AppDatabase
import app.pequenos.passos.android.data.db.DataScopeKey
import app.pequenos.passos.android.data.db.ModeHolder
import app.pequenos.passos.android.data.db.ModeScope
import app.pequenos.passos.android.data.repository.HabitLogRepository
import app.pequenos.passos.android.data.repository.HabitRepository
import app.pequenos.passos.android.data.repository.PreferencesRepository
import app.pequenos.passos.android.data.repository.RecordsRepository
import app.pequenos.passos.android.domain.model.HabitDraft
import app.pequenos.passos.android.domain.model.HabitResult
import app.pequenos.passos.android.domain.model.PlanLimits
import app.pequenos.passos.android.domain.model.PlanLimitsProvider
import app.pequenos.passos.android.domain.model.SyncState
import app.pequenos.passos.android.reminders.FakeAlarms
import app.pequenos.passos.android.reminders.FakeNotifier
import app.pequenos.passos.android.reminders.ReminderHabits
import app.pequenos.passos.android.reminders.ReminderScheduler
import java.time.Instant
import java.time.LocalTime
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Um banco por modo: os dados não se misturam e os lembretes seguem o banco ativo. */
@RunWith(RobolectricTestRunner::class)
class ModeHolderTest {
    private val clock = MutableClock(Instant.parse("2026-12-16T12:00:00Z"))
    private val alarms = FakeAlarms()
    private val notifier = FakeNotifier()
    private val databases = mutableMapOf<DataScopeKey, AppDatabase>()
    private val account = DataScopeKey.Account("acc-1")
    private lateinit var holder: ModeHolder
    private lateinit var scheduler: ReminderScheduler
    private var switches = 0

    @Before fun setUp() {
        val active = object : ReminderHabits {
            override suspend fun find(id: UUID) = holder.current.reminderHabits.find(id)
            override suspend fun all() = holder.current.reminderHabits.all()
        }
        scheduler = ReminderScheduler(active, alarms, notifier, { true }, clock)
        holder = ModeHolder(::open, DataScopeKey.NoAccount) { previous ->
            switches++
            scheduler.reschedule(previous)
        }
    }

    @After fun tearDown() = databases.values.forEach { it.close() }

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

    private fun createHabit(name: String, reminder: Boolean = false): UUID = runBlocking {
        val draft = HabitDraft(name = name, reminderEnabled = reminder, reminderTime = if (reminder) LocalTime.of(20, 0) else null)
        (holder.current.habitRepository.create(draft) as HabitResult.Saved).habit.id
    }

    @Test fun `data written in one mode is invisible in the other and comes back`() = runBlocking {
        val local = createHabit("Sem conta")
        holder.switchTo(account)
        assertTrue(holder.current.habitRepository.observeHabits().first().isEmpty())
        val remote = createHabit("Da conta")
        assertEquals(listOf("Da conta"), holder.current.habitRepository.observeHabits().first().map { it.name })
        assertEquals(SyncState.PENDING, holder.current.database.habitDao().getById(remote)!!.syncState)

        holder.switchTo(DataScopeKey.NoAccount)
        assertEquals(listOf("Sem conta"), holder.current.habitRepository.observeHabits().first().map { it.name })
        assertEquals(SyncState.LOCAL_ONLY, holder.current.database.habitDao().getById(local)!!.syncState)
        assertNull(holder.current.database.habitDao().getById(remote))
    }

    @Test fun `switching to the same mode does nothing and reopening reuses the database`() = runBlocking {
        holder.switchTo(DataScopeKey.NoAccount)
        assertEquals(0, switches)
        val first = holder.current
        holder.switchTo(account)
        holder.switchTo(DataScopeKey.NoAccount)
        assertSame(first, holder.current)
        assertEquals(2, switches)
        assertNotNull(holder.scope.value)
    }

    @Test fun `each mode has its own limits`() = runBlocking {
        createHabit("Um")
        holder.switchTo(account)
        holder.current.database.syncMetaDao().let { AccountPlanLimits(it).save("PREMIUM", PlanLimits.PREMIUM) }
        createHabit("A")
        createHabit("B")
        assertEquals(2, holder.current.database.habitDao().countActive())
        holder.switchTo(DataScopeKey.NoAccount)
        val blocked = holder.current.habitRepository.create(HabitDraft(name = "Dois"))
        assertTrue(blocked is HabitResult.LimitReached)
    }

    @Test fun `reminders follow the active database on switch`() = runBlocking {
        val local = createHabit("Sem conta", reminder = true)
        assertNotNull(alarms.reminders[local])

        holder.switchTo(account)
        assertNull("o lembrete do banco anterior é cancelado", alarms.reminders[local])
        val remote = createHabit("Da conta", reminder = true)
        assertNotNull(alarms.reminders[remote])

        holder.switchTo(DataScopeKey.NoAccount)
        assertNull(alarms.reminders[remote])
        assertNotNull("o lembrete do banco ativo volta a ser agendado", alarms.reminders[local])
    }

    @Test fun `closing a database frees it for deletion`() = runBlocking {
        holder.switchTo(account)
        holder.switchTo(DataScopeKey.NoAccount)
        holder.close(account)
        assertTrue(!databases.getValue(account).isOpen)
    }
}
