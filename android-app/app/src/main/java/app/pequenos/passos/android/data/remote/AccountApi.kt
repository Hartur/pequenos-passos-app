package app.pequenos.passos.android.data.remote

import kotlinx.serialization.Serializable

/** Dados da conta devolvidos por `GET /me` (só o que o aplicativo usa). */
@Serializable
data class AccountProfile(val id: String, val email: String, val displayName: String? = null, val timezone: String? = null)

/** Chamadas autenticadas da conta. Falhas viram [ApiError]. */
class AccountApi(private val client: ApiClient) {
    suspend fun me(): AccountProfile = client.get("me")
}
