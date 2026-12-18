package app.pequenos.passos.android.data.remote

import java.net.URLEncoder

/** Chamadas de `/sync/changes`. Falhas viram [ApiError]. */
class SyncApi(private val client: ApiClient) {

    /** Uma página do recebimento; [cursor] nulo lê desde o início. */
    suspend fun pull(cursor: String?, limit: Int = PULL_LIMIT): SyncPage {
        val query = buildString {
            append("sync/changes?limit=").append(limit)
            if (cursor != null) append("&cursor=").append(URLEncoder.encode(cursor, "UTF-8"))
        }
        return client.get(query)
    }

    /** Um lote de até [SyncContract.MAX_BATCH] itens; devolve um resultado por item, na mesma ordem. */
    suspend fun push(items: List<PushItem>): List<PushResult> {
        require(items.size in 1..SyncContract.MAX_BATCH) { "Lote fora de 1..${SyncContract.MAX_BATCH}" }
        val response: PushResponse = client.post("sync/changes", PushRequest(items), authenticated = true)
        return response.results
    }

    companion object {
        const val PULL_LIMIT = 200
    }
}
