package app.pequenos.passos.android.data.session

import app.pequenos.passos.android.data.remote.ApiClient
import app.pequenos.passos.android.data.remote.RefreshBody
import app.pequenos.passos.android.data.remote.SessionResponse
import java.io.IOException
import okhttp3.Authenticator
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.Route

/**
 * Renova o access token ao receber 401, uma vez por requisição e uma renovação por vez
 * (o refresh é rotativo: dois ao mesmo tempo invalidariam um ao outro).
 * Refresh recusado (4xx) marca a sessão como expirada; falha de rede ou 5xx não apaga nada.
 */
internal class TokenRefresher(
    private val store: SessionStore,
    private val plainClient: OkHttpClient,
    private val refreshUrl: okhttp3.HttpUrl,
    private val json: kotlinx.serialization.json.Json,
) : Authenticator {
    private val lock = Any()

    override fun authenticate(route: Route?, response: Response): Request? {
        if (response.request.tag(ApiClient.Authenticated::class.java) == null) return null
        if (response.priorResponse != null) return null
        val usedToken = response.request.header("Authorization")?.removePrefix("Bearer ")
        val fresh = synchronized(lock) {
            val current = store.current() ?: return null
            if (current.accessToken != usedToken) current.accessToken else refresh(current)
        } ?: return null
        return response.request.newBuilder().header("Authorization", "Bearer $fresh").build()
    }

    private fun refresh(current: Tokens): String? {
        val body = json.encodeToString(RefreshBody.serializer(), RefreshBody(current.refreshToken))
        val request = Request.Builder().url(refreshUrl)
            .post(body.toRequestBody("application/json".toMediaType())).build()
        try {
            plainClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val session = json.decodeFromString(SessionResponse.serializer(), response.body!!.string())
                    val tokens = Tokens(session.accessToken, session.refreshToken ?: current.refreshToken)
                    store.signIn(tokens)
                    return tokens.accessToken
                }
                if (response.code in 400..499) store.markExpired()
                return null
            }
        } catch (_: IOException) {
            return null
        } catch (_: kotlinx.serialization.SerializationException) {
            return null
        }
    }
}
