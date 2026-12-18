package app.pequenos.passos.android.data.migration

import androidx.room.withTransaction
import app.pequenos.passos.android.data.db.AppDatabase
import app.pequenos.passos.android.data.db.HabitEntity
import app.pequenos.passos.android.data.db.HabitLogEntity
import app.pequenos.passos.android.data.repository.HabitChangeListener
import app.pequenos.passos.android.domain.model.PlanLimits
import app.pequenos.passos.android.domain.model.PlanLimitsProvider
import app.pequenos.passos.android.domain.model.SyncState
import java.time.Clock
import java.util.UUID

/** Qual hábito fica ativo quando o plano da conta não comporta o do aparelho e o da conta. */
enum class ActiveChoice { LOCAL, ACCOUNT }

/** O que a migração faz com os hábitos ativos, dado o limite do plano (regra pura; a API decide no fim). */
data class MigrationResolution(
    /** Hábitos do aparelho que entram arquivados porque o limite não comporta. */
    val localToArchive: Set<UUID>,
    /** Hábitos da conta arquivados para dar lugar ao do aparelho (só quando a pessoa escolheu o do aparelho). */
    val accountToArchive: Set<UUID>,
)

object MigrationRules {
    /**
     * A escolha só é pedida no caso do plano gratuito: 1 hábito ativo no aparelho, 1 na conta e limite de 1.
     * Em qualquer outro excesso não há escolha: os hábitos do aparelho que não cabem entram arquivados.
     */
    fun needsChoice(localActive: List<HabitEntity>, accountActive: List<HabitEntity>, limits: PlanLimits): Boolean =
        localActive.size == 1 && accountActive.size == 1 && limits.activeHabits == 1

    fun resolve(
        localActive: List<HabitEntity>,
        accountActive: List<HabitEntity>,
        limits: PlanLimits,
        choice: ActiveChoice?,
    ): MigrationResolution {
        val free = (limits.activeHabits - accountActive.size).coerceAtLeast(0)
        if (localActive.size <= free) return MigrationResolution(emptySet(), emptySet())
        if (needsChoice(localActive, accountActive, limits) && choice == ActiveChoice.LOCAL) {
            return MigrationResolution(emptySet(), accountActive.map { it.id }.toSet())
        }
        val keep = localActive.sortedWith(compareBy({ it.createdAt }, { it.id })).take(free).map { it.id }.toSet()
        return MigrationResolution(localActive.map { it.id }.filter { it !in keep }.toSet(), emptySet())
    }
}

/** O que há para levar do aparelho para a conta. */
data class MigrationOffer(
    val habitCount: Int,
    val logCount: Int,
    val localActive: HabitEntity?,
    val accountActive: HabitEntity?,
    /** A pessoa precisa escolher qual hábito fica ativo. */
    val needsChoice: Boolean,
)

sealed interface MigrationResult {
    data class Migrated(val habits: Int, val logs: Int, val archivedLocal: Int, val archivedAccount: Int) : MigrationResult
    /** Nada a levar. */
    data object NothingToMigrate : MigrationResult
}

/**
 * Leva os hábitos e registros do banco sem conta ([local]) para o banco da conta ([account]) como `PENDING`; a
 * sincronização os envia e a API decide os limites (recusas viram pendências, nada é descartado).
 * Mantém UUIDs, `declaredAt`, fuso e origem. A cópia roda numa transação do banco da conta; só depois dela o banco
 * sem conta é esvaziado. Se o aplicativo fechar entre as duas, o banco sem conta ainda tem os dados e a repetição
 * não duplica (itens já presentes na conta são ignorados).
 */
