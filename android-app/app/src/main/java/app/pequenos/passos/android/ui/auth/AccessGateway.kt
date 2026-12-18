package app.pequenos.passos.android.ui.auth

import app.pequenos.passos.android.data.migration.LocalDataProbe
import app.pequenos.passos.android.data.remote.AccountApi
import app.pequenos.passos.android.data.remote.ApiError
import app.pequenos.passos.android.data.remote.AuthApi
import app.pequenos.passos.android.data.session.SessionStore

/** Operações das telas de acesso. Falhas chegam como [ApiError]; os ViewModels as convertem em mensagens. */
interface AccessGateway {
    /** Entra e liga a sessão à conta; ao terminar, o aplicativo já está no banco da conta. */
    suspend fun signIn(email: String, password: String): SignInOutcome
    suspend fun register(email: String, password: String, displayName: String, timezone: String)
    suspend fun confirmEmail(email: String, code: String)
    suspend fun resendConfirmation(email: String)
    suspend fun requestPasswordReset(email: String)
    suspend fun resetPassword(email: String, code: String, newPassword: String)
}

/** Resultado de entrar: se há dados do aparelho sem conta, a tela de migração vem antes de Hoje. */
enum class SignInOutcome { DONE, OFFER_MIGRATION }

class ApiAccessGateway(
    private val auth: AuthApi,
    private val account: AccountApi,
    private val session: SessionStore,
    private val localData: LocalDataProbe = LocalDataProbe.None,
) : AccessGateway {

    override suspend fun signIn(email: String, password: String): SignInOutcome {
        // Só pergunta quando vem do modo sem conta (conta ainda não ligada); renovar a sessão da mesma conta não pergunta.
        val fromNoAccount = session.accountId.value == null
        auth.login(email, password)
        val profile = try {
            account.me()
        } catch (e: ApiError) {
            // Sem saber a conta não dá para escolher o banco: desfaz a sessão e a pessoa tenta de novo.
            session.clear()
            throw e
        }
        // Antes de passar ao banco da conta: há dados no aparelho para oferecer? (a oferta é feita depois da
        // primeira leitura da conta, na tela de migração; o banco sem conta não é tocado aqui.)
        val offer = fromNoAccount && try { localData.hasLocalData() } catch (_: Exception) { false }
        session.bindAccount(profile.id)
        return if (offer) SignInOutcome.OFFER_MIGRATION else SignInOutcome.DONE
    }

    override suspend fun register(email: String, password: String, displayName: String, timezone: String) =
        auth.register(email, password, displayName, timezone)

    override suspend fun confirmEmail(email: String, code: String) = auth.confirmEmail(email, code)
    override suspend fun resendConfirmation(email: String) = auth.resendEmailConfirmation(email)
    override suspend fun requestPasswordReset(email: String) = auth.requestPasswordReset(email)
    override suspend fun resetPassword(email: String, code: String, newPassword: String) =
        auth.confirmPasswordReset(email, code, newPassword)
}
