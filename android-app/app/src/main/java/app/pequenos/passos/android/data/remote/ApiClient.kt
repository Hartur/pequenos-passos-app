package app.pequenos.passos.android.data.remote

import app.pequenos.passos.android.data.session.SessionState
import app.pequenos.passos.android.data.session.SessionStore
import app.pequenos.passos.android.data.session.TokenRefresher
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/**
 * Cliente HTTP pequeno da API. Chamadas autenticadas levam o access token e, ao receber 401,
 * renovam a sessão uma vez e repetem. Nada de requisição ou resposta é registrado em log.
 */
class ApiClient(
    baseUrl: HttpUrl,
    private val sessionStore: SessionStore,
    base: OkHttpClient = OkHttpClient(),
) {
    @PublishedApi internal val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false }
    private val baseUrl = baseUrl

    private val plainClient = base.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()

    private val authedClient = plainClient.newBuilder()
        .addInterceptor { chain ->
            val request = chain.request()
            val token = sessionStore.current()?.accessToken
            chain.proceed(
                if (request.tag(Authenticated::class.java) != null && token != null) {
                    request.newBuilder().header("Authorization", "Bearer $token").build()
                } else {
                    request
                },
            )
        }
        .authenticator(TokenRefresher(sessionStore, plainClient, url("auth/refresh"), json))
        .build()

    internal object Authenticated

    private fun url(path: String): HttpUrl = baseUrl.resolve(path) ?: error("Caminho inválido: $path")

    suspend inline fun <reified R> get(path: String, authenticated: Boolean = true): R =
        decode(call("GET", path, null, authenticated))

    /** `GET` autenticado com um token explícito, sem renovação nem uso da sessão guardada (confere de quem é um token novo). */
    suspend inline fun <reified R> getWithToken(path: String, accessToken: String): R =
        decode(call("GET", path, null, authenticated = false, bearer = accessToken))

    suspend inline fun <reified B, reified R> post(path: String, body: B, authenticated: Boolean = false): R =
        decode(call("POST", path, json.encodeToString(serializer<B>(), body), authenticated))

    suspend inline fun <reified B> postNoContent(path: String, body: B, authenticated: Boolean = false) {
        call("POST", path, json.encodeToString(serializer<B>(), body), authenticated)
    }

    /** `DELETE` autenticado com corpo (a exclusão da conta pede a senha). */
    suspend inline fun <reified B> deleteNoContent(path: String, body: B) {
        call("DELETE", path, json.encodeToString(serializer<B>(), body), authenticated = true)
    }

    /**
     * `GET` autenticado de um arquivo, gravado em partes no destino de [open] (aberto só depois de a API aceitar o
     * pedido, para uma recusa não deixar um arquivo vazio). Falha de leitura vira [ApiError.Network]; falha do
     * destino, [SinkException]. Devolve os bytes gravados.
     */
    suspend fun download(path: String, open: () -> OutputStream?): Long {
        val request = Request.Builder().url(url(path)).header("Accept", "*/*").get()
            .tag(Authenticated::class.java, Authenticated).build()
        val response = enqueue(authedClient.newCall(request))
        response.use {
            if (!it.isSuccessful) {
                val text = try {
                    it.body?.string().orEmpty()
                } catch (e: IOException) {
                    throw ApiError.Network(e)
                }
                throw toError(it.code, text)
            }
            val source = it.body?.source() ?: throw ApiError.InvalidResponse(IOException("Resposta sem corpo"))
            return withContext(Dispatchers.IO) {
                val sink = try {
                    open() ?: throw IOException("Destino indisponível")
                } catch (e: IOException) {
                    throw SinkException(e)
                } catch (e: SecurityException) {
                    throw SinkException(e)
                }
                sink.use { out ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    var total = 0L
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = try {
                            source.read(buffer)
                        } catch (e: IOException) {
                            throw ApiError.Network(e)
                        }
                        if (read < 0) break
                        try {
                            out.write(buffer, 0, read)
                        } catch (e: IOException) {
                            throw SinkException(e)
                        }
                        total += read
                    }
                    try {
                        out.flush()
                    } catch (e: IOException) {
                        throw SinkException(e)
                    }
                    total
                }
            }
        }
    }

    @PublishedApi
    internal inline fun <reified R> decode(text: String): R = try {
        json.decodeFromString(serializer<R>(), text)
    } catch (e: SerializationException) {
        throw ApiError.InvalidResponse(e)
    } catch (e: IllegalArgumentException) {
        throw ApiError.InvalidResponse(e)
    }

    /** Executa a chamada e devolve o corpo de uma resposta 2xx; lança [ApiError] nos demais casos. */
    @PublishedApi
    internal suspend fun call(method: String, path: String, jsonBody: String?, authenticated: Boolean, bearer: String? = null): String {
        val builder = Request.Builder().url(url(path)).header("Accept", "application/json")
        if (authenticated) builder.tag(Authenticated::class.java, Authenticated)
        if (bearer != null) builder.header("Authorization", "Bearer $bearer")
        builder.method(method, jsonBody?.toRequestBody(JSON_MEDIA_TYPE))
        val response = enqueue((if (authenticated) authedClient else plainClient).newCall(builder.build()))
        response.use {
            val text = try {
                // A leitura do corpo bloqueia na rede; a continuação da chamada retoma na thread principal.
                withContext(Dispatchers.IO) { it.body?.string().orEmpty() }
            } catch (e: IOException) {
                throw ApiError.Network(e)
            }
            if (it.isSuccessful) return text
            throw toError(it.code, text)
        }
    }

    private fun toError(status: Int, text: String): ApiError {
        if (status == 401 && sessionStore.state.value == SessionState.Expired) return ApiError.SessionExpired()
        val problem = runCatching { json.decodeFromString(ProblemDetails.serializer(), text) }.getOrNull()
        return ApiError.Http(status, problem?.code, problem?.detail)
    }

    private suspend fun enqueue(call: Call): Response = suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                continuation.resumeWithException(ApiError.Network(e))
            }

            override fun onResponse(call: Call, response: Response) {
                continuation.resume(response)
            }
        })
    }

    private companion object {
        val JSON_MEDIA_TYPE = "application/json".toMediaType()
        const val BUFFER_SIZE = 16 * 1024
    }
}