class LocalDataMigrator(
    private val local: AppDatabase,
    private val account: AppDatabase,
    private val limits: PlanLimitsProvider,
    private val clock: Clock,
    private val changes: HabitChangeListener = HabitChangeListener.None,
) {
    /** Barato: há alguma coisa no banco sem conta? */
    suspend fun hasLocalData(): Boolean = local.habitDao().getAll().isNotEmpty()

    /** Itens do aparelho que ainda não estão na conta. Vazio quando a conta já tem tudo (cópia anterior interrompida). */
    private class Pending(val habits: List<HabitEntity>, val logs: List<HabitLogEntity>)

    private suspend fun pending(): Pending {
        val habitsHere = local.habitDao().getAll()
        val newHabits = habitsHere.filter { account.habitDao().getByIdIncludingDeleted(it.id) == null }
        val newLogs = habitsHere.flatMap { local.habitLogDao().getByHabitIncludingDeleted(it.id) }
            .filter { account.habitLogDao().getByIdIncludingDeleted(it.id) == null }
        return Pending(newHabits, newLogs)
    }

    /**
     * Calcula a oferta. Se a conta já tem tudo o que há no aparelho (cópia anterior que parou antes de esvaziar o
     * banco sem conta), conclui a limpeza e devolve `null`.
     */
    suspend fun inspect(): MigrationOffer? {
        val pending = pending()
        if (pending.habits.isEmpty() && pending.logs.isEmpty()) {
            if (hasLocalData()) clearLocal(local.habitDao().getAll().map { it.id })
            return null
        }
        val plan = limits.current()
        val localActive = pending.habits.filter { it.archivedAt == null }
        val accountActive = account.habitDao().getAll().filter { it.archivedAt == null }
        return MigrationOffer(
            habitCount = pending.habits.size,
            logCount = pending.logs.size,
            localActive = localActive.firstOrNull(),
            accountActive = accountActive.firstOrNull(),
            needsChoice = MigrationRules.needsChoice(localActive, accountActive, plan),
        )
    }

    suspend fun migrate(choice: ActiveChoice?): MigrationResult {
        val pending = pending()
        if (pending.habits.isEmpty() && pending.logs.isEmpty()) {
            clearLocal(local.habitDao().getAll().map { it.id })
            return MigrationResult.NothingToMigrate
        }
        val plan = limits.current()
        val now = clock.instant()
        val resolution = account.withTransaction {
            val accountActive = account.habitDao().getAll().filter { it.archivedAt == null }
            val localActive = pending.habits.filter { it.archivedAt == null }
            val resolved = MigrationRules.resolve(localActive, accountActive, plan, choice)
            accountActive.filter { it.id in resolved.accountToArchive }.forEach {
                account.habitDao().update(
                    it.copy(archivedAt = now, updatedAt = now, version = it.version + 1, syncState = SyncState.PENDING),
                )
            }
            pending.habits.forEach { habit ->
                val archive = habit.id in resolved.localToArchive
                account.habitDao().insert(
                    habit.copy(
                        archivedAt = if (archive) now else habit.archivedAt,
                        updatedAt = if (archive) now else habit.updatedAt,
                        version = 1, serverVersion = null, syncState = SyncState.PENDING, deletedAt = null,
                    ),
                )
            }
            pending.logs.forEach { log ->
                account.habitLogDao().insert(log.copy(version = 1, serverVersion = null, syncState = SyncState.PENDING, deletedAt = null))
            }
            resolved
        }
        // A cópia está gravada na conta: só agora o banco sem conta é esvaziado.
        clearLocal(local.habitDao().getAll().map { it.id })
        // Lembretes: os identificadores são os mesmos, então o agendador (que lê o banco ativo) mantém ou cancela.
        (pending.habits.map { it.id } + resolution.accountToArchive).forEach { changes.onHabitChanged(it) }
        return MigrationResult.Migrated(
            habits = pending.habits.size, logs = pending.logs.size,
            archivedLocal = resolution.localToArchive.size, archivedAccount = resolution.accountToArchive.size,
        )
    }

    /** Exclui os hábitos do banco sem conta (os registros saem em cascata). */
    private suspend fun clearLocal(ids: List<UUID>) = local.withTransaction {
        ids.forEach { id -> local.habitDao().getById(id)?.let { local.habitDao().delete(it) } }
    }
}
