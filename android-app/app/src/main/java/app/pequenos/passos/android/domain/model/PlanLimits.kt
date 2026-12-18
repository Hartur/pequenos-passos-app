package app.pequenos.passos.android.domain.model

/**
 * Limites de plano (ver docs/produto/planos-e-limites.md).
 * Hábitos arquivados não contam; corrigir ou complementar um registro não consome o limite,
 * e excluir um registro libera o dia — por isso as contagens recebidas são sempre de itens existentes.
 */
data class PlanLimits(val activeHabits: Int, val logsPerHabitPerDay: Int) {

    fun allowsNewHabit(activeCount: Int): Boolean = activeCount < activeHabits

    /** [logsOnDay] são os registros que já existem para o hábito naquele dia (sem contar o que será corrigido). */
    fun allowsNewLog(logsOnDay: Int): Boolean = logsOnDay < logsPerHabitPerDay

    companion object {
        /** Gratuito sem conta: 1 hábito ativo e 1 registro por hábito por dia. */
        val FREE_NO_ACCOUNT = PlanLimits(activeHabits = 1, logsPerHabitPerDay = 1)
    }
}
