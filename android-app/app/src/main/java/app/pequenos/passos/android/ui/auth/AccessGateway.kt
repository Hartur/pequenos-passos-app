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

/** Entrar com a sessão expirada usando o e-mail de outra conta: nada é guardado e a conta do aparelho continua a mesma. */
class DifferentAccountException : Exception("Outra conta")

class ApiAccessGateway(
    private val auth: AuthApi,
    private val account: AccountApi,
    private val session: SessionStore,
    private val localData: LocalDataProbe = LocalDataProbe.None,
    /**
     * Chamado antes de ligar a conta quando há dados a oferecer. A troca de banco refaz a navegação (e a tela de
     * entrar), então o aviso não pode depender da tela: ele precisa estar marcado antes da troca.
     */
    private val onMigrationOffered: () -> Unit = {},
) : AccessGateway {

    override suspend fun signIn(email: String, password: String): SignInOutcome {
        // Com conta já ligada ao aparelho (sessão expirada), só a mesma conta pode entrar e nada é perguntado.
        val boundAccount = session.accountId.value
        if (boundAccount != null) {
            signInToBoundAccount(email, password, boundAccount)
            return SignInOutcome.DONE
        }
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
        val offer = try { localData.hasLocalData() } catch (_: Exception) { false }
        if (offer) onMigrationOffered()
        session.bindAccount(profile.id)
        return if (offer) SignInOutcome.OFFER_MIGRATION else SignInOutcome.DONE
    }

    /**
     * Entrar de novo depois de a sessão expirar: o aparelho já guarda os dados de uma conta, e só ela pode usá-los.
     * Os tokens novos só são guardados depois de conferir de quem são; do contrário, a sincronização, que começa
     * assim que há sessão, enviaria as alterações desta conta para outra.
     */
    private suspend fun signInToBoundAccount(email: String, password: String, boundAccount: String) {
        val tokens = auth.requestTokens(email, password)
        val profile = try {
            account.meWith(tokens.accessToken)
        } catch (e: ApiError) {
            auth.revoke(tokens)
            throw e
        }
        if (profile.id != boundAccount) {
            auth.revoke(tokens)
            throw DifferentAccountException()
        }
        session.signIn(tokens)
    }

    override suspend fun register(email: String, password: String, displayName: String, timezone: String) =
        auth.register(email, password, displayName, timezone)

    override suspend fun confirmEmail(email: String, code: String) = auth.confirmEmail(email, code)
    override suspend fun resendConfirmation(email: String) = auth.resendEmailConfirmation(email)
    override suspend fun requestPasswordReset(email: String) = auth.requestPasswordReset(email)
    override suspend fun resetPassword(email: String, code: String, newPassword: String) =
        auth.confirmPasswordReset(email, code, newPassword)
}
