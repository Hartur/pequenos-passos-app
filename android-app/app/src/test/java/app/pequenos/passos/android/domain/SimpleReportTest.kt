package app.pequenos.passos.android.domain

import app.pequenos.passos.android.domain.model.LogStatus
import app.pequenos.passos.android.domain.model.RecordState
import app.pequenos.passos.android.domain.report.Counts
import app.pequenos.passos.android.domain.report.Period
import app.pequenos.passos.android.domain.report.SimpleReportCalculator
import java.time.DayOfWeek
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Casos de `records-data.spec.ts` da web. Quinta-feira; a semana vai de 7 a 13 de dezembro. */
class SimpleReportTest {
    private val today = LocalDate.parse("2026-12-10")

    @Test
    fun `counts the week up to today and leaves future days blank`() {
        val report = SimpleReportCalculator.build(
            listOf(habit(1)),
            listOf(
                log(1, "2026-12-07", LogStatus.DONE),
                log(1, "2026-12-08", LogStatus.PARTIALLY_DONE),
                log(1, "2026-12-09", LogStatus.NOT_DONE),
            ),
            Period.WEEK, today,
        )
        assertEquals(Counts(done = 1, partial = 1, notDone = 1, none = 1), report.counts)
        assertEquals(25, report.rate)
        assertEquals(7, report.buckets.size)
        assertEquals(listOf(0, 0, 0), report.buckets.filter { it.future }.map { it.counts.total })
        assertEquals(LocalDate.parse("2026-12-07"), report.start)
        assertEquals(LocalDate.parse("2026-12-13"), report.endInclusive)
    }

    @Test
    fun `uses the latest log of a day with several logs`() {
        val report = SimpleReportCalculator.build(
            listOf(habit(1)),
            listOf(log(1, "2026-12-10", LogStatus.DONE, order = 1), log(1, "2026-12-10", LogStatus.PARTIALLY_DONE, order = 2)),
            Period.WEEK, today, selected = habitId(1),
        )
        assertEquals(0, report.counts.done)
        assertEquals(1, report.counts.partial)
        val first = report.recent[0]
        assertEquals(today, first.date)
        assertEquals(RecordState.PARTIAL, first.state)
        assertEquals(2, first.logs)
    }

    @Test
    fun `counts only scheduled days from the start date, plus days with a log`() {
        // Segundas e quartas, a partir de terça: a semana tem só a quarta, mais o registro de quinta.
        val report = SimpleReportCalculator.build(
            listOf(habit(1, startDate = "2026-12-08", days = setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY))),
            listOf(log(1, "2026-12-10", LogStatus.DONE)),
            Period.WEEK, today,
        )
        assertEquals(2, report.total)
        assertEquals(50, report.rate)
        val tuesday = report.recent[2]
        assertEquals(LocalDate.parse("2026-12-08"), tuesday.date)
        assertNull(tuesday.state)
        assertEquals(0, tuesday.habitDays)
    }

    @Test
    fun `has no rate without any day to consider`() {
        val report = SimpleReportCalculator.build(listOf(habit(1, startDate = "2026-12-11")), emptyList(), Period.WEEK, today)
        assertEquals(0, report.total)
        assertNull(report.rate)
    }

    @Test
    fun `groups a month by day and a year by month`() {
        val logs = listOf(log(1, "2026-03-02", LogStatus.DONE), log(1, "2026-12-01", LogStatus.DONE))
        val month = SimpleReportCalculator.build(listOf(habit(1)), logs, Period.MONTH, today)
        val year = SimpleReportCalculator.build(listOf(habit(1)), logs, Period.YEAR, today)
        assertEquals(31, month.buckets.size)
        assertEquals(10, month.total)
        assertEquals(12, year.buckets.size)
        assertEquals(31, year.buckets[2].counts.total)
        assertEquals(1, year.buckets[2].counts.done)
        assertEquals(344, year.total)
        assertEquals(2, year.counts.done)
    }

    @Test
    fun `sums the habits, filters one and ignores archived ones`() {
        val habits = listOf(habit(1), habit(2), habit(3, archived = true))
        val logs = listOf(log(1, "2026-12-10", LogStatus.DONE), log(3, "2026-12-10", LogStatus.DONE))
        val all = SimpleReportCalculator.build(habits, logs, Period.WEEK, today)
        assertEquals(8, all.total)
        assertEquals(1, all.counts.done)
        assertEquals(RecordState.PARTIAL, all.recent[0].state)
        assertEquals(2, all.recent[0].habitDays)
        assertEquals(1, all.recent[0].done)
        assertEquals(0, SimpleReportCalculator.build(habits, logs, Period.WEEK, today, habitId(2)).counts.done)
    }

    @Test
    fun `asks for the period and at least the last seven days`() {
        fun start(period: Period, day: String) = SimpleReportCalculator.queryStart(period, LocalDate.parse(day)).toString()
        assertEquals("2026-12-04", start(Period.WEEK, "2026-12-10"))
        assertEquals("2026-12-01", start(Period.MONTH, "2026-12-10"))
        assertEquals("2026-01-01", start(Period.YEAR, "2026-12-10"))
        assertEquals("2025-12-27", start(Period.YEAR, "2026-01-02"))
    }
}
