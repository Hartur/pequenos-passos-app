package app.pequenos.passos.android.ui

import app.pequenos.passos.android.domain.habit
import app.pequenos.passos.android.domain.model.LogStatus
import app.pequenos.passos.android.ui.habits.HabitLabels
import java.math.BigDecimal
import java.time.DayOfWeek
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class HabitLabelsTest {
    @Test fun `days are summarized like the design`() {
        assertEquals("Todos os dias", HabitLabels.days(habit()))
        assertEquals("Seg a sex", HabitLabels.days(habit(days = DayOfWeek.entries.take(5).toSet())))
        assertEquals(
            "Seg, Qua, Sex",
            HabitLabels.days(habit(days = setOf(DayOfWeek.FRIDAY, DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY))),
        )
    }

    @Test fun `goal uses the brazilian number format and is empty without a goal`() {
        assertEquals("Meta: 10 páginas", HabitLabels.goal(BigDecimal("10.000"), "páginas"))
        assertEquals("Meta: 2,5 horas", HabitLabels.goal(BigDecimal("2.5"), "horas"))
        assertEquals("Meta: 3", HabitLabels.goal(BigDecimal("3"), null))
        assertEquals("", HabitLabels.goal(null, "páginas"))
        assertEquals("1,5 km", HabitLabels.quantity(BigDecimal("1.5"), "km"))
    }

    @Test fun `statuses and dates are neutral and in portuguese`() {
        assertEquals("Não realizado", HabitLabels.status(LogStatus.NOT_DONE))
        assertEquals("Terça-feira, 15/12/2026", HabitLabels.date(LocalDate.parse("2026-12-15")))
    }
}
