package app.pequenos.passos.android.domain.model

import java.math.BigDecimal
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

/** Hábito. Campos de texto e limites seguem a API (`HabitRequest`). */
data class Habit(
    val id: UUID,
    val name: String,
    val description: String?,
    val category: String?,
    val unit: String?,
    val goal: BigDecimal?,
    val frequency: HabitFrequency,
    /** Vazio quando `frequency` é `DAILY`. */
    val daysOfWeek: Set<DayOfWeek>,
    val context: String?,
    val preferredTime: LocalTime?,
    val startDate: LocalDate,
    val reminderEnabled: Boolean,
    val reminderTime: LocalTime?,
    val archivedAt: Instant?,
    val createdAt: Instant,
    val updatedAt: Instant,
) {
    val isArchived: Boolean get() = archivedAt != null
}

/** Campos editáveis de um hábito (criação e edição). */
data class HabitDraft(
    val name: String,
    val description: String? = null,
    val category: String? = null,
    val unit: String? = null,
    val goal: BigDecimal? = null,
    /** Os sete dias equivalem a `DAILY`; ver [HabitSchedule.of]. */
    val daysOfWeek: Set<DayOfWeek> = DayOfWeek.entries.toSet(),
    val context: String? = null,
    val preferredTime: LocalTime? = null,
    val startDate: LocalDate? = null,
    val reminderEnabled: Boolean = false,
    val reminderTime: LocalTime? = null,
)
