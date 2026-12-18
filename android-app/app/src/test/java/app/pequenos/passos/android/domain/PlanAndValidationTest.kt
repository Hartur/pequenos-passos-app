package app.pequenos.passos.android.domain

import app.pequenos.passos.android.domain.model.HabitDraft
import app.pequenos.passos.android.domain.model.LogDraft
import app.pequenos.passos.android.domain.model.LogStatus
import app.pequenos.passos.android.domain.model.PlanLimits
import app.pequenos.passos.android.domain.rules.FieldError
import app.pequenos.passos.android.domain.rules.Validation
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanAndValidationTest {
    private val now = Instant.parse("2026-12-16T12:00:00Z")
    private val utc = ZoneId.of("UTC")

    @Test
    fun `free plan without account allows one active habit and one log per day`() {
        val limits = PlanLimits.FREE_NO_ACCOUNT
        assertTrue(limits.allowsNewHabit(activeCount = 0))
        assertFalse(limits.allowsNewHabit(activeCount = 1))
        assertTrue(limits.allowsNewLog(logsOnDay = 0))
        assertFalse(limits.allowsNewLog(logsOnDay = 1))
    }

    @Test
    fun `habit validation follows the API limits`() {
        assertTrue(Validation.habit(HabitDraft(name = "Ler")).isEmpty())
        assertEquals(listOf(FieldError.NAME_BLANK), Validation.habit(HabitDraft(name = "  ")))
        assertTrue(Validation.habit(HabitDraft(name = "a".repeat(80))).isEmpty())
        assertEquals(listOf(FieldError.NAME_TOO_LONG), Validation.habit(HabitDraft(name = "a".repeat(81))))
        assertEquals(
            listOf(FieldError.NO_DAYS_SELECTED),
            Validation.habit(HabitDraft(name = "x", daysOfWeek = emptySet())),
        )
        assertEquals(listOf(FieldError.GOAL_INVALID), Validation.habit(HabitDraft(name = "x", goal = BigDecimal.ZERO)))
        assertEquals(listOf(FieldError.GOAL_INVALID), Validation.habit(HabitDraft(name = "x", goal = BigDecimal("1.0001"))))
        assertTrue(Validation.habit(HabitDraft(name = "x", goal = BigDecimal("0.001"))).isEmpty())
        assertEquals(
            listOf(FieldError.REMINDER_TIME_MISSING),
            Validation.habit(HabitDraft(name = "x", reminderEnabled = true)),
        )
        assertTrue(
            Validation.habit(HabitDraft(name = "x", reminderEnabled = true, reminderTime = LocalTime.of(7, 30))).isEmpty(),
        )
    }

    @Test
    fun `log validation checks quantity, duration, observation and date`() {
        val ok = LogDraft(date = LocalDate.parse("2026-12-16"), status = LogStatus.DONE)
        assertTrue(Validation.log(ok, utc, now).isEmpty())
        assertEquals(
            listOf(FieldError.QUANTITY_INVALID),
            Validation.log(ok.copy(quantity = BigDecimal("-1")), utc, now),
        )
        assertEquals(listOf(FieldError.DURATION_INVALID), Validation.log(ok.copy(durationMinutes = 1441), utc, now))
        assertEquals(
            listOf(FieldError.OBSERVATION_TOO_LONG),
            Validation.log(ok.copy(observation = "a".repeat(1001)), utc, now),
        )
    }

    @Test
    fun `activity date tolerates one day ahead, like the API`() {
        assertTrue(Validation.isAllowedActivityDate(LocalDate.parse("2026-12-17"), now, utc))
        assertFalse(Validation.isAllowedActivityDate(LocalDate.parse("2026-12-18"), now, utc))
        // Em UTC+18 já seria 17/12, mas "hoje" nunca passa do dia em UTC+14.
        val at = Instant.parse("2026-12-16T09:00:00Z")
        assertFalse(Validation.isAllowedActivityDate(LocalDate.parse("2026-12-18"), at, ZoneId.of("+18:00")))
    }
}
