package app.pequenos.passos.android.reminders

import app.pequenos.passos.android.data.repository.HabitChangeListener
import app.pequenos.passos.android.domain.rules.HabitSchedule
import app.pequenos.passos.android.domain.rules.ReminderPlanner
import app.pequenos.passos.android.DeviceClock
import java.time.Clock
import java.time.Duration
import java.time.LocalDate
import java.util.UUID

/**
 * Mantém um alarme por hábito apontando para o próximo lembrete. O alarme é inexato: o horário é uma
 * aproximação, nunca uma promessa. Cada disparo agenda o seguinte; criar, editar, arquivar, excluir, ligar
 * ou desligar o lembrete, reiniciar o aparelho, mudar hora ou fuso e atualizar o app chamam [refresh]/[refreshAll].
 */
class ReminderScheduler(
    private val habits: ReminderHabits,
    private val alarms: ReminderAlarms,
    private val notifier: ReminderNotifier,
    private val openDetailsAfterAction: suspend () -> Boolean,
    private val clock: Clock = DeviceClock,
) : HabitChangeListener {

    override suspend fun onHabitChanged(id: UUID) = refresh(id)

    /** Reagenda (ou cancela) o lembrete do hábito. Hábito inexistente, arquivado ou sem lembrete: cancela tudo. */
    suspend fun refresh(habitId: UUID) {
        val habit = habits.find(habitId)
        val next = habit?.let { ReminderPlanner.nextTrigger(it, clock.instant().atZone(clock.zone)) }
        if (habit == null || next == null) {
            cancelAll(habitId)
            return
        }
        alarms.scheduleReminder(habitId, next.toInstant(), next.toLocalDate())
    }

    suspend fun refreshAll() {
        habits.all().forEach { refresh(it.id) }
    }

    /**
     * Troca de modo: os lembretes dos hábitos do banco anterior ([previousIds]) deixam de valer e os do banco ativo
     * são agendados. Lembretes são do aparelho: cada banco tem os seus.
     */
    suspend fun reschedule(previousIds: Collection<UUID>) {
        previousIds.forEach { cancelAll(it) }
        refreshAll()
    }

    /** Disparo de um alarme: mostra a notificação (e agenda o próximo lembrete, quando não é adiamento). */
    suspend fun onAlarm(habitId: UUID, date: LocalDate?, snoozed: Boolean) {
        val habit = habits.find(habitId)
        if (habit == null || !ReminderPlanner.isActive(habit)) {
            cancelAll(habitId)
            return
        }
        val day = date ?: LocalDate.now(clock)
        if (HabitSchedule.isScheduled(habit, day)) notifier.show(habit, day, openDetailsAfterAction())
        if (!snoozed) refresh(habitId)
    }

    /** Adiar: sem registro; um único alarme de adiamento por hábito (agendar de novo o substitui). */
    suspend fun snooze(habitId: UUID, date: LocalDate) {
        notifier.cancel(habitId)
        val habit = habits.find(habitId)
        if (habit == null || !ReminderPlanner.isActive(habit)) {
            alarms.cancelSnooze(habitId)
            return
        }
        alarms.scheduleSnooze(habitId, clock.instant().plus(SNOOZE), date)
    }

    private fun cancelAll(habitId: UUID) {
        alarms.cancelReminder(habitId)
        alarms.cancelSnooze(habitId)
        notifier.cancel(habitId)
    }

    companion object {
        /** Duração padrão do adiamento. */
        val SNOOZE: Duration = Duration.ofMinutes(15)
    }
}
