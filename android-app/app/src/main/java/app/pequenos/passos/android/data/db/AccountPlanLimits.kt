package app.pequenos.passos.android.data.db

import app.pequenos.passos.android.domain.model.PlanLimits
import app.pequenos.passos.android.domain.model.PlanLimitsProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Limites do plano da conta, lidos do cache em `sync_meta` (gravado a partir de `/me/plan` e do `account` de
 * `/sync/changes`). Sem plano conhecido vale o gratuito; sem rede vale o último conhecido. O servidor decide.
 */
class AccountPlanLimits(private val dao: SyncMetaDao) : PlanLimitsProvider {

    override suspend fun current(): PlanLimits = dao.get().toLimits()

    fun observe(): Flow<PlanLimits> = dao.observe().map { it.toLimits() }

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
