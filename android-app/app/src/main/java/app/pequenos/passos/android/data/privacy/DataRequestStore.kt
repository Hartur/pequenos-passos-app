package app.pequenos.passos.android.data.privacy

import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Solicitação de dados guardada no aparelho (a API não lista as anteriores). */
@Serializable
data class StoredDataRequest(val id: String, val status: String, val expiresAt: String? = null)

/** Guarda a última solicitação de dados da conta, para o pedido não se perder ao fechar o aplicativo. */
interface DataRequestStore {
    fun load(): StoredDataRequest?
    fun save(request: StoredDataRequest)
    fun clear()
}

/**
 * Um arquivo por conta, fora do banco e do backup do sistema. Guarda só o identificador, o estado e a validade
 * (nada dos dados pessoais): sem a sessão da conta, o identificador não serve para baixar nada.
 */
class FileDataRequestStore(private val file: File) : DataRequestStore {
    private val json = Json { ignoreUnknownKeys = true }

    override fun load(): StoredDataRequest? =
        runCatching { json.decodeFromString(StoredDataRequest.serializer(), file.readText()) }.getOrNull()

    override fun save(request: StoredDataRequest) {
        file.parentFile?.mkdirs()
        val temporary = File(file.parentFile, file.name + ".tmp")
        temporary.writeText(json.encodeToString(StoredDataRequest.serializer(), request))
        if (!temporary.renameTo(file)) {
            file.writeText(temporary.readText())
            temporary.delete()
        }
    }

    override fun clear() {
        file.delete()
        File(file.parentFile, file.name + ".tmp").delete()
    }

    companion object {
        fun forAccount(directory: File, accountId: String) = FileDataRequestStore(File(directory, "data-request-$accountId.json"))
    }
}
