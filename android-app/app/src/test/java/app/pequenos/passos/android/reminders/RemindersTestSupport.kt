package app.pequenos.passos.android.reminders

import app.pequenos.passos.android.domain.model.Habit
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

class FakeAlarms : ReminderAlarms {
    val reminders = mutableMapOf<UUID, Pair<Instant, LocalDate>>()
    val snoozes = mutableMapOf<UUID, Pair<Instant, LocalDate>>()
    override fun scheduleReminder(habitId: UUID, at: Instant, date: LocalDate) { reminders[habitId] = at to date }
    override fun scheduleSnooze(habitId: UUID, at: Instant, date: LocalDate) { snoozes[habitId] = at to date }
    override fun cancelReminder(habitId: UUID) { reminders.remove(habitId) }
    override fun cancelSnooze(habitId: UUID) { snoozes.remove(habitId) }
}

class FakeNotifier : ReminderNotifier {
    /** Notificação exibida no momento, por hábito (mostrar de novo substitui). */
    val visible = mutableMapOf<UUID, String>()
    var showCount = 0
    val openDetailsFlags = mutableListOf<Boolean>()
    override fun show(habit: Habit, date: LocalDate, openDetailsOnAction: Boolean) {
        showCount++
        openDetailsFlags += openDetailsOnAction
        visible[habit.id] = "reminder:$date"
    }
    override fun showLimitInfo(habit: Habit, date: LocalDate) { visible[habit.id] = "limit:$date" }
    override fun showChoiceRequired(habit: Habit) { visible[habit.id] = "choice" }
    override fun cancel(habitId: UUID) { visible.remove(habitId) }
}
