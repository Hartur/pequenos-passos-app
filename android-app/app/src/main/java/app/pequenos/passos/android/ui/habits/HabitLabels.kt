package app.pequenos.passos.android.ui.habits

import app.pequenos.passos.android.domain.model.Habit
import app.pequenos.passos.android.domain.model.LogStatus
import app.pequenos.passos.android.domain.rules.HabitSchedule
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Textos derivados dos dados, em português do Brasil. Função pura, sem Android, para testar. */
object HabitLabels {
    private val PT_BR = Locale.forLanguageTag("pt-BR")

    val orderedDays: List<DayOfWeek> = DayOfWeek.entries

    fun shortDay(day: DayOfWeek): String = when (day) {
        DayOfWeek.MONDAY -> "Seg"
        DayOfWeek.TUESDAY -> "Ter"
        DayOfWeek.WEDNESDAY -> "Qua"
        DayOfWeek.THURSDAY -> "Qui"
        DayOfWeek.FRIDAY -> "Sex"
        DayOfWeek.SATURDAY -> "Sáb"
        DayOfWeek.SUNDAY -> "Dom"
    }

    fun fullDay(day: DayOfWeek): String = when (day) {
        DayOfWeek.MONDAY -> "Segunda-feira"
        DayOfWeek.TUESDAY -> "Terça-feira"
        DayOfWeek.WEDNESDAY -> "Quarta-feira"
        DayOfWeek.THURSDAY -> "Quinta-feira"
        DayOfWeek.FRIDAY -> "Sexta-feira"
        DayOfWeek.SATURDAY -> "Sábado"
        DayOfWeek.SUNDAY -> "Domingo"
    }

    /** Letra do botão circular dos dias da semana. */
    fun dayLetter(day: DayOfWeek): String = when (day) {
        DayOfWeek.MONDAY -> "S"
        DayOfWeek.TUESDAY -> "T"
        DayOfWeek.WEDNESDAY -> "Q"
        DayOfWeek.THURSDAY -> "Q"
        DayOfWeek.FRIDAY -> "S"
        DayOfWeek.SATURDAY -> "S"
        DayOfWeek.SUNDAY -> "D"
    }

    fun days(habit: Habit): String {
        val days = HabitSchedule.activeDays(habit).sorted()
        return when {
            days.size == 7 -> "Todos os dias"
            days == DayOfWeek.entries.take(5) -> "Seg a sex"
            else -> days.joinToString(", ") { shortDay(it) }
        }
    }

    private fun number(value: BigDecimal): String =
        NumberFormat.getNumberInstance(PT_BR).apply { maximumFractionDigits = 3 }.format(value)

    /** "Meta: 10 páginas"; vazio quando não há meta. */
    fun goal(habit: Habit): String = goal(habit.goal, habit.unit)

    fun goal(goal: BigDecimal?, unit: String?): String =
        if (goal == null) "" else "Meta: ${number(goal)} ${unit.orEmpty()}".trim()

    /** Quantidade de um registro, com a unidade do hábito quando houver. */
    fun quantity(quantity: BigDecimal, unit: String?): String = "${number(quantity)} ${unit.orEmpty()}".trim()

    fun time(time: LocalTime): String = time.format(DateTimeFormatter.ofPattern("HH:mm"))

    /** Sem tom de cobrança: "Não realizado" é um estado como os outros. */
    fun status(status: LogStatus): String = when (status) {
        LogStatus.DONE -> "Realizado"
        LogStatus.PARTIALLY_DONE -> "Parcial"
        LogStatus.NOT_DONE -> "Não realizado"
    }

    /** Ex.: "Terça-feira, 16/12/2026". */
    fun date(date: LocalDate): String =
        date.format(DateTimeFormatter.ofPattern("EEEE, dd/MM/yyyy", PT_BR)).replaceFirstChar { it.uppercase(PT_BR) }
}
