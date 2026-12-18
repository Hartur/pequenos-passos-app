package app.pequenos.passos.android.domain.rules

import app.pequenos.passos.android.domain.model.CategoryKind
import app.pequenos.passos.android.domain.model.Habit
import app.pequenos.passos.android.domain.model.HabitFrequency
import java.text.Normalizer
import java.time.DayOfWeek
import java.time.LocalDate

/** Programação por dia da semana (1 = segunda ... 7 = domingo, como na API). */
object HabitSchedule {

    data class Schedule(val frequency: HabitFrequency, val daysOfWeek: Set<DayOfWeek>)

    /** Os sete dias equivalem a "todos os dias"; vazio não é uma programação válida (ver validação). */
    fun of(days: Set<DayOfWeek>): Schedule =
        if (days.size == DayOfWeek.entries.size) Schedule(HabitFrequency.DAILY, emptySet())
        else Schedule(HabitFrequency.SELECTED_DAYS, days)

    /** Dias em que o hábito acontece. */
    fun activeDays(habit: Habit): Set<DayOfWeek> =
        if (habit.frequency == HabitFrequency.DAILY) DayOfWeek.entries.toSet() else habit.daysOfWeek

    /** Programado: não arquivado, já iniciado e no dia da semana certo. */
    fun isScheduled(habit: Habit, date: LocalDate): Boolean =
        !habit.isArchived && isScheduledIgnoringArchive(habit, date)

    /** Como [isScheduled], sem olhar o arquivamento (usado pelo relatório, que já exclui arquivados). */
    fun isScheduledIgnoringArchive(habit: Habit, date: LocalDate): Boolean =
        date >= habit.startDate &&
            (habit.frequency == HabitFrequency.DAILY || date.dayOfWeek in habit.daysOfWeek)

    fun dueOn(habits: List<Habit>, date: LocalDate): List<Habit> = habits.filter { isScheduled(it, date) }

    /** A categoria é texto livre; só leitura, exercício e estudo (sem acento ou caixa) têm ícone próprio. */
    fun categoryKind(category: String?): CategoryKind {
        val name = Normalizer.normalize(category.orEmpty(), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "").trim().lowercase()
        return when (name) {
            "leitura" -> CategoryKind.READING
            "exercicio" -> CategoryKind.EXERCISE
            "estudo" -> CategoryKind.STUDY
            else -> CategoryKind.OTHER
        }
    }
}
