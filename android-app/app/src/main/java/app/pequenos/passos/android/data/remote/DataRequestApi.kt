package app.pequenos.passos.android.data.remote

import java.io.OutputStream
import kotlinx.serialization.Serializable

/** Solicitação de dados pela LGPD. [status] fica como texto para um valor novo do servidor não derrubar a leitura. */
@Serializable
data class DataRequestDto(val id: String, val status: String, val createdAt: String? = null, val expiresAt: String? = null)

/** Solicitação dos dados da conta (`/me/data-requests`). Falhas viram [ApiError]; o arquivo é um ZIP de planilhas CSV. */
class DataRequestApi(private val client: ApiClient) {
    /** `429 DATA_EXPORT_RATE_LIMITED` se já houve um pedido nas últimas 24 horas (os que falharam não contam). */
    suspend fun request(): DataRequestDto = client.post("me/data-requests", EmptyBody(), authenticated = true)

    suspend fun status(id: String): DataRequestDto = client.get("me/data-requests/$id")

    /** Grava o arquivo no destino de [open]; devolve os bytes gravados. */
    suspend fun download(id: String, open: () -> OutputStream?): Long = client.download("me/data-requests/$id/download", open)
}
