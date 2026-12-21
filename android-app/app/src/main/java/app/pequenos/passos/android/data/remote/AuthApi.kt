package app.pequenos.passos.android.data.remote

import app.pequenos.passos.android.data.session.SessionStore
import app.pequenos.passos.android.data.session.Tokens

/** Chamadas de autenticação (rotas de autenticação). Falhas viram [ApiError]. */
class AuthApi(private val client: ApiClient, private val sessionStore: SessionStore) {

    /**
     * Cria a conta pendente de confirmação; não abre sessão. Só deve ser chamada depois de a pessoa aceitar os termos:
     * envia a versão vigente ([TermsOfUse.VERSION]), que a API registra.
     */
    suspend fun register(email: String, password: String, displayName: String? = null, timezone: String? = null) {
        client.postNoContent("auth/register", RegisterBody(email, password, displayName, timezone, TermsOfUse.VERSION))
    }

    /** Entra e guarda a sessão cifrada. Conta não confirmada resulta em `EMAIL_NOT_CONFIRMED`. */
    suspend fun login(email: String, password: String) {
        val session: SessionResponse = client.post("auth/login", LoginBody(email, password))
        sessionStore.signIn(Tokens(session.accessToken, requireNotNull(session.refreshToken) { "Resposta sem refreshToken" }))
    }

    /** Entra sem guardar a sessão: quem chama confere de quem são os tokens antes de [SessionStore.signIn]. */
    suspend fun requestTokens(email: String, password: String): Tokens {
        val session: SessionResponse = client.post("auth/login", LoginBody(email, password))
        return Tokens(session.accessToken, requireNotNull(session.refreshToken) { "Resposta sem refreshToken" })
    }

    /** Revoga no servidor um refresh que não vai ser usado; falhas são ignoradas (o refresh expira sozinho). */
    suspend fun revoke(tokens: Tokens) {
        try {
            client.postNoContent("auth/logout", RefreshBody(tokens.refreshToken))
        } catch (_: ApiError) {
        }
    }

    /**
     * Revoga o refresh no servidor (se houver rede) e apaga a sessão local de qualquer forma.
     * Devolve `false` se a revogação não pôde ser feita.
     */
    suspend fun logout(): Boolean {
        val refreshToken = sessionStore.current()?.refreshToken
        var revoked = refreshToken == null
        if (refreshToken != null) {
            revoked = try {
                client.postNoContent("auth/logout", RefreshBody(refreshToken))
                true
            } catch (_: ApiError) {
                false
            }
        }
        sessionStore.clear()
        return revoked
    }

    suspend fun confirmEmail(email: String, code: String) {
        client.postNoContent("auth/email-confirmations/confirm", CodeBody(email, code))
    }

    suspend fun resendEmailConfirmation(email: String) {
        client.postNoContent("auth/email-confirmations", EmailBody(email))
    }

    suspend fun requestPasswordReset(email: String) {
        client.postNoContent("auth/password-resets", EmailBody(email))
    }

    suspend fun confirmPasswordReset(email: String, code: String, newPassword: String) {
        client.postNoContent("auth/password-resets/confirm", PasswordResetBody(email, code, newPassword))
    }
}
