package app.pequenos.passos.android.domain.model

import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/**
 * Registro de um hábito em um dia.
 *
 * - [date] é o dia local em que a atividade ocorreu, no fuso [timezone].
 * - [declaredAt] é quando a pessoa declarou o resultado; nunca muda numa correção.
 * - [occurredAt] é quando a atividade aconteceu, se informado (pode diferir de [declaredAt]).
 */
data class HabitLog(
    val id: UUID,
    val habitId: UUID,
    val date: LocalDate,
    val timezone: ZoneId,
    val status: LogStatus,
    val quantity: BigDecimal?,
    val durationMinutes: Int?,
    val observation: String?,
    val origin: LogOrigin,
    val declaredAt: Instant,
    val occurredAt: Instant?,
    val updatedAt: Instant,
)

/** Campos que a pessoa (ou a notificação) informa ao registrar ou corrigir. */
data class LogDraft(
    val date: LocalDate,
    val status: LogStatus,
    val quantity: BigDecimal? = null,
    val durationMinutes: Int? = null,
    val observation: String? = null,
    val origin: LogOrigin = LogOrigin.ANDROID,
    val occurredAt: Instant? = null,
)
