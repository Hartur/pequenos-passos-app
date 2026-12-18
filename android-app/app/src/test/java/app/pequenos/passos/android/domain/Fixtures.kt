package app.pequenos.passos.android.domain

import app.pequenos.passos.android.domain.model.Habit
import app.pequenos.passos.android.domain.model.HabitFrequency
import app.pequenos.passos.android.domain.model.HabitLog
import app.pequenos.passos.android.domain.model.LogOrigin
import app.pequenos.passos.android.domain.model.LogStatus
import java.math.BigDecimal
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

val EPOCH: Instant = Instant.parse("2026-12-01T12:00:00Z")

fun habitId(n: Int): UUID = UUID(0, n.toLong())

fun habit(
    n: Int = 1,
    startDate: String = "2026-01-01",
    days: Set<DayOfWeek> = emptySet(),
    archived: Boolean = false,
    goal: String? = null,
): Habit = Habit(
    id = habitId(n), name = "h$n", description = null, category = null, unit = null,
    goal = goal?.let(::BigDecimal),
    frequency = if (days.isEmpty()) HabitFrequency.DAILY else HabitFrequency.SELECTED_DAYS,
    daysOfWeek = days, context = null, preferredTime = null, startDate = LocalDate.parse(startDate),
    reminderEnabled = false, reminderTime = null, archivedAt = if (archived) EPOCH else null,
    createdAt = EPOCH, updatedAt = EPOCH,
)

private var logCounter = 0L

/** [order] define o `declaredAt`: maior é mais recente. */
fun log(habit: Int, date: String, status: LogStatus, order: Long = ++logCounter): HabitLog = HabitLog(
    id = UUID(1, order), habitId = habitId(habit), date = LocalDate.parse(date), timezone = ZoneId.of("UTC"),
    status = status, quantity = null, durationMinutes = null, observation = null, origin = LogOrigin.ANDROID,
    declaredAt = EPOCH.plusSeconds(order), occurredAt = null, updatedAt = EPOCH.plusSeconds(order),
)
