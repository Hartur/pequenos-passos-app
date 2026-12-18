package app.pequenos.passos.android.domain.rules

import app.pequenos.passos.android.domain.model.Habit
import app.pequenos.passos.android.domain.model.HabitLog
import app.pequenos.passos.android.domain.model.RecordState
import java.time.LocalDate

/** Um hábito programado para o dia em foco, com os registros desse dia (mais antigo primeiro). */
data class TodayItem(val habit: Habit, val logs: List<HabitLog>) {
    val latest: HabitLog? get() = RecordStates.latest(logs)
    val state: RecordState get() = RecordStates.stateOf(latest?.status)
}

object TodayRules {

    fun itemsFor(date: LocalDate, habits: List<Habit>, logs: List<HabitLog>): List<TodayItem> =
        HabitSchedule.dueOn(habits, date).map { habit ->
            TodayItem(
                habit,
                logs.filter { it.habitId == habit.id && it.date == date }
                    .sortedWith(compareBy<HabitLog> { it.declaredAt }.thenBy { it.id }),
            )
        }

    /** Estado de cada dia da semana: os hábitos programados naquele dia, cada um com o registro mais recente. */
    fun weekStates(days: List<LocalDate>, habits: List<Habit>, logs: List<HabitLog>): List<RecordState> =
        days.map { day ->
            RecordStates.dayState(
                itemsFor(day, habits, logs).map { it.state },
            )
        }
}
