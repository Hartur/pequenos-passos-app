package app.pequenos.passos.android.domain.model

import app.pequenos.passos.android.domain.rules.FieldError

/** Resultado de criar, editar, arquivar ou reativar um hábito. Recusas não são erros: a interface as explica com neutralidade. */
sealed interface HabitResult {
    data class Saved(val habit: Habit) : HabitResult
    /** O limite de hábitos ativos do plano foi atingido; [limit] é o valor do plano. */
    data class LimitReached(val limit: Int) : HabitResult
    data class Invalid(val errors: List<FieldError>) : HabitResult
    data object NotFound : HabitResult
}

/** Resultado de registrar, corrigir ou complementar um registro. */
sealed interface LogResult {
    /** [created] é falso quando um registro existente foi corrigido ou complementado. */
    data class Saved(val log: HabitLog, val created: Boolean) : LogResult
    /** O limite de registros por hábito por dia foi atingido; [limit] é o valor do plano. */
    data class LimitReached(val limit: Int) : LogResult
    data class Invalid(val errors: List<FieldError>) : LogResult
    data object HabitNotFound : LogResult
    /** Hábitos arquivados continuam consultáveis e aceitam correções, mas não novos registros. */
    data object HabitArchived : LogResult
    /** Já existe (ou existiu) outro registro com o mesmo identificador. */
    data object IdInUse : LogResult
}
