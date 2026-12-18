package app.pequenos.passos.android.data.db

import app.pequenos.passos.android.domain.model.Habit
import app.pequenos.passos.android.domain.model.HabitLog
import java.time.DayOfWeek

internal fun HabitEntity.toDomain() = Habit(
    id = id, name = name, description = description, category = category, unit = unit, goal = goal,
    frequency = frequency,
    daysOfWeek = daysOfWeek.split(',').filter { it.isNotBlank() }.map { DayOfWeek.of(it.trim().toInt()) }.toSet(),
    context = context, preferredTime = preferredTime, startDate = startDate,
    reminderEnabled = reminderEnabled, reminderTime = reminderTime,
    archivedAt = archivedAt, createdAt = createdAt, updatedAt = updatedAt,
)

internal fun Set<DayOfWeek>.toColumn(): String = sorted().joinToString(",") { it.value.toString() }

internal fun HabitLogEntity.toDomain() = HabitLog(
    id = id, habitId = habitId, date = recordDate, timezone = timezone, status = status, quantity = quantity,
    durationMinutes = durationMinutes, observation = observation, origin = origin,
    declaredAt = declaredAt, occurredAt = occurredAt, updatedAt = updatedAt,
)
