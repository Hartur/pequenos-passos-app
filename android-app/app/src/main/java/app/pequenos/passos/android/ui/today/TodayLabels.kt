package app.pequenos.passos.android.ui.today

import app.pequenos.passos.android.domain.model.RecordState
import app.pequenos.passos.android.ui.habits.HabitLabels
import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Textos da tela Hoje derivados dos dados. Função pura, sem Android, para testar. */
object TodayLabels {
    private val PT_BR = Locale.forLanguageTag("pt-BR")

    /** "Quarta-feira, 18 de dezembro"; o ano só aparece quando não é o de [today]. */
    fun headerDate(date: LocalDate, today: LocalDate = date): String {
        val pattern = if (date.year == today.year) "EEEE, d 'de' MMMM" else "EEEE, d 'de' MMMM 'de' yyyy"
        return date.format(DateTimeFormatter.ofPattern(pattern, PT_BR)).replaceFirstChar { it.uppercase(PT_BR) }
    }

    /** "terça-feira, 15/12", para a faixa "Registrando ...". */
    fun shortDate(date: LocalDate): String =
        HabitLabels.fullDay(date.dayOfWeek).lowercase(PT_BR) + ", " + date.format(DateTimeFormatter.ofPattern("dd/MM"))

    /** Resultado sem tom de cobrança: "Sem registro" e "Não realizado" são estados distintos e neutros. */
    fun state(state: RecordState): String = when (state) {
        RecordState.DONE -> "Completo"
        RecordState.PARTIAL -> "Parcial"
        RecordState.NOT_DONE -> "Não realizado"
        RecordState.NONE -> "Sem registro"
    }

    /** "Parcial · 5 de 10 páginas". Sem meta, só a quantidade informada, quando houver. */
    fun progress(state: RecordState, amount: BigDecimal?, goal: BigDecimal?, unit: String?): String {
        val label = state(state)
        if (state == RecordState.NONE) return label
        return when {
            goal != null && amount != null ->
                "$label · ${HabitLabels.quantity(amount, null)} de ${HabitLabels.quantity(goal, unit)}"
            amount != null && amount.signum() > 0 -> "$label · ${HabitLabels.quantity(amount, unit)}"
            else -> label
        }
    }

    /** Descrição do dia da semana para leitores de tela. */
    fun dayDescription(date: LocalDate, state: RecordState, future: Boolean): String {
        val base = HabitLabels.fullDay(date.dayOfWeek).lowercase(PT_BR) + ", " + date.format(DateTimeFormatter.ofPattern("d/M"))
        if (future) return "$base, dia futuro"
        return "$base, " + when (state) {
            RecordState.DONE -> "todos completos"
            RecordState.PARTIAL -> "parcial"
            RecordState.NOT_DONE -> "não realizado"
            RecordState.NONE -> "sem registro"
        }
    }

    /** Linha da complementação: "Hoje · Meta: 10 páginas" (ou só a data quando não há meta). */
    fun sheetSubtitle(date: LocalDate, today: LocalDate, goal: String): String {
        val day = if (date == today) "Hoje" else HabitLabels.fullDay(date.dayOfWeek) + ", " + date.format(DateTimeFormatter.ofPattern("dd/MM"))
        return if (goal.isEmpty()) day else "$day · $goal"
    }
}
