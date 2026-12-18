package app.pequenos.passos.android.data.remote

import kotlinx.serialization.Serializable

/** Dados da conta devolvidos por `GET /me` (só o que o aplicativo usa). */
@Serializable
data class AccountProfile(val id: String, val email: String, val displayName: String? = null, val timezone: String? = null)

@Serializable
internal data class DeleteAccountBody(val password: String)

/** Chamadas autenticadas da conta. Falhas viram [ApiError]. */
class AccountApi(private val client: ApiClient) {
    suspend fun me(): AccountProfile = client.get("me")

    /** `GET /me` com um token ainda não guardado na sessão. */
    suspend fun meWith(accessToken: String): AccountProfile = client.getWithToken("me", accessToken)

    /** `DELETE /me`: exclui a conta e todos os dados no servidor. Senha errada resulta em `INVALID_CREDENTIALS`. */
    suspend fun deleteAccount(password: String) = client.deleteNoContent("me", DeleteAccountBody(password))
}
