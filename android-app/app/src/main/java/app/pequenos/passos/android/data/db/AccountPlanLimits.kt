package app.pequenos.passos.android.data.db

import app.pequenos.passos.android.domain.model.PlanLimits
import app.pequenos.passos.android.domain.model.PlanLimitsProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant

/** Plano da conta como o aparelho o conhece (cópia do `account` de `/sync/changes`). */
data class AccountPlanState(
    val premium: Boolean = false,
    val limits: PlanLimits = PlanLimits.FREE,
    /** Depois do fim do premium, a pessoa precisa escolher o hábito que continua ativo. */
    val choicePending: Boolean = false,
    /** Hábitos guardados (ocultos) à espera da remoção; nunca listados. */
    val hiddenHabitCount: Int = 0,
    val removalAt: Instant? = null,
) {
    companion object {
        const val PREMIUM_PLAN = "PREMIUM"

        fun of(meta: SyncMetaEntity?): AccountPlanState {
            val habits = meta?.activeHabitsLimit
            val logs = meta?.dailyLogsLimit
            return AccountPlanState(
                premium = meta?.plan == PREMIUM_PLAN,
                limits = if (habits != null && logs != null) PlanLimits(habits, logs) else PlanLimits.FREE,
                choicePending = meta?.activeHabitChoicePending == true,
                hiddenHabitCount = meta?.hiddenHabitCount ?: 0,
                removalAt = meta?.removalAt,
            )
        }
    }
}

/**
 * Limites do plano da conta, lidos do cache em `sync_meta` (gravado a partir de `/me/plan` e do `account` de
 * `/sync/changes`). Sem plano conhecido vale o gratuito; sem rede vale o último conhecido. O servidor decide.
 */
class AccountPlanLimits(private val dao: SyncMetaDao) : PlanLimitsProvider {

    override suspend fun current(): PlanLimits = dao.get().toLimits()

    fun observe(): Flow<PlanLimits> = dao.observe().map { it.toLimits() }

    fun observePlan(): Flow<AccountPlanState> = dao.observe().map { AccountPlanState.of(it) }

    /** Guarda o plano e os limites recebidos da API, preservando o restante do estado de sincronização. */
    suspend fun save(plan: String, limits: PlanLimits) {
        val meta = dao.get() ?: SyncMetaEntity()
        dao.put(meta.copy(plan = plan, activeHabitsLimit = limits.activeHabits, dailyLogsLimit = limits.logsPerHabitPerDay))
    }

    private fun SyncMetaEntity?.toLimits(): PlanLimits {
        val habits = this?.activeHabitsLimit
        val logs = this?.dailyLogsLimit
        return if (habits != null && logs != null) PlanLimits(habits, logs) else PlanLimits.FREE
    }
}
