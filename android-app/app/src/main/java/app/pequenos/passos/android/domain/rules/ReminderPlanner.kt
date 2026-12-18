package app.pequenos.passos.android.domain.rules

import app.pequenos.passos.android.domain.model.Habit
import java.time.ZonedDateTime

/** Calcula quando o próximo lembrete de um hábito deve disparar. Sem Android: puro e testável. */
object ReminderPlanner {

    /** Procura no máximo uma semana adiante (qualquer programação semanal repete nesse prazo). */
    private const val SEARCH_DAYS = 8L

    /** Lembrete ativo: hábito não arquivado, com lembrete ligado e horário definido. */
    fun isActive(habit: Habit): Boolean =
        !habit.isArchived && habit.reminderEnabled && habit.reminderTime != null

    /**
     * Próximo horário estritamente depois de [now], no fuso de [now], num dia programado do hábito.
     * Em horário que não existe (início do horário de verão) o relógio avança para o primeiro instante válido;
     * em horário que se repete (fim do horário de verão) vale a primeira ocorrência. `null` se não há lembrete ativo.
     */
    fun nextTrigger(habit: Habit, now: ZonedDateTime): ZonedDateTime? {
        if (!isActive(habit)) return null
        val time = habit.reminderTime ?: return null
        val firstDay = now.toLocalDate()
        for (offset in 0..SEARCH_DAYS) {
            val day = firstDay.plusDays(offset)
            if (!HabitSchedule.isScheduled(habit, day)) continue
            val candidate = day.atTime(time).atZone(now.zone)
            if (candidate.isAfter(now)) return candidate
        }
        return null
    }
}
