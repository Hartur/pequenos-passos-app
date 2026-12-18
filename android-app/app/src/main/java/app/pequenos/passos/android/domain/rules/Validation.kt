package app.pequenos.passos.android.domain.rules

import app.pequenos.passos.android.domain.model.HabitDraft
import app.pequenos.passos.android.domain.model.LogDraft
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/** Problema de um campo; a interface traduz para texto em português. Limites iguais aos da API. */
enum class FieldError {
    NAME_BLANK, NAME_TOO_LONG, DESCRIPTION_TOO_LONG, CATEGORY_TOO_LONG, UNIT_TOO_LONG, CONTEXT_TOO_LONG,
    GOAL_INVALID, NO_DAYS_SELECTED, REMINDER_TIME_MISSING,
    QUANTITY_INVALID, DURATION_INVALID, OBSERVATION_TOO_LONG, DATE_TOO_FAR_IN_FUTURE,
}

object Validation {
    const val NAME_MAX = 80
    const val DESCRIPTION_MAX = 500
    const val CATEGORY_MAX = 40
    const val UNIT_MAX = 40
    const val CONTEXT_MAX = 500
    const val OBSERVATION_MAX = 1000
    const val DURATION_MAX = 1440

    /** `numeric(9,3)` na API: até 9 dígitos inteiros e 3 decimais. */
    private fun fitsNumeric(value: BigDecimal): Boolean {
        val stripped = value.stripTrailingZeros()
        val decimals = maxOf(stripped.scale(), 0)
        return decimals <= 3 && stripped.precision() - stripped.scale() <= 9
    }

    fun habit(draft: HabitDraft): List<FieldError> = buildList {
        if (draft.name.isBlank()) add(FieldError.NAME_BLANK)
        else if (draft.name.trim().length > NAME_MAX) add(FieldError.NAME_TOO_LONG)
        if ((draft.description?.trim()?.length ?: 0) > DESCRIPTION_MAX) add(FieldError.DESCRIPTION_TOO_LONG)
        if ((draft.category?.trim()?.length ?: 0) > CATEGORY_MAX) add(FieldError.CATEGORY_TOO_LONG)
        if ((draft.unit?.trim()?.length ?: 0) > UNIT_MAX) add(FieldError.UNIT_TOO_LONG)
        if ((draft.context?.trim()?.length ?: 0) > CONTEXT_MAX) add(FieldError.CONTEXT_TOO_LONG)
        draft.goal?.let { if (it < BigDecimal("0.001") || !fitsNumeric(it)) add(FieldError.GOAL_INVALID) }
        if (draft.daysOfWeek.isEmpty()) add(FieldError.NO_DAYS_SELECTED)
        if (draft.reminderEnabled && draft.reminderTime == null) add(FieldError.REMINDER_TIME_MISSING)
    }

    fun log(draft: LogDraft, zone: ZoneId, now: Instant): List<FieldError> = buildList {
        draft.quantity?.let { if (it.signum() < 0 || !fitsNumeric(it)) add(FieldError.QUANTITY_INVALID) }
        draft.durationMinutes?.let { if (it !in 0..DURATION_MAX) add(FieldError.DURATION_INVALID) }
        if ((draft.observation?.trim()?.length ?: 0) > OBSERVATION_MAX) add(FieldError.OBSERVATION_TOO_LONG)
        if (!isAllowedActivityDate(draft.date, now, zone)) add(FieldError.DATE_TOO_FAR_IN_FUTURE)
    }

    private val LATEST_OFFSET_ON_EARTH = ZoneOffset.ofHours(14)

    /**
     * Mesma tolerância da API (`HabitLogPolicy`): até um dia depois de "hoje" no fuso informado,
     * limitado ao "hoje" de UTC+14 (o primeiro lugar do mundo a virar o dia).
     */
    fun isAllowedActivityDate(date: LocalDate, now: Instant, zone: ZoneId): Boolean {
        val requestedToday = now.atZone(zone).toLocalDate()
        val latestToday = now.atOffset(LATEST_OFFSET_ON_EARTH).toLocalDate()
        val today = if (requestedToday.isAfter(latestToday)) latestToday else requestedToday
        return !date.isAfter(today.plusDays(1))
    }
}

/** Texto vazio ou só espaços vira `null`; o resto é aparado (como a API). */
fun String?.normalized(): String? = this?.trim()?.ifEmpty { null }
