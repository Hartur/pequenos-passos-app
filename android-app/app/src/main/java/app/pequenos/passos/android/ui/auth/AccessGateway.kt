package app.pequenos.passos.android.ui.auth

import app.pequenos.passos.android.data.remote.AccountApi
import app.pequenos.passos.android.data.remote.ApiError
import app.pequenos.passos.android.data.remote.AuthApi
import app.pequenos.passos.android.data.session.SessionStore

/** Operações das telas de acesso. Falhas chegam como [ApiError]; os ViewModels as convertem em mensagens. */
interface AccessGateway {
    /** Entra e liga a sessão à conta; ao terminar, o aplicativo já está no banco da conta. */
    suspend fun signIn(email: String, password: String)
    suspend fun register(email: String, password: String, displayName: String, timezone: String)
    suspend fun confirmEmail(email: String, code: String)
    suspend fun resendConfirmation(email: String)
    suspend fun requestPasswordReset(email: String)
    suspend fun resetPassword(email: String, code: String, newPassword: String)
}

class ApiAccessGateway(
    private val auth: AuthApi,
    private val account: AccountApi,
    private val session: SessionStore,
) : AccessGateway {

    override suspend fun signIn(email: String, password: String) {
        auth.login(email, password)
        val profile = try {
            account.me()
        } catch (e: ApiError) {
            // Sem saber a conta não dá para escolher o banco: desfaz a sessão e a pessoa tenta de novo.
            session.clear()
            throw e
        }
        // Hook da etapa A5: aqui o aplicativo passa ao banco da conta; a pergunta sobre levar os dados do
        // aparelho (migração) entra neste ponto, antes de a navegação voltar a Hoje.
        session.bindAccount(profile.id)
    }

    override suspend fun register(email: String, password: String, displayName: String, timezone: String) =
        auth.register(email, password, displayName, timezone)

    override suspend fun confirmEmail(email: String, code: String) = auth.confirmEmail(email, code)
    override suspend fun resendConfirmation(email: String) = auth.resendEmailConfirmation(email)
    override suspend fun requestPasswordReset(email: String) = auth.requestPasswordReset(email)
    override suspend fun resetPassword(email: String, code: String, newPassword: String) =
        auth.confirmPasswordReset(email, code, newPassword)
}
