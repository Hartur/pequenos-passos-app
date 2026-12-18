package app.pequenos.passos.android.data.sync

import app.pequenos.passos.android.data.db.HabitEntity
import app.pequenos.passos.android.data.db.HabitLogEntity
import app.pequenos.passos.android.data.remote.PushHabit
import app.pequenos.passos.android.data.remote.PushItem
import app.pequenos.passos.android.data.remote.PushLog
import app.pequenos.passos.android.data.remote.RemoteHabit
import app.pequenos.passos.android.data.remote.RemoteLog
import app.pequenos.passos.android.data.remote.SyncContract
import app.pequenos.passos.android.domain.model.HabitFrequency
import app.pequenos.passos.android.domain.model.LogOrigin
import app.pequenos.passos.android.domain.model.LogStatus
import app.pequenos.passos.android.domain.model.SyncState
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

private fun daysOf(column: String): List<Int> = column.split(',').filter { it.isNotBlank() }.map { it.trim().toInt() }

/** Item do envio para a linha local: exclusão pendente vira `DELETE`; `serverVersion` nula = criação. */
internal fun HabitEntity.toPushItem(): PushItem =
    if (deletedAt != null) {
        PushItem(SyncContract.HABIT, SyncContract.DELETE, id.toString(), serverVersion)
    } else {
        PushItem(
            SyncContract.HABIT, SyncContract.UPSERT, id.toString(), serverVersion,
            habit = PushHabit(
                name = name, description = description, category = category, unit = unit, goal = goal,
                frequency = frequency.name, daysOfWeek = daysOf(daysOfWeek), context = context,
                preferredTime = preferredTime?.toString(), startDate = startDate.toString(),
                archivedAt = archivedAt?.toString(),
            ),
        )
    }

/** O `source` local segue como está: o servidor aceita `NOTIFICATION`. */
internal fun HabitLogEntity.toPushItem(): PushItem =
    if (deletedAt != null) {
        PushItem(SyncContract.HABIT_LOG, SyncContract.DELETE, id.toString(), serverVersion)
    } else {
        PushItem(
            SyncContract.HABIT_LOG, SyncContract.UPSERT, id.toString(), serverVersion,
            log = PushLog(
                habitId = habitId.toString(), date = recordDate.toString(), timezone = timezone.id,
                status = status.name, quantity = quantity, durationMinutes = durationMinutes,
                observation = observation, source = origin.name, declaredAt = declaredAt.toString(),
                occurredAt = occurredAt?.toString(),
            ),
        )
    }

/** Cópia do servidor sobre a linha local [existing] (se houver), mantendo os campos de lembrete do aparelho. */
internal fun RemoteHabit.toEntity(existing: HabitEntity?, now: Instant): HabitEntity {
    val days = daysOfWeek.sorted().joinToString(",")
    return HabitEntity(
        id = java.util.UUID.fromString(id),
        name = name, description = description, category = category, unit = unit, goal = goal,
        frequency = HabitFrequency.valueOf(frequency), daysOfWeek = days, context = context,
        preferredTime = preferredTime?.let(LocalTime::parse), startDate = LocalDate.parse(startDate),
        reminderEnabled = existing?.reminderEnabled ?: false,
        reminderTime = existing?.reminderTime,
        archivedAt = archivedAt?.let(Instant::parse),
        createdAt = createdAt?.let(Instant::parse) ?: existing?.createdAt ?: now,
        updatedAt = updatedAt?.let(Instant::parse) ?: now,
        version = (existing?.version ?: 0) + 1,
        serverVersion = version, syncState = SyncState.SYNCED, deletedAt = null,
    )
}

/** O servidor não devolve o fuso do registro: vale o da linha local ou, se nova, [fallbackZone]. */
internal fun RemoteLog.toEntity(existing: HabitLogEntity?, fallbackZone: ZoneId, now: Instant): HabitLogEntity =
    HabitLogEntity(
        id = java.util.UUID.fromString(id), habitId = java.util.UUID.fromString(habitId),
        recordDate = LocalDate.parse(date), timezone = existing?.timezone ?: fallbackZone,
        status = LogStatus.valueOf(status), quantity = quantity, durationMinutes = durationMinutes,
        observation = observation, origin = LogOrigin.valueOf(source),
        declaredAt = Instant.parse(declaredAt), occurredAt = occurredAt?.let(Instant::parse),
        updatedAt = updatedAt?.let(Instant::parse) ?: now,
        version = (existing?.version ?: 0) + 1,
        serverVersion = version, syncState = SyncState.SYNCED, deletedAt = null,
    )
