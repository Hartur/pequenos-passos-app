package app.pequenos.passos.android.ui.subscription

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pequenos.passos.android.data.remote.ApiError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ChoiceError { NETWORK, SESSION_EXPIRED, GENERIC }

data class ChoiceUiState(
    val loading: Boolean = true,
    val info: ChoiceInfo? = null,
    /** Não foi possível consultar os candidatos (sem rede, por exemplo); nada foi alterado. */
    val loadError: ChoiceError? = null,
    val selected: String? = null,
    /** Confirmação da escolha aberta. */
    val confirming: Boolean = false,
    val saving: Boolean = false,
    val saveError: ChoiceError? = null,
    val signOutDialog: Boolean = false,
    /** Alterações ainda não sincronizadas: sair as descarta, e o aviso diz quantas são. */
    val unsynced: Int = 0,
    /** A escolha foi registrada (ou já estava resolvida): a tela segue assim que o aparelho se atualizar. */
    val chosen: Boolean = false,
) {
    val candidate: ChoiceCandidate? get() = info?.candidates?.firstOrNull { it.id == selected }
}

/**
 * Escolha do hábito que continua ativo no plano gratuito, depois do fim do premium. A escolha não pode ser trocada
 * no gratuito: por isso pede confirmação, e a tela explica o que acontece com os demais antes.
 */
class ChoiceViewModel(private val gateway: ChoiceGateway) : ViewModel() {
    private val _state = MutableStateFlow(ChoiceUiState())
    val state: StateFlow<ChoiceUiState> = _state

    init {
        load()
        viewModelScope.launch { gateway.unsyncedCount.collect { count -> _state.update { it.copy(unsynced = count) } } }
    }

    fun load() {
        _state.update { it.copy(loading = true, loadError = null) }
        viewModelScope.launch {
            try {
                val info = gateway.loadChoice()
                _state.update { it.copy(loading = false, info = info, chosen = !info.pending, selected = it.selected?.takeIf { id -> info.candidates.any { c -> c.id == id } }) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, loadError = errorOf(e)) }
            }
        }
    }

    fun select(id: String) = _state.update { if (it.saving) it else it.copy(selected = id, saveError = null) }

    fun askConfirm() = _state.update { if (it.candidate == null || it.saving) it else it.copy(confirming = true, saveError = null) }

    fun dismissConfirm() = _state.update { if (it.saving) it else it.copy(confirming = false) }

    fun confirm() {
        val candidate = _state.value.candidate ?: return
        if (_state.value.saving) return
        _state.update { it.copy(saving = true, saveError = null) }
        viewModelScope.launch {
            try {
                gateway.choose(candidate.id)
                _state.update { it.copy(saving = false, confirming = false, chosen = true) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(saving = false, confirming = false, saveError = errorOf(e)) }
            }
        }
    }

    fun requestSignOut() = _state.update { it.copy(signOutDialog = true) }
    fun dismissSignOut() = _state.update { it.copy(signOutDialog = false) }

    fun confirmSignOut() {
        viewModelScope.launch {
            try {
                gateway.signOut()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.update { it.copy(signOutDialog = false, saveError = ChoiceError.GENERIC) }
            }
        }
    }

    private fun errorOf(e: Exception): ChoiceError = when (e) {
        is ApiError.Network -> ChoiceError.NETWORK
        is ApiError.SessionExpired -> ChoiceError.SESSION_EXPIRED
        else -> ChoiceError.GENERIC
    }
}
