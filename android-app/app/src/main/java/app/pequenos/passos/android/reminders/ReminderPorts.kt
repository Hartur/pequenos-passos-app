package app.pequenos.passos.android.reminders

import app.pequenos.passos.android.domain.model.Habit
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/** Alarmes do sistema (inexatos). Um alarme de lembrete e um de adiamento por hábito. */
interface ReminderAlarms {
    fun scheduleReminder(habitId: UUID, at: Instant, date: LocalDate)
    fun scheduleSnooze(habitId: UUID, at: Instant, date: LocalDate)
    fun cancelReminder(habitId: UUID)
    fun cancelSnooze(habitId: UUID)
}

/** Notificações do lembrete. Há no máximo uma por hábito: mostrar de novo substitui a anterior. */
interface ReminderNotifier {
    /**
     * [openDetailsOnAction] decide como as ações são montadas: com a preferência ligada, "Cumpri" e "Não cumpri"
     * abrem o aplicativo (o Android não deixa um receptor abrir telas); desligada, só salvam em segundo plano.
     */
    fun show(habit: Habit, date: LocalDate, openDetailsOnAction: Boolean)

    /** Troca a notificação por um aviso neutro, sem ações, que abre o registro existente (limite do dia atingido). */
    fun showLimitInfo(habit: Habit, date: LocalDate)

    /** Troca a notificação por um aviso neutro, sem ações, que abre o aplicativo na escolha do hábito do plano gratuito. */
    fun showChoiceRequired(habit: Habit)

    fun cancel(habitId: UUID)
}

/** Leitura dos hábitos para os lembretes (a camada de dados cuida do resto). */
interface ReminderHabits {
    suspend fun find(id: UUID): Habit?
    suspend fun all(): List<Habit>
}
