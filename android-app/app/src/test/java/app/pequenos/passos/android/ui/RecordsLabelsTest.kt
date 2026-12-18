package app.pequenos.passos.android.ui

import app.pequenos.passos.android.domain.model.RecordState
import app.pequenos.passos.android.domain.report.Bucket
import app.pequenos.passos.android.domain.report.Counts
import app.pequenos.passos.android.domain.report.Period
import app.pequenos.passos.android.domain.report.RecentDay
import app.pequenos.passos.android.domain.report.SimpleReport
import app.pequenos.passos.android.ui.records.RecordsLabels
import app.pequenos.passos.android.ui.records.TableRow
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecordsLabelsTest {
    private val today = LocalDate.of(2026, 12, 16)

    private fun bucket(date: LocalDate, counts: Counts = Counts(), future: Boolean = false) = Bucket(date, date, future, counts)

    @Test fun `period names`() {
        assertEquals(listOf("Semana", "Mês", "Ano"), Period.entries.map(RecordsLabels::period))
    }

    @Test fun `bucket labels per period`() {
        assertEquals("Q", RecordsLabels.bucketLabel(Period.WEEK, bucket(today)))
        assertEquals("", RecordsLabels.bucketLabel(Period.MONTH, bucket(LocalDate.of(2026, 12, 16))))
        assertEquals("15", RecordsLabels.bucketLabel(Period.MONTH, bucket(LocalDate.of(2026, 12, 15))))
        assertEquals("1", RecordsLabels.bucketLabel(Period.MONTH, bucket(LocalDate.of(2026, 12, 1))))
        assertEquals("D", RecordsLabels.bucketLabel(Period.YEAR, bucket(LocalDate.of(2026, 12, 1))))
    }

    @Test fun `counts use neutral wording for days without a log`() {
        assertEquals("1 completo, 2 parciais, 0 não realizados, 3 sem registro", RecordsLabels.counts(Counts(1, 2, 0, 3)))
        assertEquals(
            "quarta-feira, 16/12: ainda não chegou",
            RecordsLabels.bucketDescription(Period.WEEK, bucket(today, future = true)),
        )
    }

    @Test fun `recent days have a state label and a detail`() {
        val all = RecentDay(today, RecordState.PARTIAL, habitDays = 3, done = 1, partial = 1, logs = 2)
        assertEquals("Parcial", RecordsLabels.recentState(all))
        assertEquals("1 de 3 completos · 1 parcial", RecordsLabels.recentDetail(all, single = false))
        assertEquals("2 registros no dia", RecordsLabels.recentDetail(all, single = true))
        val empty = RecentDay(today, null, 0, 0, 0, 0)
        assertNull(RecordsLabels.recentState(empty))
        assertEquals("Nenhum hábito programado", RecordsLabels.recentDetail(empty, single = false))
        assertEquals("Hoje", RecordsLabels.recentDate(today, today))
        assertEquals("Ontem", RecordsLabels.recentDate(today.minusDays(1), today))
        assertEquals("Segunda-feira, 14/12", RecordsLabels.recentDate(today.minusDays(2), today))
    }

    @Test fun `rate shows a dash when there is none`() {
        assertEquals("—", RecordsLabels.rate(null))
        assertEquals("50%", RecordsLabels.rate(50))
    }

    @Test fun `table rows list each bucket with its counts and skip the future`() {
        val report = SimpleReport(
            period = Period.WEEK, start = today, endInclusive = today.plusDays(1),
            buckets = listOf(
                bucket(today, Counts(1, 2, 0, 3)),
                bucket(today.plusDays(1), future = true),
            ),
            counts = Counts(1, 2, 0, 3), total = 6, rate = 17, recent = emptyList(),
        )
        val rows = RecordsLabels.tableRows(report)
        assertEquals(1, rows.size)
        assertEquals(TableRow("quarta-feira, 16/12", 1, 2, 0, 3), rows.single())
        assertEquals(
            "quarta-feira, 16/12: 1 completo, 2 parciais, 0 não realizados, 3 sem registro",
            RecordsLabels.tableRowDescription(rows.single()),
        )
    }
}
