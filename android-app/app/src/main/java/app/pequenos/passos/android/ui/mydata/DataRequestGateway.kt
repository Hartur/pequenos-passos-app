package app.pequenos.passos.android.ui.mydata

import app.pequenos.passos.android.data.privacy.DataRequestStore
import app.pequenos.passos.android.data.privacy.StoredDataRequest
import app.pequenos.passos.android.data.remote.DataRequestApi
import app.pequenos.passos.android.data.remote.DataRequestDto
import java.io.OutputStream
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class DataRequestStatus { PENDING, READY, FAILED }

/** Solicitação como a tela a mostra. [expiresAt] é o fim do prazo para baixar o arquivo. */
data class DataRequestInfo(val id: String, val status: DataRequestStatus, val expiresAt: Instant?)

/** O que a tela "Meus dados" precisa, atrás de uma interface para testar o ViewModel sem rede nem arquivos. */
interface DataRequestGateway {
    /** Última solicitação guardada no aparelho, se houver. */
    suspend fun stored(): DataRequestInfo?

    /** Falhas chegam como `ApiError`. */
    suspend fun request(): DataRequestInfo
    suspend fun status(id: String): DataRequestInfo

    /** Grava o arquivo no destino de [open]; falha do destino chega como `SinkException`. */
    suspend fun download(id: String, open: () -> OutputStream?)

    /** Esquece a solicitação guardada (expirada ou inexistente). */
    suspend fun forget()

    /** Guarda o estado, por exemplo depois de saber que o preparo falhou. */
    suspend fun remember(info: DataRequestInfo)
}

class AppDataRequestGateway(private val api: DataRequestApi, private val store: DataRequestStore) : DataRequestGateway {
    override suspend fun stored(): DataRequestInfo? = withContext(Dispatchers.IO) { store.load() }?.let { toInfo(it.id, it.status, it.expiresAt) }

    override suspend fun request(): DataRequestInfo = api.request().remembered()

    override suspend fun status(id: String): DataRequestInfo = api.status(id).remembered()

    override suspend fun download(id: String, open: () -> OutputStream?) {
        api.download(id, open)
    }

    override suspend fun forget() = withContext(Dispatchers.IO) { store.clear() }

    override suspend fun remember(info: DataRequestInfo) = withContext(Dispatchers.IO) {
        store.save(StoredDataRequest(info.id, info.status.name, info.expiresAt?.toString()))
    }

    private suspend fun DataRequestDto.remembered(): DataRequestInfo = toInfo(id, status, expiresAt).also { remember(it) }

    private fun toInfo(id: String, status: String, expiresAt: String?) = DataRequestInfo(
        id = id,
        // Um estado novo do servidor é tratado como "em preparação": a consulta seguinte esclarece.
        status = DataRequestStatus.entries.firstOrNull { it.name == status } ?: DataRequestStatus.PENDING,
        expiresAt = expiresAt?.let { runCatching { Instant.parse(it) }.getOrNull() },
    )
}
