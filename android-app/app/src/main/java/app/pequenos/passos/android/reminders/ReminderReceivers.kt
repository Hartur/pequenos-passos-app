package app.pequenos.passos.android.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import app.pequenos.passos.android.PequenosPassosApplication
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private fun BroadcastReceiver.runAsync(context: Context, block: suspend (app.pequenos.passos.android.AppContainer) -> Unit) {
    val pending = goAsync()
    val container = (context.applicationContext as PequenosPassosApplication).container
    container.appScope.launch {
        try {
            block(container)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Sem tratamento, a falha derrubaria o aplicativo em segundo plano; abrir o app reagenda os lembretes.
            Log.w("PequenosPassos", "Falha ao tratar lembrete", e)
        } finally {
            pending.finish()
        }
    }
}

/** Disparo dos alarmes e ações da notificação tratadas em segundo plano. Não é exportado. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val habitId = ReminderIntents.habitIdOf(intent) ?: return
        val date = ReminderIntents.dateOf(intent)
        runAsync(context) { container ->
            when (intent.action) {
                ReminderIntents.ACTION_REMIND -> container.reminderScheduler.onAlarm(habitId, date, snoozed = false)
                ReminderIntents.ACTION_SNOOZE_FIRE -> container.reminderScheduler.onAlarm(habitId, date, snoozed = true)
                ReminderIntents.ACTION_SNOOZE -> container.reminderScheduler.snooze(habitId, date ?: LocalDate.now())
                ReminderIntents.ACTION_DONE -> container.quickActionHandler.record(QuickAction.DONE, habitId, date ?: LocalDate.now(), interactive = false)
                ReminderIntents.ACTION_NOT_DONE -> container.quickActionHandler.record(QuickAction.NOT_DONE, habitId, date ?: LocalDate.now(), interactive = false)
            }
        }
    }
}

private val SYSTEM_EVENTS = setOf(
    Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_MY_PACKAGE_REPLACED,
)

/** Reagenda tudo depois de reiniciar, mudar hora ou fuso, ou atualizar o aplicativo (o sistema apaga os alarmes). */
class SystemEventsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Só os eventos do sistema declarados no manifesto; qualquer outra ação é ignorada.
        if (intent.action !in SYSTEM_EVENTS) return
        runAsync(context) { it.reminderScheduler.refreshAll() }
    }
}
