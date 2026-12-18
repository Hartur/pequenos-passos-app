package app.pequenos.passos.android.ui.subscription

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pequenos.passos.android.data.db.AccountPlanState
import app.pequenos.passos.android.data.remote.ApiCodes
import app.pequenos.passos.android.data.remote.ApiError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Ações da assinatura; cada uma pede confirmação antes de ir à API. */
enum class SubscriptionAction { SUBSCRIBE, CANCEL, RESUME }

/** O que deu certo, para a tela explicar sem cobrar nada e sem pressa. */
enum class SubscriptionDone { SUBSCRIBED, SUBSCRIBED_RESTORED, CANCELED, RESUMED }

enum class SubscriptionError { NOT_ACTIVE, NOT_RESUMABLE, PERIOD_ENDED, NOT_APPROVED, NETWORK, SESSION_EXPIRED, GENERIC }

data class SubscriptionUiState(
    val plan: AccountPlanState = AccountPlanState(),
    /** Assinatura lida da API; nula enquanto carrega ou sem rede. */
    val info: SubscriptionInfo? = null,
    val loading: Boolean = true,
    val loadFailed: Boolean = false,
    /** Confirmação aberta. */
    val confirming: SubscriptionAction? = null,
    val busy: Boolean = false,
    val error: SubscriptionError? = null,
    val done: SubscriptionDone? = null,
)

private data class Local(
    val info: SubscriptionInfo? = null,
    val loading: Boolean = true,
    val loadFailed: Boolean = false,
    val confirming: SubscriptionAction? = null,
    val busy: Boolean = false,
    val error: SubscriptionError? = null,
    val done: SubscriptionDone? = null,
)

/**
 * Assinatura do premium com pagamento simulado (nenhuma cobrança). O plano e os limites mostrados vêm do aparelho
 * ([SubscriptionGateway.plan]); a API só é consultada para o período e o cancelamento.
 */
class SubscriptionViewModel(private val gateway: SubscriptionGateway) : ViewModel() {
    private val local = MutableStateFlow(Local())

    val state: StateFlow<SubscriptionUiState> = combine(gateway.plan, local) { plan, l ->
        SubscriptionUiState(plan, l.info, l.loading, l.loadFailed, l.confirming, l.busy, l.error, l.done)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SubscriptionUiState())

    init { load() }

    fun load() {
        local.update { it.copy(loading = true, loadFailed = false) }
        viewModelScope.launch {
            try {
                val info = gateway.load()
                local.update { it.copy(info = info, loading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                local.update { it.copy(loading = false, loadFailed = true) }
            }
        }
    }

    fun request(action: SubscriptionAction) = local.update { if (it.busy) it else it.copy(confirming = action, error = null, done = null) }

    fun dismissConfirm() = local.update { if (it.busy) it else it.copy(confirming = null) }

    fun confirm() {
        val action = local.value.confirming ?: return
        if (local.value.busy) return
        // Guardados antes da assinatura: depois dela voltam como arquivados, e a tela avisa.
        val hadHidden = state.value.plan.hiddenHabitCount > 0
        local.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                val info = when (action) {
                    SubscriptionAction.SUBSCRIBE -> gateway.subscribe()
                    SubscriptionAction.CANCEL -> gateway.cancel()
                    SubscriptionAction.RESUME -> gateway.resume()
                }
                val done = when (action) {
                    SubscriptionAction.SUBSCRIBE -> if (hadHidden) SubscriptionDone.SUBSCRIBED_RESTORED else SubscriptionDone.SUBSCRIBED
                    SubscriptionAction.CANCEL -> SubscriptionDone.CANCELED
                    SubscriptionAction.RESUME -> SubscriptionDone.RESUMED
                }
                local.update { it.copy(info = info, busy = false, confirming = null, done = done, loadFailed = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                local.update { it.copy(busy = false, confirming = null, error = errorOf(e)) }
                // A recusa costuma indicar que a assinatura mudou em outro lugar.
                load()
            }
        }
    }

    private fun errorOf(e: Exception): SubscriptionError = when {
        e is ApiError.Network -> SubscriptionError.NETWORK
        e is ApiError.SessionExpired -> SubscriptionError.SESSION_EXPIRED
        e is ApiError.Http -> when (e.code) {
            ApiCodes.SUBSCRIPTION_NOT_ACTIVE, ApiCodes.SUBSCRIPTION_NOT_FOUND -> SubscriptionError.NOT_ACTIVE
            ApiCodes.SUBSCRIPTION_NOT_RESUMABLE -> SubscriptionError.NOT_RESUMABLE
            ApiCodes.SUBSCRIPTION_PERIOD_ENDED -> SubscriptionError.PERIOD_ENDED
            ApiCodes.PREMIUM_PAYMENT_NOT_APPROVED -> SubscriptionError.NOT_APPROVED
            else -> SubscriptionError.GENERIC
        }
        else -> SubscriptionError.GENERIC
    }
}
