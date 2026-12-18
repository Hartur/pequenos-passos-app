package app.pequenos.passos.android.domain.rules

import app.pequenos.passos.android.domain.model.HabitLog
import app.pequenos.passos.android.domain.model.LogStatus
import app.pequenos.passos.android.domain.model.RecordState
import java.math.BigDecimal

/** Resultado de um registro ou de um dia (mesmo comportamento da web, `shared/record-state.ts`). */
object RecordStates {

    fun stateOf(status: LogStatus?): RecordState = when (status) {
        LogStatus.DONE -> RecordState.DONE
        LogStatus.PARTIALLY_DONE -> RecordState.PARTIAL
        LogStatus.NOT_DONE -> RecordState.NOT_DONE
        null -> RecordState.NONE
    }

    /** Zero (ou menos) é não realizado, abaixo da meta é parcial e a meta ou mais é completo. */
    fun statusForQuantity(quantity: BigDecimal, goal: BigDecimal): LogStatus = when {
        quantity.signum() <= 0 -> LogStatus.NOT_DONE
        quantity < goal -> LogStatus.PARTIALLY_DONE
        else -> LogStatus.DONE
    }

    /** Resume um dia a partir do estado de cada hábito programado. */
    fun dayState(states: List<RecordState>): RecordState = when {
        states.isNotEmpty() && states.all { it == RecordState.DONE } -> RecordState.DONE
        states.any { it == RecordState.DONE || it == RecordState.PARTIAL } -> RecordState.PARTIAL
        RecordState.NOT_DONE in states -> RecordState.NOT_DONE
        else -> RecordState.NONE
    }

    /** Com vários registros no dia vale o mais recente: maior `declaredAt`, desempatado pelo id. */
    fun latest(logs: List<HabitLog>): HabitLog? =
        logs.maxWithOrNull(compareBy<HabitLog> { it.declaredAt }.thenBy { it.id })
}
