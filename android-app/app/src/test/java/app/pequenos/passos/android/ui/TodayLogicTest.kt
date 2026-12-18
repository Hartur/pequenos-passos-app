package app.pequenos.passos.android.ui

import app.pequenos.passos.android.domain.model.LogStatus
import app.pequenos.passos.android.domain.model.RecordState
import app.pequenos.passos.android.ui.today.ResultChoice
import app.pequenos.passos.android.ui.today.TodayLabels
import app.pequenos.passos.android.ui.today.TodayLogic
import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TodayLogicTest {
    private fun d(v: String) = BigDecimal(v)

    @Test fun `week goes from Monday to Sunday`() {
        val week = TodayLogic.weekOf(LocalDate.of(2026, 12, 20))
        assertEquals(LocalDate.of(2026, 12, 14), week.first())
        assertEquals(LocalDate.of(2026, 12, 20), week.last())
        assertEquals(7, week.size)
    }

    @Test fun `shortcuts fill zero half the goal and the goal`() {
        assertEquals(d("0"), TodayLogic.fill(d("10"), ResultChoice.NOT_DONE))
        assertEquals(0, d("5").compareTo(TodayLogic.fill(d("10"), ResultChoice.PARTIAL)))
        assertEquals(0, d("5").compareTo(TodayLogic.fill(d("9"), ResultChoice.PARTIAL)))
        assertEquals(0, d("0.5").compareTo(TodayLogic.fill(d("1"), ResultChoice.PARTIAL)))
        assertEquals(0, d("3").compareTo(TodayLogic.fill(d("5.0"), ResultChoice.PARTIAL)))
        assertEquals(0, d("1.25").compareTo(TodayLogic.fill(d("2.5"), ResultChoice.PARTIAL)))
        assertEquals(d("10"), TodayLogic.fill(d("10"), ResultChoice.DONE))
    }

    @Test fun `quantity parsing accepts comma and dot and rejects the rest`() {
        assertEquals(0, d("10.5").compareTo(TodayLogic.parseQuantity("10,5")))
        assertEquals(0, d("10.5").compareTo(TodayLogic.parseQuantity(" 10.5 ")))
        assertNull(TodayLogic.parseQuantity(""))
        assertNull(TodayLogic.parseQuantity("abc"))
        assertNull(TodayLogic.parseQuantity("-1"))
        assertNull(TodayLogic.parseQuantity("1000000000"))
        assertEquals("10,5", TodayLogic.format(d("10.500")))
        assertEquals("0", TodayLogic.format(d("0")))
        assertEquals("100", TodayLogic.format(d("1E+2")))
    }

    @Test fun `status follows the quantity only when there is a goal and a quantity`() {
        assertEquals(LogStatus.PARTIALLY_DONE, TodayLogic.statusFor(d("10"), d("4"), LogStatus.DONE))
        assertEquals(LogStatus.DONE, TodayLogic.statusFor(null, d("4"), LogStatus.DONE))
        assertEquals(LogStatus.NOT_DONE, TodayLogic.statusFor(d("10"), null, LogStatus.NOT_DONE))
        assertNull(TodayLogic.statusFor(d("10"), null, null))
    }

    @Test fun `percent is capped and zero without a goal`() {
        assertEquals(50, TodayLogic.percent(d("5"), d("10")))
        assertEquals(100, TodayLogic.percent(d("25"), d("10")))
        assertEquals(0, TodayLogic.percent(d("5"), null))
        assertEquals(0, TodayLogic.percent(null, d("10")))
    }

    @Test fun `labels use neutral wording and keep not done apart from no record`() {
        assertEquals("Completo", TodayLabels.state(RecordState.DONE))
        assertEquals("Parcial", TodayLabels.state(RecordState.PARTIAL))
        assertEquals("Não realizado", TodayLabels.state(RecordState.NOT_DONE))
        assertEquals("Sem registro", TodayLabels.state(RecordState.NONE))
        assertEquals("Parcial · 5 de 10 páginas", TodayLabels.progress(RecordState.PARTIAL, d("5"), d("10"), "páginas"))
        assertEquals("Sem registro", TodayLabels.progress(RecordState.NONE, d("0"), d("10"), "páginas"))
        assertEquals("Não realizado · 0 de 10 páginas", TodayLabels.progress(RecordState.NOT_DONE, d("0"), d("10"), "páginas"))
        assertEquals("Completo", TodayLabels.progress(RecordState.DONE, null, null, null))
    }

    @Test fun `dates are written in Portuguese`() {
        val today = LocalDate.of(2026, 12, 16)
        assertEquals("Quarta-feira, 16 de dezembro", TodayLabels.headerDate(today))
        assertEquals("Segunda-feira, 4 de janeiro de 2027", TodayLabels.headerDate(LocalDate.of(2027, 1, 4), today))
        assertEquals("segunda-feira, 14/12", TodayLabels.shortDate(LocalDate.of(2026, 12, 14)))
        assertEquals("Hoje · Meta: 10 páginas", TodayLabels.sheetSubtitle(today, today, "Meta: 10 páginas"))
        assertEquals("Segunda-feira, 14/12", TodayLabels.sheetSubtitle(LocalDate.of(2026, 12, 14), today, ""))
        assertEquals("quinta-feira, 17/12, dia futuro", TodayLabels.dayDescription(LocalDate.of(2026, 12, 17), RecordState.NONE, true))
    }
}
