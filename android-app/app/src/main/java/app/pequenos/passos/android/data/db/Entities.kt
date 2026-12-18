package app.pequenos.passos.android.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import app.pequenos.passos.android.domain.model.HabitFrequency
import app.pequenos.passos.android.domain.model.LogOrigin
import app.pequenos.passos.android.domain.model.LogStatus
import app.pequenos.passos.android.domain.model.SyncState
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID

/**
 * Colunas reservadas para o modo com conta: [version] (alterações concorrentes), [syncState] e [deletedAt]
 * (marca de remoção). Sem conta, `syncState` fica em `LOCAL_ONLY` e exclusões são físicas.
 */
@Entity(tableName = "habit")
data class HabitEntity(
    @PrimaryKey val id: UUID,
    val name: String,
    val description: String?,
    val category: String?,
    val unit: String?,
    val goal: BigDecimal?,
    val frequency: HabitFrequency,
    /** Números de 1 (segunda) a 7 (domingo) separados por vírgula; vazio quando diário. */
    val daysOfWeek: String,
    val context: String?,
    val preferredTime: LocalTime?,
    val startDate: LocalDate,
    val reminderEnabled: Boolean,
    val reminderTime: LocalTime?,
    val archivedAt: Instant?,
    val createdAt: Instant,
    val updatedAt: Instant,
    val version: Long,
    val syncState: SyncState,
    val deletedAt: Instant?,
)

/**
 * Não há índice único em (habit, dia): o limite diário depende do plano (1 sem conta, até 5 no premium)
 * e é aplicado pelo repositório dentro de uma transação.
 */
@Entity(
    tableName = "habit_log",
    foreignKeys = [
        ForeignKey(
            entity = HabitEntity::class,
            parentColumns = ["id"],
            childColumns = ["habitId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["habitId", "recordDate"]), Index(value = ["recordDate"])],
)
data class HabitLogEntity(
    @PrimaryKey val id: UUID,
    val habitId: UUID,
    /** Dia local em que a atividade ocorreu, no fuso [timezone]. */
    val recordDate: LocalDate,
    val timezone: ZoneId,
    val status: LogStatus,
    val quantity: BigDecimal?,
    val durationMinutes: Int?,
    val observation: String?,
    val origin: LogOrigin,
    /** Quando o resultado foi declarado; nunca muda numa correção. */
    val declaredAt: Instant,
    /** Quando a atividade ocorreu, se informado. */
    val occurredAt: Instant?,
    val updatedAt: Instant,
    val version: Long,
    val syncState: SyncState,
    val deletedAt: Instant?,
)

/** Preferências simples (chave e valor em texto). */
@Entity(tableName = "app_preference")
data class PreferenceEntity(
    @PrimaryKey val key: String,
    val value: String,
)
