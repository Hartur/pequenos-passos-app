package app.pequenos.passos.android.domain.report

import app.pequenos.passos.android.domain.model.Habit
import app.pequenos.passos.android.domain.model.HabitLog
import app.pequenos.passos.android.domain.model.RecordState
import app.pequenos.passos.android.domain.rules.HabitSchedule
import app.pequenos.passos.android.domain.rules.RecordStates
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import java.util.UUID

enum class Period { WEEK, MONTH, YEAR }

/** Contagem de dias de hábito por estado. */
data class Counts(val done: Int = 0, val partial: Int = 0, val notDone: Int = 0, val none: Int = 0) {
    val total: Int get() = done + partial + notDone + none

    operator fun plus(state: RecordState): Counts = when (state) {
        RecordState.DONE -> copy(done = done + 1)
        RecordState.PARTIAL -> copy(partial = partial + 1)
        RecordState.NOT_DONE -> copy(notDone = notDone + 1)
        RecordState.NONE -> copy(none = none + 1)
    }

    operator fun plus(other: Counts) =
        Counts(done + other.done, partial + other.partial, notDone + other.notDone, none + other.none)
}

/** Um dia (semana e mês) ou um mês (ano) do gráfico. Os textos ficam para a interface. */
data class Bucket(
    val start: LocalDate,
    val endInclusive: LocalDate,
    /** Ainda não chegou: fica em branco no gráfico. */
    val future: Boolean,
    val counts: Counts,
)

/** Um dos últimos dias da lista "Últimos dias". */
data class RecentDay(
    val date: LocalDate,
    /** `null` quando não havia hábito programado nem registro. */
    val state: RecordState?,
    val habitDays: Int,
    val done: Int,
    val partial: Int,
    val logs: Int,
)

data class SimpleReport(
    val period: Period,
    val start: LocalDate,
    val endInclusive: LocalDate,
    val buckets: List<Bucket>,
    val counts: Counts,
    /** Dias de hábito considerados: programados ou com registro. */
    val total: Int,
    /** Percentual inteiro de concluídos; `null` sem dias considerados. */
    val rate: Int?,
    val recent: List<RecentDay>,
)

/** Relatório simples, no mesmo comportamento de `records-data.ts` da web, calculado sobre os dados locais. */
object SimpleReportCalculator {
    const val RECENT_DAYS = 7

    fun periodBounds(period: Period, today: LocalDate): Pair<LocalDate, LocalDate> = when (period) {
        Period.WEEK -> {
            val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            monday to monday.plusDays(6)
        }
        Period.MONTH -> today.withDayOfMonth(1) to today.with(TemporalAdjusters.lastDayOfMonth())
        Period.YEAR -> today.withDayOfYear(1) to today.with(TemporalAdjusters.lastDayOfYear())
    }

    /** Primeiro dia a consultar: o período e, ao menos, os dias de "Últimos dias". */
    fun queryStart(period: Period, today: LocalDate): LocalDate =
        minOf(periodBounds(period, today).first, today.minusDays(RECENT_DAYS - 1L))

    /**
     * Um dia de um hábito entra na conta se estava programado (a partir da data de início, nos dias da semana
     * atuais) ou se tem registro. Com vários registros vale o mais recente. Hábitos arquivados ficam fora;
     * [selected] nulo soma todos os hábitos. Dias futuros não entram.
     */
    fun build(
        habits: List<Habit>,
        logs: List<HabitLog>,
        period: Period,
        today: LocalDate,
        selected: UUID? = null,
    ): SimpleReport {
        val (start, end) = periodBounds(period, today)
        val first = queryStart(period, today)
        val logsByHabitDay = logs.groupBy { it.habitId to it.date }
        val entries: List<Map<LocalDate, Entry>> = habits
            .filter { !it.isArchived && (selected == null || it.id == selected) }
            .map { habit ->
                buildMap {
                    var day = first
                    while (!day.isAfter(today)) {
                        val dayLogs = logsByHabitDay[habit.id to day].orEmpty()
                        if (HabitSchedule.isScheduledIgnoringArchive(habit, day) || dayLogs.isNotEmpty()) {
                            put(day, Entry(RecordStates.stateOf(RecordStates.latest(dayLogs)?.status), dayLogs.size))
                        }
                        day = day.plusDays(1)
                    }
                }
            }

        val buckets = bucketsOf(period, today, entries)
        val counts = buckets.fold(Counts()) { acc, bucket -> acc + bucket.counts }
        return SimpleReport(
            period = period,
            start = start,
            endInclusive = end,
            buckets = buckets,
            counts = counts,
            total = counts.total,
            rate = if (counts.total > 0) Math.round(counts.done * 100.0 / counts.total).toInt() else null,
            recent = (0 until RECENT_DAYS).map { recentDay(today.minusDays(it.toLong()), entries) },
        )
    }

    private data class Entry(val state: RecordState, val logs: Int)

    private fun bucketsOf(period: Period, today: LocalDate, habits: List<Map<LocalDate, Entry>>): List<Bucket> {
        val (start, end) = periodBounds(period, today)
        fun bucket(from: LocalDate, to: LocalDate): Bucket {
            var counts = Counts()
            var day = from
            while (!day.isAfter(to)) {
                for (entries in habits) entries[day]?.let { counts += it.state }
                day = day.plusDays(1)
            }
            return Bucket(from, to, future = from.isAfter(today), counts = counts)
        }
        return if (period == Period.YEAR) {
            (1..12).map { month ->
                val first = LocalDate.of(start.year, month, 1)
                bucket(first, first.with(TemporalAdjusters.lastDayOfMonth()))
            }
        } else {
            generateSequence(start) { it.plusDays(1) }.takeWhile { !it.isAfter(end) }.map { bucket(it, it) }.toList()
        }
    }

    private fun recentDay(date: LocalDate, habits: List<Map<LocalDate, Entry>>): RecentDay {
        val entries = habits.mapNotNull { it[date] }
        if (entries.isEmpty()) return RecentDay(date, null, 0, 0, 0, 0)
        return RecentDay(
            date = date,
            state = RecordStates.dayState(entries.map { it.state }),
            habitDays = entries.size,
            done = entries.count { it.state == RecordState.DONE },
            partial = entries.count { it.state == RecordState.PARTIAL },
            logs = entries.sumOf { it.logs },
        )
    }
}
