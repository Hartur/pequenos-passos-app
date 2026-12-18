package app.pequenos.passos.android.ui.records

import app.pequenos.passos.android.domain.model.RecordState
import app.pequenos.passos.android.domain.report.Bucket
import app.pequenos.passos.android.domain.report.Counts
import app.pequenos.passos.android.domain.report.Period
import app.pequenos.passos.android.domain.report.RecentDay
import app.pequenos.passos.android.domain.report.SimpleReport
import app.pequenos.passos.android.ui.habits.HabitLabels
import app.pequenos.passos.android.ui.today.TodayLabels
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Linha da tabela de dados do gráfico: um dia (ou mês) e a contagem de cada estado. */
data class TableRow(val name: String, val done: Int, val partial: Int, val notDone: Int, val none: Int)

/** Textos de Registros em português do Brasil. Função pura, sem Android, para testar. Sem tom de cobrança. */
object RecordsLabels {
    private val PT_BR = Locale.forLanguageTag("pt-BR")
    private val MONTH_LETTERS = listOf("J", "F", "M", "A", "M", "J", "J", "A", "S", "O", "N", "D")

    fun period(period: Period): String = when (period) {
        Period.WEEK -> "Semana"
        Period.MONTH -> "Mês"
        Period.YEAR -> "Ano"
    }

    /** Mesmos nomes da tela Hoje, com "Completo" para o que foi concluído. */
    fun state(state: RecordState): String = TodayLabels.state(state)

    fun unit(period: Period): String = if (period == Period.YEAR) "mês" else "dia"

    fun chartTitle(habitName: String?, period: Period): String =
        "${habitName ?: "Todos os hábitos"} · por ${unit(period)}"

    /** "7 de dezembro a 13 de dezembro", "Dezembro de 2026" ou "2026". */
    fun range(report: SimpleReport): String = when (report.period) {
        Period.YEAR -> report.start.year.toString()
        Period.MONTH -> capitalize(report.start.format(DateTimeFormatter.ofPattern("MMMM 'de' yyyy", PT_BR)))
        Period.WEEK -> {
            val format = DateTimeFormatter.ofPattern("d 'de' MMMM", PT_BR)
            "${report.start.format(format)} a ${report.endInclusive.format(format)}"
        }
    }

    /** Rótulo curto sob a barra: letra do dia na semana, dia 1 e múltiplos de 5 no mês, letra do mês no ano. */
    fun bucketLabel(period: Period, bucket: Bucket): String = when (period) {
        Period.WEEK -> HabitLabels.dayLetter(bucket.start.dayOfWeek)
        Period.MONTH -> bucket.start.dayOfMonth.let { if (it == 1 || it % 5 == 0) it.toString() else "" }
        Period.YEAR -> MONTH_LETTERS[bucket.start.monthValue - 1]
    }

    fun bucketName(period: Period, bucket: Bucket): String = when (period) {
        Period.YEAR -> capitalize(bucket.start.format(DateTimeFormatter.ofPattern("MMMM", PT_BR)))
        else -> TodayLabels.shortDate(bucket.start)
    }

    /** "3 completos, 1 parcial, 0 não realizados, 2 sem registro". */
    fun counts(counts: Counts): String =
        "${counts.done} ${plural(counts.done, "completo", "completos")}, " +
            "${counts.partial} ${plural(counts.partial, "parcial", "parciais")}, " +
            "${counts.notDone} ${plural(counts.notDone, "não realizado", "não realizados")}, " +
            "${counts.none} sem registro"

    /** Descrição do gráfico inteiro para leitores de tela. */
    fun chartSummary(title: String, report: SimpleReport): String =
        "Gráfico de barras, $title, ${range(report)}: ${counts(report.counts)}."

    fun bucketDescription(period: Period, bucket: Bucket): String =
        if (bucket.future) "${bucketName(period, bucket)}: ainda não chegou"
        else if (bucket.counts.total == 0) "${bucketName(period, bucket)}: nenhum hábito programado"
        else "${bucketName(period, bucket)}: ${counts(bucket.counts)}"

    /** Linhas da tabela alternativa ao gráfico (como "Ver os dados em tabela" da web); períodos futuros ficam de fora. */
    fun tableRows(report: SimpleReport): List<TableRow> = report.buckets.filterNot { it.future }.map { bucket ->
        TableRow(
            name = bucketName(report.period, bucket),
            done = bucket.counts.done, partial = bucket.counts.partial,
            notDone = bucket.counts.notDone, none = bucket.counts.none,
        )
    }

    /** Uma linha lida como um item só: "Seg 14/12: 1 completos, 0 parciais, ...". */
    fun tableRowDescription(row: TableRow): String = "${row.name}: ${counts(Counts(row.done, row.partial, row.notDone, row.none))}"

    fun rate(rate: Int?): String = if (rate == null) "—" else "$rate%"

    /** "Hoje", "Ontem" ou "Segunda-feira, 14/12". */
    fun recentDate(date: LocalDate, today: LocalDate): String = when (date) {
        today -> "Hoje"
        today.minusDays(1) -> "Ontem"
        else -> HabitLabels.fullDay(date.dayOfWeek) + ", " + date.format(DateTimeFormatter.ofPattern("d/M"))
    }

    /** Etiqueta do dia; `null` quando não havia hábito programado nem registro. */
    fun recentState(day: RecentDay): String? = day.state?.let(::state)

    /** Com um só hábito, a quantidade de registros; com todos, quantos foram completos e parciais. */
    fun recentDetail(day: RecentDay, single: Boolean): String = when {
        day.state == null -> "Nenhum hábito programado"
        single -> if (day.logs > 0) "${day.logs} ${plural(day.logs, "registro", "registros")} no dia" else "Nenhum registro no dia"
        else -> listOfNotNull(
            "${day.done} de ${day.habitDays} ${plural(day.habitDays, "completo", "completos")}",
            day.partial.takeIf { it > 0 }?.let { "$it ${plural(it, "parcial", "parciais")}" },
        ).joinToString(" · ")
    }

    private fun plural(count: Int, one: String, many: String) = if (count == 1) one else many

    private fun capitalize(text: String) = text.replaceFirstChar { it.uppercase(PT_BR) }
}
