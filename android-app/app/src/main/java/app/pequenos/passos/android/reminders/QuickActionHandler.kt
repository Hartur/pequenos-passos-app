package app.pequenos.passos.android.reminders

import app.pequenos.passos.android.data.repository.HabitLogRepository
import app.pequenos.passos.android.domain.model.LogDraft
import app.pequenos.passos.android.domain.model.LogOrigin
import app.pequenos.passos.android.domain.model.LogResult
import app.pequenos.passos.android.domain.model.LogStatus
import app.pequenos.passos.android.ui.today.TodayRoutes
import java.time.LocalDate
import java.util.UUID

/** Ação de registro rápido da notificação. */
enum class QuickAction(val status: LogStatus) { DONE(LogStatus.DONE), NOT_DONE(LogStatus.NOT_DONE) }

/** O que a ação fez e, se houver, a rota do aplicativo a abrir. */
sealed interface QuickActionOutcome {
    val route: String? get() = null

    /** Registro criado. [route] só existe com a preferência de complementação ligada. */
    data class Saved(override val route: String?) : QuickActionOutcome

    /** Limite diário atingido: nada foi criado; [route] abre o registro existente com a explicação (se possível abrir). */
    data class LimitReached(override val route: String?) : QuickActionOutcome

    /** Esta ocorrência já tinha sido registrada (toque repetido): nada mudou. */
    data object AlreadyHandled : QuickActionOutcome

    /** Hábito excluído ou arquivado (notificação antiga): nada foi feito. */
    data object HabitUnavailable : QuickActionOutcome

    data object NotSaved : QuickActionOutcome

    /**
     * A conta precisa escolher o hábito do plano gratuito antes de registrar: nada foi criado. O aplicativo abre na
     * tela de escolha (a porta de entrada cuida disso), por isso não há rota.
     */
    data object ChoiceRequired : QuickActionOutcome
}

/**
 * Registro pela notificação. O registro é salvo primeiro no Room, com um identificador determinístico por
 * hábito e dia do lembrete: toques repetidos e notificações antigas caem no mesmo registro e nunca criam outro.
 */
class QuickActionHandler(
    private val habits: ReminderHabits,
    private val logs: HabitLogRepository,
    private val notifier: ReminderNotifier,
    private val openDetailsAfterAction: suspend () -> Boolean,
    /** A escolha do hábito após o fim do premium está pendente (só no modo conta). */
    private val choicePending: suspend () -> Boolean = { false },
) {
    /**
     * [interactive] é verdadeiro quando o aplicativo está aberto para receber a rota (ação que abre a tela);
     * falso quando roda em segundo plano, onde o Android não permite abrir telas.
     */
    suspend fun record(action: QuickAction, habitId: UUID, date: LocalDate, interactive: Boolean): QuickActionOutcome {
        notifier.cancel(habitId)
        val habit = habits.find(habitId)
        if (habit == null || habit.isArchived) return QuickActionOutcome.HabitUnavailable
        // Nenhum registro até a escolha (a API também recusaria): aviso neutro que abre o aplicativo.
        if (choicePending()) {
            if (!interactive) notifier.showChoiceRequired(habit)
            return QuickActionOutcome.ChoiceRequired
        }

        val id = logId(habitId, date)
        val sameDay = logs.logsOn(habitId, date)
        if (sameDay.any { it.id == id }) return QuickActionOutcome.AlreadyHandled

        return when (val result = logs.upsert(habitId, id, LogDraft(date = date, status = action.status, origin = LogOrigin.NOTIFICATION))) {
            is LogResult.Saved -> QuickActionOutcome.Saved(
                if (interactive && openDetailsAfterAction()) TodayRoutes.detail(habitId, date) else null,
            )
            is LogResult.LimitReached -> {
                if (!interactive) notifier.showLimitInfo(habit, date)
                QuickActionOutcome.LimitReached(if (interactive) TodayRoutes.detail(habitId, date, limitReached = true) else null)
            }
            LogResult.IdInUse -> QuickActionOutcome.AlreadyHandled
            LogResult.HabitNotFound, LogResult.HabitArchived -> QuickActionOutcome.HabitUnavailable
            is LogResult.Invalid -> QuickActionOutcome.NotSaved
        }
    }

    companion object {
        /** Mesma ocorrência (hábito e dia do lembrete), mesmo identificador, em qualquer toque. */
        fun logId(habitId: UUID, date: LocalDate): UUID =
            UUID.nameUUIDFromBytes("notification:$habitId:$date".toByteArray(Charsets.UTF_8))
    }
}
