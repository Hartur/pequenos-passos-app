package app.pequenos.passos.android.data.session

import app.pequenos.passos.android.data.db.DataScopeKey
import app.pequenos.passos.android.data.db.ModeHolder
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * Saída da conta no aparelho (sair e excluir a conta): apaga a sessão, cancela a sincronização em segundo plano,
 * volta ao banco do modo sem conta (o que cancela os lembretes da conta e restaura os do modo sem conta) e apaga
 * o arquivo do banco da conta. Os dados do modo sem conta nunca são tocados.
 *
 * Quem chama costuma ser a tela da conta, desfeita pela própria troca de banco: depois que a sessão começa a ser
 * apagada, a limpeza não pode ser cancelada no meio (o banco da conta ficaria no aparelho).
 */
class AccountExit(
    private val modeHolder: ModeHolder,
    private val session: SessionStore,
    /** Revoga o refresh no servidor (se houver rede) e apaga a sessão; não falha por falta de rede. */
    private val revokeSession: suspend () -> Unit,
    /** `DELETE /me` com a senha; falhas chegam como `ApiError` e nada local é apagado. */
    private val deleteRemote: suspend (password: String) -> Unit,
    private val cancelSync: () -> Unit,
    private val whileSyncIdle: suspend (suspend () -> Unit) -> Unit,
    private val deleteDatabase: (DataScopeKey) -> Unit,
) {
    /** Sair: os dados continuam no servidor e na web. */
    suspend fun signOut() = withContext(NonCancellable) {
        val key = modeHolder.current.key
        revokeSession()
        cleanUp(key)
    }

    /** Exclui a conta no servidor e, só se isso deu certo, faz a mesma limpeza local. */
    suspend fun deleteAccount(password: String) {
        val key = modeHolder.current.key
        deleteRemote(password)
        withContext(NonCancellable) {
            session.clear()
            cleanUp(key)
        }
    }

    private suspend fun cleanUp(key: DataScopeKey) {
        session.clear()
        cancelSync()
        modeHolder.switchTo(DataScopeKey.NoAccount)
        if (key is DataScopeKey.Account) {
            whileSyncIdle {
                modeHolder.close(key)
                deleteDatabase(key)
            }
        }
    }
}
