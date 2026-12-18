package app.pequenos.passos.android.ui.subscription

import app.pequenos.passos.android.data.db.AccountPlanState
import app.pequenos.passos.android.data.db.SyncMetaDao
import app.pequenos.passos.android.data.db.SyncMetaEntity
import app.pequenos.passos.android.data.remote.ActiveHabitChoiceDto
import app.pequenos.passos.android.data.remote.ApiCodes
import app.pequenos.passos.android.data.remote.ApiError
import app.pequenos.passos.android.data.remote.SubscriptionApi
import app.pequenos.passos.android.data.remote.SubscriptionDto
import app.pequenos.passos.android.data.remote.code
import app.pequenos.passos.android.data.sync.SyncOutcome
import app.pequenos.passos.android.domain.model.PlanLimits
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Assinatura como a tela a mostra; o texto do aviso de pagamento simulado vem da API. */
data class SubscriptionInfo(
    val periodEnd: Instant?,
    val cancelAtPeriodEnd: Boolean,
    val paymentNotice: String?,
)

data class ChoiceCandidate(val id: String, val name: String, val category: String?, val lastLogDate: LocalDate?)

data class ChoiceInfo(val pending: Boolean, val removalAt: Instant?, val candidates: List<ChoiceCandidate>)

/** O que a tela de assinatura precisa, atrás de uma interface para testar os ViewModels sem banco nem rede. */
interface SubscriptionGateway {
    /** Plano, limites e hábitos guardados, como o aparelho os conhece (sempre disponível, mesmo sem rede). */
    val plan: Flow<AccountPlanState>

    /** Falhas chegam como [ApiError]. */
    suspend fun load(): SubscriptionInfo
    suspend fun subscribe(): SubscriptionInfo
    suspend fun cancel(): SubscriptionInfo
    suspend fun resume(): SubscriptionInfo
}

/** O que a tela de escolha do hábito precisa. */
interface ChoiceGateway {
    /** Há escolha pendente, segundo a última sincronização. */
    val pending: Flow<Boolean>

    /** Alterações locais ainda não enviadas (as que seriam descartadas ao sair). Enquanto a escolha está pendente, a API as recusa. */
    val unsyncedCount: Flow<Int>

    /** Lê os candidatos. Se a conta já não está pendente (resolvida em outro lugar), o aparelho se atualiza. */
    suspend fun loadChoice(): ChoiceInfo

    /** Registra a escolha; "já escolhido" conta como sucesso. Depois, o aparelho se atualiza. */
    suspend fun choose(habitId: String)

    suspend fun signOut()
}

/**
 * Liga a assinatura e a escolha à API e ao banco da conta. Depois de cada mudança, sincroniza: é o `account` de
 * `/sync/changes` que atualiza plano e limites (e traz ou retira os hábitos ocultados).
 */
class AppPlanGateway(
    private val api: SubscriptionApi,
    private val meta: SyncMetaDao,
    override val unsyncedCount: Flow<Int>,
    private val sync: suspend () -> SyncOutcome,
    private val exit: suspend () -> Unit,
) : SubscriptionGateway, ChoiceGateway {
    override val plan: Flow<AccountPlanState> = meta.observe().map { AccountPlanState.of(it) }
    override val pending: Flow<Boolean> = plan.map { it.choicePending }

    override suspend fun load(): SubscriptionInfo = api.get().toInfo()

    override suspend fun subscribe(): SubscriptionInfo {
        val info = api.subscribe().toInfo()
        // Sem rede para a sincronização, os limites do premium já valem aqui (o servidor os aplica de qualquer forma).
        if (sync() !is SyncOutcome.Completed) {
            update {
                it.copy(
                    plan = AccountPlanState.PREMIUM_PLAN, activeHabitsLimit = PlanLimits.PREMIUM.activeHabits,
                    dailyLogsLimit = PlanLimits.PREMIUM.logsPerHabitPerDay, activeHabitChoicePending = false,
                )
            }
        }
        return info
    }

    override suspend fun cancel(): SubscriptionInfo = api.cancel().toInfo().also { sync() }

    override suspend fun resume(): SubscriptionInfo = api.resume().toInfo().also { sync() }

    private suspend fun update(change: (SyncMetaEntity) -> SyncMetaEntity) {
        meta.put(change(meta.get() ?: SyncMetaEntity()))
    }

    /** A conta já não pede escolha: guarda isso já (a pessoa pode estar sem rede) e deixa a sincronização trazer o resto. */
    private suspend fun markChosen() {
        update { it.copy(activeHabitChoicePending = false) }
        sync()
    }

    override suspend fun loadChoice(): ChoiceInfo {
        val dto = api.activeHabitChoice()
        if (!dto.pending) markChosen()
        return dto.toInfo()
    }

    override suspend fun choose(habitId: String) {
        try {
            api.chooseHabit(habitId)
        } catch (e: ApiError) {
            if (e.code != ApiCodes.ACTIVE_HABIT_ALREADY_CHOSEN) throw e
        }
        markChosen()
    }

    override suspend fun signOut() = exit()

    private fun ActiveHabitChoiceDto.toInfo() = ChoiceInfo(
        pending = pending,
        removalAt = removalAt?.let { runCatching { Instant.parse(it) }.getOrNull() },
        candidates = candidates.map {
            ChoiceCandidate(it.id, it.name, it.category, it.lastLogDate?.let { d -> runCatching { LocalDate.parse(d) }.getOrNull() })
        },
    )

    private fun SubscriptionDto.toInfo() = SubscriptionInfo(
        periodEnd = periodEndAt?.let { runCatching { Instant.parse(it) }.getOrNull() },
        cancelAtPeriodEnd = cancelAtPeriodEnd == true,
        paymentNotice = paymentNotice,
    )
}
