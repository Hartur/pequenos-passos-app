package app.pequenos.passos.android.reminders

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri
import app.pequenos.passos.android.MainActivity
import java.time.LocalDate
import java.util.UUID

/**
 * Intents dos lembretes. Cada PendingIntent se distingue por ação e `data` (o Android ignora extras ao compará-los),
 * então hábitos, dias e tipos diferentes nunca se sobrescrevem.
 */
object ReminderIntents {
    const val ACTION_REMIND = "app.pequenos.passos.android.action.REMIND"
    const val ACTION_SNOOZE_FIRE = "app.pequenos.passos.android.action.SNOOZE_FIRE"
    const val ACTION_DONE = "app.pequenos.passos.android.action.DONE"
    const val ACTION_NOT_DONE = "app.pequenos.passos.android.action.NOT_DONE"
    const val ACTION_SNOOZE = "app.pequenos.passos.android.action.SNOOZE"

    const val EXTRA_HABIT_ID = "habit_id"
    const val EXTRA_DATE = "date"
    /** Rota a abrir no aplicativo (já resolvida). */
    const val EXTRA_ROUTE = "route"
    /** Ação de registro rápido a executar dentro do aplicativo (nome de [QuickAction]). */
    const val EXTRA_QUICK_ACTION = "quick_action"

    private fun uri(kind: String, habitId: UUID, date: LocalDate? = null): Uri =
        ("pequenos-passos://$kind/$habitId" + (date?.let { "/$it" } ?: "")).toUri()

    fun alarm(context: Context, habitId: UUID, date: LocalDate, snoozed: Boolean): Intent =
        Intent(context, ReminderReceiver::class.java)
            .setAction(if (snoozed) ACTION_SNOOZE_FIRE else ACTION_REMIND)
            .setData(uri(if (snoozed) "snooze-alarm" else "alarm", habitId))
            .putExtra(EXTRA_HABIT_ID, habitId.toString())
            .putExtra(EXTRA_DATE, date.toString())

    /** Ação do botão tratada em segundo plano (preferência de complementação desligada, ou Adiar). */
    fun backgroundAction(context: Context, action: String, habitId: UUID, date: LocalDate): Intent =
        Intent(context, ReminderReceiver::class.java)
            .setAction(action)
            .setData(uri(action.substringAfterLast('.').lowercase(), habitId, date))
            .putExtra(EXTRA_HABIT_ID, habitId.toString())
            .putExtra(EXTRA_DATE, date.toString())

    /** Ação do botão que abre o aplicativo: ele salva e depois mostra a complementação. */
    fun appAction(context: Context, quickAction: QuickAction, habitId: UUID, date: LocalDate): Intent =
        Intent(context, MainActivity::class.java)
            .setData(uri("app-" + quickAction.name.lowercase(), habitId, date))
            .putExtra(EXTRA_QUICK_ACTION, quickAction.name)
            .putExtra(EXTRA_HABIT_ID, habitId.toString())
            .putExtra(EXTRA_DATE, date.toString())

    /** Toque no corpo: abre Hoje; com [route] abre aquela rota (aviso de limite). */
    fun open(context: Context, habitId: UUID, date: LocalDate, route: String? = null): Intent =
        Intent(context, MainActivity::class.java)
            .setData(uri(if (route == null) "open" else "open-detail", habitId, date))
            .apply { if (route != null) putExtra(EXTRA_ROUTE, route) }

    fun habitIdOf(intent: Intent): UUID? =
        intent.getStringExtra(EXTRA_HABIT_ID)?.let { runCatching { UUID.fromString(it) }.getOrNull() }

    fun dateOf(intent: Intent): LocalDate? =
        intent.getStringExtra(EXTRA_DATE)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
}
