package app.pequenos.passos.android.ui.more

import app.pequenos.passos.android.data.db.AppDatabase
import app.pequenos.passos.android.data.db.SyncIssueEntity
import app.pequenos.passos.android.data.remote.PushItem
import app.pequenos.passos.android.data.remote.SyncContract
import app.pequenos.passos.android.data.session.AccountExit
import app.pequenos.passos.android.data.sync.SyncOutcome
import app.pequenos.passos.android.data.sync.SyncStatus
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

/** O que aconteceu com um item que não pôde ser sincronizado como a pessoa o deixou. */
enum class IssueKind {
    /** Alterado em outro lugar: prevaleceu a cópia da conta e a versão do aparelho ficou guardada. */
    CONFLICT,

    /** O plano da conta não comportou o item; ele segue só neste aparelho. */
    LIMIT,

    /** O hábito foi removido, arquivado ou ocultado em outro lugar. */
    REMOVED,
    OTHER,
}

/** Pendência da sincronização pronta para a tela (o texto vem de [IssueKind] e dos dados do item). */
data class SyncIssue(
    val id: Long,
    val kind: IssueKind,
    val isHabit: Boolean,
    /** Nome do hábito ou data do registro (nulo se o conteúdo guardado não pôde ser lido). */
    val habitName: String?,
    val logDate: LocalDate?,
    val createdAt: Instant,
)

/** Tudo de que Mais precisa no modo conta, atrás de uma interface para testar os ViewModels sem banco nem rede. */
interface AccountMoreGateway {
    val status: Flow<SyncStatus>
    val lastSyncAt: Flow<Instant?>

    /** Alterações locais que a conta ainda não tem, pendentes ou recusadas (as que seriam descartadas ao sair). */
    val unsyncedCount: Flow<Int>
    val issues: Flow<List<SyncIssue>>

    suspend fun syncNow(): SyncOutcome
    suspend fun dismissIssue(id: Long)
    suspend fun signOut()

    /** Falhas chegam como `ApiError`; só com sucesso a limpeza local acontece. */
    suspend fun deleteAccount(password: String)
}

class AppAccountMoreGateway(
    private val database: AppDatabase,
    override val status: Flow<SyncStatus>,
    private val sync: suspend () -> SyncOutcome,
    private val exit: AccountExit,
) : AccountMoreGateway {
    override val lastSyncAt = database.syncMetaDao().observe().map { it?.lastSyncAt }
    override val unsyncedCount = combine(database.habitDao().observeUnsyncedCount(), database.habitLogDao().observeUnsyncedCount()) { h, l -> h + l }
    override val issues = database.syncMetaDao().observeIssues().map { list -> list.map(::toIssue) }

    override suspend fun syncNow() = sync()
    override suspend fun dismissIssue(id: Long) = database.syncMetaDao().deleteIssue(id)
    override suspend fun signOut() = exit.signOut()
    override suspend fun deleteAccount(password: String) = exit.deleteAccount(password)

    private companion object {
        val json = Json { ignoreUnknownKeys = true }

        fun toIssue(entity: SyncIssueEntity): SyncIssue {
            val item = runCatching { json.decodeFromString(PushItem.serializer(), entity.localJson) }.getOrNull()
            return SyncIssue(
                id = entity.id, kind = kindOf(entity.code), isHabit = entity.entityType == SyncContract.HABIT,
                habitName = item?.habit?.name,
                logDate = item?.log?.date?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                createdAt = entity.createdAt,
            )
        }

        fun kindOf(code: String): IssueKind = when (code) {
            "VERSION_CONFLICT" -> IssueKind.CONFLICT
            "PLAN_LIMIT_ACTIVE_HABITS", "PLAN_LIMIT_DAILY_LOGS" -> IssueKind.LIMIT
            "HABIT_REMOVED", "HABIT_NOT_FOUND", "HABIT_ARCHIVED", "DELETED", "HIDDEN" -> IssueKind.REMOVED
            else -> IssueKind.OTHER
        }
    }
}
