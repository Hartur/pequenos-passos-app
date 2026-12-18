package app.pequenos.passos.android.reminders

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.pequenos.passos.android.R
import app.pequenos.passos.android.domain.model.Habit
import java.time.LocalDate
import java.util.UUID

/** Notificação do lembrete. Usa a etiqueta do hábito com id fixo: mostrar de novo substitui a anterior. */
class AndroidReminderNotifier(private val context: Context) : ReminderNotifier {
    private val manager = NotificationManagerCompat.from(context)

    fun ensureChannel() {
        val channel = NotificationChannel(CHANNEL_ID, context.getString(R.string.notification_channel_name), NotificationManager.IMPORTANCE_DEFAULT)
        channel.description = context.getString(R.string.notification_channel_description)
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    /** Sem `setOnlyAlertOnce`: se a notificação do dia anterior ainda estiver aberta, o lembrete novo também avisa. */
    override fun show(habit: Habit, date: LocalDate, openDetailsOnAction: Boolean) {
        ensureChannel()
        val done = if (openDetailsOnAction) activity(ReminderIntents.appAction(context, QuickAction.DONE, habit.id, date))
        else broadcast(ReminderIntents.backgroundAction(context, ReminderIntents.ACTION_DONE, habit.id, date))
        val notDone = if (openDetailsOnAction) activity(ReminderIntents.appAction(context, QuickAction.NOT_DONE, habit.id, date))
        else broadcast(ReminderIntents.backgroundAction(context, ReminderIntents.ACTION_NOT_DONE, habit.id, date))
        val snooze = broadcast(ReminderIntents.backgroundAction(context, ReminderIntents.ACTION_SNOOZE, habit.id, date))
        val notification = base(habit, context.getString(R.string.notification_text), activity(ReminderIntents.open(context, habit.id, date)))
            .addAction(0, context.getString(R.string.notification_action_done), done)
            .addAction(0, context.getString(R.string.notification_action_not_done), notDone)
            .addAction(0, context.getString(R.string.notification_action_snooze), snooze)
            .build()
        notify(habit.id, notification)
    }

    override fun showLimitInfo(habit: Habit, date: LocalDate) {
        ensureChannel()
        val route = app.pequenos.passos.android.ui.today.TodayRoutes.detail(habit.id, date, limitReached = true)
        val notification = base(habit, context.getString(R.string.notification_limit_text), activity(ReminderIntents.open(context, habit.id, date, route)))
            // Resposta ao toque da própria pessoa: sem som nem vibração.
            .setSilent(true)
            .build()
        notify(habit.id, notification)
    }

    override fun showChoiceRequired(habit: Habit) {
        ensureChannel()
        val notification = base(habit, context.getString(R.string.notification_choice_text), activity(ReminderIntents.open(context, habit.id, LocalDate.now())))
            .setSilent(true)
            .build()
        notify(habit.id, notification)
    }

    override fun cancel(habitId: UUID) = manager.cancel(habitId.toString(), NOTIFICATION_ID)

    private fun base(habit: Habit, text: String, content: PendingIntent) =
        NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(habit.name)
            .setContentText(text)
            .setContentIntent(content)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)

    private fun notify(habitId: UUID, notification: android.app.Notification) {
        // Sem a permissão (API 33+) o sistema descartaria a notificação; evitar a chamada também evita uma exceção de segurança.
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        manager.notify(habitId.toString(), NOTIFICATION_ID, notification)
    }

    private fun activity(intent: android.content.Intent) =
        PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun broadcast(intent: android.content.Intent) =
        PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    companion object {
        const val CHANNEL_ID = "habit_reminders"
        private const val NOTIFICATION_ID = 1
    }
}
