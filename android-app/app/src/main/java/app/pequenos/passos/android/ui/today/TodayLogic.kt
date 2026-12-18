package app.pequenos.passos.android.ui.today

import app.pequenos.passos.android.domain.model.LogStatus
import app.pequenos.passos.android.domain.model.RecordState
import app.pequenos.passos.android.domain.rules.RecordStates
import app.pequenos.passos.android.domain.rules.TodayItem
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.DayOfWeek
import java.time.LocalDate

/** As três opções da complementação. Com meta, cada uma preenche a quantidade; sem meta, define o resultado. */
enum class ResultChoice(val status: LogStatus) {
    NOT_DONE(LogStatus.NOT_DONE),
    PARTIAL(LogStatus.PARTIALLY_DONE),
    DONE(LogStatus.DONE),
}

/** Regras puras da tela Hoje (sem Android), na mesma linha do `log-dialog` e do `habit-card` da web. */
object TodayLogic {
    const val QUANTITY_MAX_TEXT = "999999999"
    private val QUANTITY_MAX = BigDecimal(QUANTITY_MAX_TEXT)

    /** Segunda a domingo da semana de [date]. */
    fun weekOf(date: LocalDate): List<LocalDate> {
        val monday = date.with(DayOfWeek.MONDAY)
        return (0..6).map { monday.plusDays(it.toLong()) }
    }

    /**
     * Quantidade que alimenta a barra; `null` quando há resultado sem quantidade informada (parcial sem número).
     * Concluído sem quantidade vale a meta; sem registro ou não realizado vale zero.
     */
    fun amount(item: TodayItem): BigDecimal? {
        val log = item.latest ?: return BigDecimal.ZERO
        log.quantity?.let { return it }
        return when (log.status) {
            LogStatus.DONE -> item.habit.goal
            LogStatus.PARTIALLY_DONE -> null
            LogStatus.NOT_DONE -> BigDecimal.ZERO
        }
    }

    /** Percentual da meta, de 0 a 100. Sem meta ou sem quantidade, 0. */
    fun percent(amount: BigDecimal?, goal: BigDecimal?): Int {
        if (amount == null || goal == null || goal.signum() <= 0) return 0
        return amount.multiply(BigDecimal(100)).divide(goal, 0, RoundingMode.FLOOR).toInt().coerceIn(0, 100)
    }

    /** Quantidade que a opção preenche: zero, metade da meta (metas inteiras maiores que 1 arredondam para cima) ou a meta. */
    fun fill(goal: BigDecimal, choice: ResultChoice): BigDecimal = when (choice) {
        ResultChoice.NOT_DONE -> BigDecimal.ZERO
        ResultChoice.DONE -> goal
        ResultChoice.PARTIAL -> {
            val half = goal.divide(BigDecimal(2), 3, RoundingMode.HALF_UP)
            val wholeGoal = goal.stripTrailingZeros().scale() <= 0 && goal > BigDecimal.ONE
            if (wholeGoal) half.setScale(0, RoundingMode.CEILING) else half
        }
    }

    /** Aceita "10", "10,5" e "10.5". Vazio, negativo, acima do máximo ou não numérico devolve `null`. */
    fun parseQuantity(text: String): BigDecimal? {
        val value = text.trim().replace(',', '.').toBigDecimalOrNull() ?: return null
        if (value.signum() < 0 || value > QUANTITY_MAX) return null
        return value.setScale(3, RoundingMode.HALF_UP).stripTrailingZeros().let { if (it.scale() < 0) it.setScale(0) else it }
    }

    /** Texto do campo numérico: sem zeros à direita e com vírgula decimal. */
    fun format(value: BigDecimal): String = value.stripTrailingZeros().let { if (it.scale() < 0) it.setScale(0) else it }
        .toPlainString().replace('.', ',')

    /** Resultado mostrado pela complementação: com meta e quantidade informada, a quantidade decide. */
    fun statusFor(goal: BigDecimal?, quantity: BigDecimal?, chosen: LogStatus?): LogStatus? =
        if (goal != null && quantity != null) RecordStates.statusForQuantity(quantity, goal) else chosen

    fun counts(items: List<TodayItem>): DaySummary {
        val states = items.map { it.state }
        return DaySummary(
            total = items.size,
            done = states.count { it == RecordState.DONE },
            partial = states.count { it == RecordState.PARTIAL },
            notDone = states.count { it == RecordState.NOT_DONE },
            none = states.count { it == RecordState.NONE },
        )
    }

    fun isFuture(date: LocalDate, today: LocalDate): Boolean = date.isAfter(today)
}

/** Contagem do dia por estado; "Sem registro" nunca é tratado como falha. */
data class DaySummary(val total: Int, val done: Int, val partial: Int, val notDone: Int, val none: Int)
