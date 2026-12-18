package app.pequenos.passos.android.ui.more

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pequenos.passos.android.data.remote.ApiCodes
import app.pequenos.passos.android.data.remote.ApiError
import app.pequenos.passos.android.data.sync.SyncStatus
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Confirmação aberta na tela (só uma por vez). */
enum class ExitDialog { NONE, SIGN_OUT, DELETE }

enum class DeleteError { WRONG_PASSWORD, NETWORK, SESSION_EXPIRED, GENERIC }

data class AccountMoreState(
    val status: SyncStatus = SyncStatus.Synced(null),
    val lastSyncAt: Instant? = null,
    /** Alterações locais ainda não enviadas; o aviso de sair usa este número. */
    val unsynced: Int = 0,
    val issues: List<SyncIssue> = emptyList(),
    val syncing: Boolean = false,
    val dialog: ExitDialog = ExitDialog.NONE,
    /** Sair ou excluir em andamento: a tela bloqueia os botões. */
    val busy: Boolean = false,
    val deleteError: DeleteError? = null,
    /** Não foi possível limpar o aparelho ao sair; a pessoa pode tentar de novo. */
    val exitFailed: Boolean = false,
)

private data class Local(
    val syncing: Boolean = false,
    val dialog: ExitDialog = ExitDialog.NONE,
    val busy: Boolean = false,
    val deleteError: DeleteError? = null,
    val exitFailed: Boolean = false,
)

/**
 * Mais com conta: estado da sincronização, "Sincronizar agora", pendências e a saída da conta (sair e excluir).
 * Ao concluir a saída o aplicativo troca de banco e a tela é refeita no modo sem conta.
 */
class AccountMoreViewModel(private val gateway: AccountMoreGateway) : ViewModel() {
    private val local = MutableStateFlow(Local())

    val state: StateFlow<AccountMoreState> = combine(
        gateway.status, gateway.lastSyncAt, gateway.unsyncedCount, gateway.issues, local,
    ) { status, last, unsynced, issues, l ->
        AccountMoreState(status, last, unsynced, issues, l.syncing, l.dialog, l.busy, l.deleteError, l.exitFailed)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AccountMoreState())

    fun syncNow() {
        if (local.value.syncing || local.value.busy) return
        local.update { it.copy(syncing = true) }
        viewModelScope.launch {
            try {
                gateway.syncNow()
            } finally {
                local.update { it.copy(syncing = false) }
            }
        }
    }

    /** "Dispensar": a pessoa viu o aviso. O item local e a cópia da conta não mudam. */
    fun dismissIssue(id: Long) {
        viewModelScope.launch { gateway.dismissIssue(id) }
    }

    fun requestSignOut() = local.update { if (it.busy) it else it.copy(dialog = ExitDialog.SIGN_OUT, exitFailed = false) }

    fun requestDelete() = local.update { if (it.busy) it else it.copy(dialog = ExitDialog.DELETE, deleteError = null, exitFailed = false) }

    fun cancelDialog() = local.update { if (it.busy) it else it.copy(dialog = ExitDialog.NONE, deleteError = null) }

    fun confirmSignOut() {
        if (local.value.busy) return
        local.update { it.copy(busy = true, exitFailed = false) }
        viewModelScope.launch {
            try {
                gateway.signOut()
                local.update { Local() }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                local.update { it.copy(busy = false, dialog = ExitDialog.NONE, exitFailed = true) }
            }
        }
    }

    fun confirmDelete(password: String) {
        if (local.value.busy) return
        if (password.isEmpty()) {
            local.update { it.copy(deleteError = DeleteError.WRONG_PASSWORD) }
            return
        }
        local.update { it.copy(busy = true, deleteError = null) }
        viewModelScope.launch {
            try {
                gateway.deleteAccount(password)
                local.update { Local() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiError) {
                local.update { it.copy(busy = false, deleteError = deleteErrorOf(e)) }
            } catch (_: Exception) {
                local.update { it.copy(busy = false, deleteError = DeleteError.GENERIC) }
            }
        }
    }

    private fun deleteErrorOf(e: ApiError): DeleteError = when {
        e is ApiError.Network -> DeleteError.NETWORK
        e is ApiError.SessionExpired -> DeleteError.SESSION_EXPIRED
        e is ApiError.Http && e.code == ApiCodes.INVALID_CREDENTIALS -> DeleteError.WRONG_PASSWORD
        else -> DeleteError.GENERIC
    }
}
