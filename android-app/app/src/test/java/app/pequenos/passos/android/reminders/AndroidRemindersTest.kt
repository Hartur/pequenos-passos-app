package app.pequenos.passos.android.reminders

import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.pequenos.passos.android.domain.habit
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AndroidRemindersTest {
    private val context: Application = ApplicationProvider.getApplicationContext()
    private val id = UUID(0, 7)
    private val date = LocalDate.parse("2026-12-16")

    @Test fun reschedulingReplacesTheAlarmAndCancelRemovesIt() {
        val alarms = AndroidReminderAlarms(context)
        val shadow = shadowOf(context.getSystemService(Context.ALARM_SERVICE) as AlarmManager)
        alarms.scheduleReminder(id, Instant.parse("2026-12-16T20:00:00Z"), date)
        alarms.scheduleReminder(id, Instant.parse("2026-12-17T20:00:00Z"), date)
        alarms.scheduleSnooze(id, Instant.parse("2026-12-16T20:15:00Z"), date)
        assertEquals(2, shadow.scheduledAlarms.size)
        assertEquals(Instant.parse("2026-12-17T20:00:00Z").toEpochMilli(), shadow.scheduledAlarms.map { it.triggerAtTime }.max())
        alarms.cancelSnooze(id)
        alarms.cancelReminder(id)
        assertTrue(shadow.scheduledAlarms.isEmpty())
    }

    @Test fun notificationHasThreeActionsAndIsReplacedNotDuplicated() {
        shadowOf(context).grantPermissions("android.permission.POST_NOTIFICATIONS")
        val notifier = AndroidReminderNotifier(context)
        val habit = habit(1)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notifier.show(habit, date, openDetailsOnAction = true)
        notifier.show(habit, date, openDetailsOnAction = false)
        val posted = shadowOf(manager).allNotifications
        assertEquals(1, posted.size)
        val n = posted.single()
        assertEquals(listOf("Cumpri", "Não cumpri", "Adiar"), n.actions.map { it.title.toString() })
        assertNotNull(manager.getNotificationChannel(AndroidReminderNotifier.CHANNEL_ID))
        notifier.cancel(habit.id)
        assertTrue(shadowOf(manager).allNotifications.isEmpty())
    }
}
