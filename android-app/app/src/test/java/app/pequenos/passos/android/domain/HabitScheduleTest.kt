package app.pequenos.passos.android.domain

import app.pequenos.passos.android.domain.model.CategoryKind
import app.pequenos.passos.android.domain.model.HabitFrequency
import app.pequenos.passos.android.domain.rules.HabitSchedule
import java.time.DayOfWeek
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.WEDNESDAY
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HabitScheduleTest {
    private fun d(s: String) = LocalDate.parse(s)

    @Test
    fun `daily habits are due from the start date on`() {
        val h = habit(startDate = "2026-12-10")
        assertFalse(HabitSchedule.isScheduled(h, d("2026-12-09")))
        assertTrue(HabitSchedule.isScheduled(h, d("2026-12-10")))
        assertTrue(HabitSchedule.isScheduled(h, d("2026-12-20")))
    }

    @Test
    fun `selected days follow the weekday and archived habits are never due`() {
        val h = habit(days = setOf(MONDAY, WEDNESDAY))
        assertTrue(HabitSchedule.isScheduled(h, d("2026-12-14"))) // segunda
        assertFalse(HabitSchedule.isScheduled(h, d("2026-12-15"))) // terça
        assertTrue(HabitSchedule.isScheduled(h, d("2026-12-16"))) // quarta
        assertFalse(HabitSchedule.isScheduled(habit(archived = true), d("2026-12-16")))
    }

    @Test
    fun `seven days collapse to daily and fewer stay as selected days`() {
        assertEquals(
            HabitSchedule.Schedule(HabitFrequency.DAILY, emptySet()),
            HabitSchedule.of(DayOfWeek.entries.toSet()),
        )
        assertEquals(
            HabitSchedule.Schedule(HabitFrequency.SELECTED_DAYS, setOf(MONDAY, FRIDAY)),
            HabitSchedule.of(setOf(MONDAY, FRIDAY)),
        )
        assertEquals(DayOfWeek.entries.toSet(), HabitSchedule.activeDays(habit()))
    }

    @Test
    fun `category kind ignores case and accents`() {
        assertEquals(CategoryKind.READING, HabitSchedule.categoryKind(" Leitura "))
        assertEquals(CategoryKind.EXERCISE, HabitSchedule.categoryKind("exercício"))
        assertEquals(CategoryKind.EXERCISE, HabitSchedule.categoryKind("EXERCICIO"))
        assertEquals(CategoryKind.STUDY, HabitSchedule.categoryKind("Estudo"))
        assertEquals(CategoryKind.OTHER, HabitSchedule.categoryKind("Meditação"))
        assertEquals(CategoryKind.OTHER, HabitSchedule.categoryKind(null))
    }
}
