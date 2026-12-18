package app.pequenos.passos.android.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/**
 * Alarmes inexatos (`setAndAllowWhileIdle`): não exigem a permissão de alarmes exatos e o sistema pode agrupar
 * ou atrasar o disparo para poupar bateria, inclusive em modo Doze. Não se promete pontualidade.
 */
class AndroidReminderAlarms(private val context: Context) : ReminderAlarms {
    private val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    override fun scheduleReminder(habitId: UUID, at: Instant, date: LocalDate) = schedule(habitId, at, date, snoozed = false)
    override fun scheduleSnooze(habitId: UUID, at: Instant, date: LocalDate) = schedule(habitId, at, date, snoozed = true)
    override fun cancelReminder(habitId: UUID) = cancel(habitId, snoozed = false)
    override fun cancelSnooze(habitId: UUID) = cancel(habitId, snoozed = true)

    private fun schedule(habitId: UUID, at: Instant, date: LocalDate, snoozed: Boolean) {
        // Mesmo PendingIntent (UPDATE_CURRENT) = o alarme anterior é substituído, nunca duplicado.
        manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toEpochMilli(), pending(habitId, date, snoozed, PendingIntent.FLAG_UPDATE_CURRENT)!!)
    }

    private fun cancel(habitId: UUID, snoozed: Boolean) {
        pending(habitId, LocalDate.of(1970, 1, 1), snoozed, PendingIntent.FLAG_NO_CREATE)?.let {
            manager.cancel(it)
            it.cancel()
        }
    }

    private fun pending(habitId: UUID, date: LocalDate, snoozed: Boolean, flag: Int): PendingIntent? =
        PendingIntent.getBroadcast(
            context, 0, ReminderIntents.alarm(context, habitId, date, snoozed), flag or PendingIntent.FLAG_IMMUTABLE,
        )
}
