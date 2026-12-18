package app.pequenos.passos.android.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pequenos.passos.android.data.migration.ActiveChoice
import app.pequenos.passos.android.data.migration.MigrationGateway
import app.pequenos.passos.android.data.migration.MigrationOffer
import app.pequenos.passos.android.data.migration.MigrationPreparation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MigrationState(
    /** Lendo a conta pela primeira vez. */
    val loading: Boolean = true,
    val offer: MigrationOffer? = null,
    /** Escolha do hábito ativo; só vale quando [MigrationOffer.needsChoice]. */
    val choice: ActiveChoice? = null,
    val busy: Boolean = false,
    /** A conta não pôde ser lida ou a cópia falhou: os dados do aparelho continuam intactos. */
    val failed: Boolean = false,
    /** Terminou (migrou, não havia o que levar ou a pessoa recusou): a tela volta a Hoje. */
    val finished: Boolean = false,
) {
    val canConfirm get() = offer != null && !busy && (!offer.needsChoice || choice != null)
}

class MigrationViewModel(private val gateway: MigrationGateway) : ViewModel() {
    private val _state = MutableStateFlow(MigrationState())
    val state: StateFlow<MigrationState> = _state

    init { load() }

    fun load() {
        _state.update { it.copy(loading = true, failed = false) }
        viewModelScope.launch {
            val preparation = try {
                gateway.prepare()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                MigrationPreparation.Unavailable
            }
            _state.update {
                when (preparation) {
                    is MigrationPreparation.Ready -> it.copy(loading = false, offer = preparation.offer)
                    MigrationPreparation.NothingToMigrate -> it.copy(loading = false, finished = true)
                    MigrationPreparation.Unavailable -> it.copy(loading = false, failed = true)
                }
            }
        }
    }

    fun onChoice(choice: ActiveChoice) = _state.update { it.copy(choice = choice) }

    fun confirm() {
        val s = _state.value
        if (!s.canConfirm) return
        _state.update { it.copy(busy = true, failed = false) }
        viewModelScope.launch {
            val ok = try {
                gateway.migrate(if (s.offer!!.needsChoice) s.choice else null)
                true
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
            _state.update { it.copy(busy = false, finished = ok, failed = !ok) }
        }
    }

    /** "Agora não": nada muda; os dados ficam no aparelho e voltam a aparecer ao sair da conta. */
    fun decline() = _state.update { it.copy(finished = true) }
}
