package app.pequenos.passos.android.reminders

import app.pequenos.passos.android.domain.habit
import app.pequenos.passos.android.domain.model.Habit
import app.pequenos.passos.android.domain.rules.ReminderPlanner
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReminderPlannerTest {
    private val utc = ZoneId.of("UTC")

    private fun reminder(time: String, days: Set<DayOfWeek> = emptySet(), enabled: Boolean = true, archived: Boolean = false): Habit =
        habit(days = days, archived = archived).copy(reminderEnabled = enabled, reminderTime = LocalTime.parse(time))

    private fun at(text: String, zone: ZoneId = utc): ZonedDateTime = java.time.LocalDateTime.parse(text).atZone(zone)

    @Test fun laterTodayWhenTheTimeHasNotPassed() {
        val next = ReminderPlanner.nextTrigger(reminder("20:00"), at("2026-12-16T12:00"))
        assertEquals(at("2026-12-16T20:00"), next)
    }

    @Test fun tomorrowWhenTheTimeHasPassedOrIsNow() {
        assertEquals(at("2026-12-17T08:00"), ReminderPlanner.nextTrigger(reminder("08:00"), at("2026-12-16T12:00")))
        assertEquals(at("2026-12-17T12:00"), ReminderPlanner.nextTrigger(reminder("12:00"), at("2026-12-16T12:00")))
    }

    @Test fun skipsDaysThatAreNotScheduled() {
        // 2026-12-16 é quarta-feira; só segunda e sexta: próxima é sexta 18.
        val habit = reminder("09:00", setOf(DayOfWeek.MONDAY, DayOfWeek.FRIDAY))
        assertEquals(at("2026-12-18T09:00"), ReminderPlanner.nextTrigger(habit, at("2026-12-16T12:00")))
        // Depois de sexta, a próxima é segunda 21.
        assertEquals(at("2026-12-21T09:00"), ReminderPlanner.nextTrigger(habit, at("2026-12-18T10:00")))
    }

    @Test fun singleWeekdayWrapsToNextWeek() {
        val habit = reminder("07:00", setOf(DayOfWeek.WEDNESDAY))
        assertEquals(at("2026-12-23T07:00"), ReminderPlanner.nextTrigger(habit, at("2026-12-16T12:00")))
    }

    @Test fun waitsForTheStartDate() {
        val habit = reminder("07:00").copy(startDate = java.time.LocalDate.parse("2026-12-20"))
        assertEquals(at("2026-12-20T07:00"), ReminderPlanner.nextTrigger(habit, at("2026-12-16T12:00")))
    }

    @Test fun nothingWhenDisabledArchivedOrWithoutTime() {
        assertNull(ReminderPlanner.nextTrigger(reminder("08:00", enabled = false), at("2026-12-16T12:00")))
        assertNull(ReminderPlanner.nextTrigger(reminder("08:00", archived = true), at("2026-12-16T12:00")))
        assertNull(ReminderPlanner.nextTrigger(reminder("08:00").copy(reminderTime = null), at("2026-12-16T12:00")))
    }

    @Test fun timezoneDecidesTheInstant() {
        val habit = reminder("08:00")
        val now = at("2026-12-16T12:00", ZoneId.of("America/Sao_Paulo")) // 15:00Z
        val next = ReminderPlanner.nextTrigger(habit, now)!!
        assertEquals(java.time.Instant.parse("2026-12-17T11:00:00Z"), next.toInstant())
        // O mesmo instante visto em Tóquio já passou das 8h do dia 17 local: o próximo é 8h do dia 17 lá.
        val tokyo = ReminderPlanner.nextTrigger(habit, now.toInstant().atZone(ZoneId.of("Asia/Tokyo")))!!
        assertEquals(java.time.Instant.parse("2026-12-16T23:00:00Z"), tokyo.toInstant())
    }

    @Test fun springForwardGapMovesToTheFirstValidInstant() {
        val ny = ZoneId.of("America/New_York")
        // 2027-03-14 02:30 não existe em Nova York (02:00 vira 03:00).
        val next = ReminderPlanner.nextTrigger(reminder("02:30"), at("2027-03-14T00:10", ny))!!
        assertEquals(java.time.LocalTime.of(3, 30), next.toLocalTime())
        assertEquals(java.time.LocalDate.parse("2027-03-14"), next.toLocalDate())
    }

    @Test fun fallBackOverlapUsesTheFirstOccurrence() {
        val ny = ZoneId.of("America/New_York")
        // 2026-11-01 01:30 acontece duas vezes; vale a primeira (ainda no horário de verão, -04:00).
        val next = ReminderPlanner.nextTrigger(reminder("01:30"), at("2026-11-01T00:10", ny))!!
        assertEquals(java.time.Instant.parse("2026-11-01T05:30:00Z"), next.toInstant())
    }
}
