package app.pequenos.passos.android.reminders

import app.pequenos.passos.android.data.MutableClock
import app.pequenos.passos.android.data.db.AppDatabase
import app.pequenos.passos.android.data.inMemoryDatabase
import app.pequenos.passos.android.data.repository.HabitRepository
import app.pequenos.passos.android.domain.model.HabitDraft
import app.pequenos.passos.android.domain.model.HabitResult
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ReminderSchedulerTest {
    private val clock = MutableClock(Instant.parse("2026-12-16T12:00:00Z")) // quarta-feira, UTC
    private val alarms = FakeAlarms()
    private val notifier = FakeNotifier()
    private lateinit var db: AppDatabase
    private lateinit var scheduler: ReminderScheduler
    private lateinit var habits: HabitRepository

    @Before fun setUp() {
        db = inMemoryDatabase()
        scheduler = ReminderScheduler(RoomReminderHabits(db.habitDao()), alarms, notifier, { true }, clock)
        habits = HabitRepository(db, clock = clock, changes = scheduler)
    }

    @After fun tearDown() = db.close()

    private fun draft(enabled: Boolean = true, time: String? = "20:00", days: Set<DayOfWeek> = DayOfWeek.entries.toSet()) =
        HabitDraft(name = "Leitura", daysOfWeek = days, reminderEnabled = enabled, reminderTime = time?.let(LocalTime::parse))

    private fun create(d: HabitDraft = draft()): UUID = runBlocking {
        (habits.create(d) as HabitResult.Saved).habit.id
    }

    @Test fun creatingAHabitWithReminderSchedulesTheNextOccurrence() {
        val id = create()
        assertEquals(Instant.parse("2026-12-16T20:00:00Z") to LocalDate.parse("2026-12-16"), alarms.reminders[id])
    }

    @Test fun creatingWithoutReminderSchedulesNothing() {
        val id = create(draft(enabled = false, time = null))
        assertNull(alarms.reminders[id])
    }

    @Test fun editingTheTimeOrDaysReschedulesWithoutDuplicates() {
        val id = create()
        runBlocking { habits.update(id, draft(time = "21:30")) }
        assertEquals(Instant.parse("2026-12-16T21:30:00Z"), alarms.reminders[id]?.first)
        runBlocking { habits.update(id, draft(days = setOf(DayOfWeek.FRIDAY))) }
        assertEquals(Instant.parse("2026-12-18T20:00:00Z"), alarms.reminders[id]?.first)
        assertEquals(1, alarms.reminders.size)
    }

    @Test fun turningTheReminderOffCancelsAlarmsAndNotification() {
        val id = create()
        runBlocking { scheduler.onAlarm(id, LocalDate.parse("2026-12-16"), snoozed = false) }
        runBlocking { scheduler.snooze(id, LocalDate.parse("2026-12-16")) }
        runBlocking { habits.update(id, draft(enabled = false, time = null)) }
        assertTrue(alarms.reminders.isEmpty())
        assertTrue(alarms.snoozes.isEmpty())
        assertFalse(notifier.visible.containsKey(id))
    }

    @Test fun archivingAndDeletingCancelEverything() {
        val archived = create()
        runBlocking { scheduler.onAlarm(archived, LocalDate.parse("2026-12-16"), snoozed = false) }
        runBlocking { habits.archive(archived) }
        assertNull(alarms.reminders[archived])
        assertFalse(notifier.visible.containsKey(archived))

        runBlocking { habits.unarchive(archived) }
        assertTrue(alarms.reminders.containsKey(archived))
        runBlocking { scheduler.onAlarm(archived, LocalDate.parse("2026-12-16"), snoozed = false) }
        runBlocking { habits.delete(archived) }
        assertTrue(alarms.reminders.isEmpty())
        assertTrue(notifier.visible.isEmpty())
    }

    @Test fun firingShowsOneNotificationAndSchedulesTheNextDay() {
        val id = create()
        clock.advanceSeconds(8 * 3600) // 20:00
        runBlocking { scheduler.onAlarm(id, LocalDate.parse("2026-12-16"), snoozed = false) }
        assertEquals("reminder:2026-12-16", notifier.visible[id])
        assertEquals(Instant.parse("2026-12-17T20:00:00Z"), alarms.reminders[id]?.first)
    }

    @Test fun staleAlarmForADeletedOrDisabledHabitDoesNothing() {
        val id = create()
        runBlocking { habits.delete(id) }
        runBlocking { scheduler.onAlarm(id, LocalDate.parse("2026-12-16"), snoozed = false) }
        assertEquals(0, notifier.showCount)
    }

    @Test fun snoozeSchedulesOneAlarmAndNeverDuplicatesTheNotification() {
        val id = create()
        val date = LocalDate.parse("2026-12-16")
        runBlocking { scheduler.onAlarm(id, date, snoozed = false) }
        runBlocking { scheduler.snooze(id, date) }
        assertFalse("some ao adiar", notifier.visible.containsKey(id))
        assertEquals(clock.instant().plus(ReminderScheduler.SNOOZE), alarms.snoozes[id]?.first)
        runBlocking { scheduler.snooze(id, date) } // toque repetido: continua um só
        assertEquals(1, alarms.snoozes.size)
        runBlocking { scheduler.onAlarm(id, date, snoozed = true) }
        runBlocking { scheduler.onAlarm(id, date, snoozed = true) }
        assertEquals(1, notifier.visible.size)
    }

    @Test fun refreshAllRestoresAlarmsAfterBootOrTimeChange() {
        val a = create()
        alarms.reminders.clear()
        runBlocking { scheduler.refreshAll() }
        assertTrue(alarms.reminders.containsKey(a))
    }
}
