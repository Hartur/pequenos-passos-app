package app.pequenos.passos.android.data.sync

import androidx.room.withTransaction
import app.pequenos.passos.android.data.db.AppDatabase
import app.pequenos.passos.android.data.db.HabitEntity
import app.pequenos.passos.android.data.db.HabitLogEntity
import app.pequenos.passos.android.data.db.SyncIssueEntity
import app.pequenos.passos.android.data.db.SyncMetaEntity
import app.pequenos.passos.android.data.remote.ApiError
import app.pequenos.passos.android.data.remote.PushItem
import app.pequenos.passos.android.data.remote.PushResult
import app.pequenos.passos.android.data.remote.RemoteAccountState
import app.pequenos.passos.android.data.remote.SyncApi
import app.pequenos.passos.android.data.remote.SyncChange
import app.pequenos.passos.android.data.remote.SyncContract
import app.pequenos.passos.android.data.remote.SyncPage
import app.pequenos.passos.android.data.repository.HabitChangeListener
import app.pequenos.passos.android.domain.model.SyncState
import java.time.Clock
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json

/** Resultado de uma rodada de sincronização. Nenhum deles perde dados locais. */
sealed interface SyncOutcome {
    data class Completed(val sent: Int, val received: Int) : SyncOutcome

    /** A renovação da sessão foi recusada: é preciso entrar de novo; o que é local fica `PENDING`. */
    data object SessionExpired : SyncOutcome

    /** Modo sem conta ou sem sessão: não há o que sincronizar. */
    data object NoAccount : SyncOutcome

    /** Sem rede ou servidor indisponível; tentar de novo depois. */
    data class Unavailable(val cause: Throwable) : SyncOutcome
}

/**
 * Sincroniza o banco da conta: envia o que está `PENDING` e depois lê as alterações do servidor
 * (ver `docs/arquitetura/modo-conta-e-sincronizacao.md`). Uma instância por rodada; não é thread-safe.
 * Nada local é apagado sem registro: recusas, conflitos e remoções viram `sync_issue`.
 */
class SyncEngine(
    private val database: AppDatabase,
    private val api: SyncApi,
    private val clock: Clock,
    private val changes: HabitChangeListener = HabitChangeListener.None,
) {
    private val habits = database.habitDao()
    private val logs = database.habitLogDao()
    private val metaDao = database.syncMetaDao()
    private val json = Json { encodeDefaults = true; explicitNulls = false }

    /** Hábitos tocados pela leitura ou por um envio; os lembretes são reavaliados depois de gravar. */
    private val touchedHabits = linkedSetOf<UUID>()
    private var choiceRequired = false

    suspend fun run(): SyncOutcome {
        touchedHabits.clear()
        choiceRequired = false
        return try {
            var sent = 0
            var passes = 0
            do {
                val count = push()
                sent += count
                passes++
            } while (count > 0 && !choiceRequired && passes < MAX_PUSH_PASSES)
            val received = pull()
            markSynced()
            SyncOutcome.Completed(sent, received)
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiError.SessionExpired) {
            SyncOutcome.SessionExpired
        } catch (e: ApiError) {
            SyncOutcome.Unavailable(e)
        } finally {
            notifyTouched()
        }
    }

    // ---- Envio ----

    private class Outgoing(val item: PushItem, val habit: HabitEntity? = null, val log: HabitLogEntity? = null)

    /**
     * Exclusões de registros, exclusões de hábitos, hábitos (arquivamentos primeiro) e registros. As exclusões e os
     * arquivamentos vêm antes porque liberam vagas de ativos (a ordem do contrato é só recomendada). Enviar a exclusão
     * do hábito antes dos registros é seguro: registros de hábito excluído nunca são enviados (virariam `GONE`).
     */
    private suspend fun push(): Int {
        var sent = 0
        sent += send(logs.getPending().filter { it.deletedAt != null }.map { Outgoing(it.toPushItem(), log = it) })
        if (choiceRequired) return sent
        sent += send(habits.getPending().filter { it.deletedAt != null }.map { Outgoing(it.toPushItem(), habit = it) })
        if (choiceRequired) return sent
        // Arquivamentos antes dos demais: liberam vagas de ativos (a escolha da migração arquiva o hábito da conta para o
        // do aparelho, que pode ser mais antigo; enviado antes, seria recusado pelo limite).
        val upserts = habits.getPending().filter { it.deletedAt == null }.sortedBy { it.archivedAt == null }
        sent += send(upserts.map { Outgoing(it.toPushItem(), habit = it) })
        if (choiceRequired) return sent
        // Registro de hábito que o servidor ainda não aceitou (recusado ou adiado) espera: do contrário viraria GONE.
        val logItems = mutableListOf<Outgoing>()
        for (log in logs.getPending().filter { it.deletedAt == null }) {
            val habit = habits.getByIdIncludingDeleted(log.habitId)
            if (habit != null && habit.serverVersion != null && habit.deletedAt == null) {
                logItems += Outgoing(log.toPushItem(), log = log)
            }
        }
        sent += send(logItems)
        return sent
    }

    private suspend fun send(outgoing: List<Outgoing>): Int {
        var sent = 0
        for (batch in batches(outgoing)) {
            val results = api.push(batch.map { it.item })
            if (results.size != batch.size) throw ApiError.InvalidResponse(IllegalStateException("Resultados fora de ordem"))
            database.withTransaction { batch.zip(results).forEach { (item, result) -> apply(item, result) } }
            sent += batch.size
            if (choiceRequired) break
        }
        return sent
    }

    /** No máximo 200 itens e ~60 KB por lote (o corpo aceito pela API é de 64 KB). */
    private fun batches(outgoing: List<Outgoing>): List<List<Outgoing>> {
        val result = mutableListOf<List<Outgoing>>()
        var current = mutableListOf<Outgoing>()
        var bytes = 0
        for (item in outgoing) {
            val size = json.encodeToString(PushItem.serializer(), item.item).toByteArray().size
            if (current.isNotEmpty() && (current.size >= SyncContract.MAX_BATCH || bytes + size > MAX_BATCH_BYTES)) {
                result += current
                current = mutableListOf()
                bytes = 0
            }
            current += item
            bytes += size
        }
        if (current.isNotEmpty()) result += current
        return result
    }

    private suspend fun apply(outgoing: Outgoing, result: PushResult) {
        when (result.outcome) {
            SyncContract.APPLIED -> applied(outgoing, result)
            SyncContract.CONFLICT -> conflict(outgoing, result)
            SyncContract.REFUSED -> refused(outgoing, result)
            SyncContract.GONE -> gone(outgoing, result)
        }
    }

    private suspend fun applied(outgoing: Outgoing, result: PushResult) {
        val version = result.version ?: return
        outgoing.habit?.let { snapshot ->
            val row = habits.getByIdIncludingDeleted(snapshot.id) ?: return
            val unchanged = row.version == snapshot.version
            if (snapshot.deletedAt != null && unchanged) {
                habits.delete(row)
            } else if (snapshot.deletedAt != null) {
                habits.update(row.copy(serverVersion = null, syncState = SyncState.PENDING))
            } else {
                habits.update(row.copy(serverVersion = version, syncState = if (unchanged) SyncState.SYNCED else SyncState.PENDING))
                touchedHabits += row.id
            }
        }
        outgoing.log?.let { snapshot ->
            val row = logs.getByIdIncludingDeleted(snapshot.id) ?: return
            val unchanged = row.version == snapshot.version
            if (snapshot.deletedAt != null && unchanged) {
                logs.delete(row)
            } else if (snapshot.deletedAt != null) {
                // Recriado depois do envio da exclusão (registro rápido): o servidor já não o tem, é uma criação.
                logs.update(row.copy(serverVersion = null, syncState = SyncState.PENDING))
            } else {
                logs.update(row.copy(serverVersion = version, syncState = if (unchanged) SyncState.SYNCED else SyncState.PENDING))
            }
        }
    }

    /** Prevalece a cópia do servidor; a versão local fica em `sync_issue` para a pessoa decidir. */
    private suspend fun conflict(outgoing: Outgoing, result: PushResult) {
        val current = result.current
        recordIssue(outgoing, result.code ?: "VERSION_CONFLICT")
        if (current == null || current.removed) {
            markBlocked(outgoing)
            return
        }
        val now = clock.instant()
        current.habit?.let { remote ->
            val existing = habits.getByIdIncludingDeleted(UUID.fromString(remote.id))
            val entity = runCatching { remote.toEntity(existing, now) }.getOrNull() ?: return markBlocked(outgoing)
            if (existing == null) habits.insert(entity) else habits.update(entity)
            touchedHabits += entity.id
        }
        current.log?.let { remote ->
            val existing = logs.getByIdIncludingDeleted(UUID.fromString(remote.id))
            val entity = runCatching { remote.toEntity(existing, clock.zone, now) }.getOrNull() ?: return markBlocked(outgoing)
            if (habits.getById(entity.habitId) == null) return markBlocked(outgoing)
            if (existing == null) logs.insert(entity) else logs.update(entity)
        }
    }

    private suspend fun refused(outgoing: Outgoing, result: PushResult) {
        if (result.code == SyncContract.ACTIVE_HABIT_CHOICE_REQUIRED) {
            choiceRequired = true
            return
        }
        // Se a pessoa editou durante o envio, a nova versão ainda não foi tentada: continua pendente.
        val edited = outgoing.habit?.let { habits.getByIdIncludingDeleted(it.id)?.version != it.version }
            ?: outgoing.log?.let { logs.getByIdIncludingDeleted(it.id)?.version != it.version } ?: true
        if (edited) return
        recordIssue(outgoing, result.code ?: "REFUSED")
        markBlocked(outgoing)
    }

    private suspend fun gone(outgoing: Outgoing, result: PushResult) {
        val isDelete = outgoing.item.op == SyncContract.DELETE
        if (!isDelete) recordIssue(outgoing, result.code ?: result.reason ?: "HABIT_REMOVED")
        outgoing.habit?.let { snapshot ->
            habits.getByIdIncludingDeleted(snapshot.id)?.let { removeHabitLocally(it, recordOwnIssue = false) }
        }
        outgoing.log?.let { snapshot -> logs.getByIdIncludingDeleted(snapshot.id)?.let { logs.delete(it) } }
    }

    private suspend fun markBlocked(outgoing: Outgoing) {
        outgoing.habit?.let { s -> habits.getByIdIncludingDeleted(s.id)?.let { habits.update(it.copy(syncState = SyncState.BLOCKED)) } }
        outgoing.log?.let { s -> logs.getByIdIncludingDeleted(s.id)?.let { logs.update(it.copy(syncState = SyncState.BLOCKED)) } }
    }

    /** Guarda o conteúdo local mais recente da entidade (não o do início do envio). */
    private suspend fun recordIssue(outgoing: Outgoing, code: String) {
        val item = outgoing.habit?.let { habits.getByIdIncludingDeleted(it.id)?.toPushItem() }
            ?: outgoing.log?.let { logs.getByIdIncludingDeleted(it.id)?.toPushItem() }
            ?: outgoing.item
        recordIssue(item, code)
    }

    private suspend fun recordIssue(item: PushItem, code: String) {
        val id = UUID.fromString(item.id)
        metaDao.deleteIssues(id, code)
        metaDao.insertIssue(
            SyncIssueEntity(
                entityType = item.type, entityId = id, code = code,
                localJson = json.encodeToString(PushItem.serializer(), item), createdAt = clock.instant(),
            ),
        )
    }

    /**
     * Tira o hábito do aparelho (excluído ou ocultado em outro lugar). Registros e edição local ainda não enviados
     * vão antes para `sync_issue`, para a pessoa ver o que foi descartado.
     */
    private suspend fun removeHabitLocally(habit: HabitEntity, recordOwnIssue: Boolean) {
        if (recordOwnIssue && habit.deletedAt == null && habit.syncState != SyncState.SYNCED) {
            recordIssue(habit.toPushItem(), REMOVED)
        }
        for (log in logs.getByHabitIncludingDeleted(habit.id)) {
            if (log.deletedAt == null && log.syncState != SyncState.SYNCED) recordIssue(log.toPushItem(), REMOVED)
        }
        habits.delete(habit)
        touchedHabits += habit.id
    }

    // ---- Recebimento ----

    private suspend fun pull(): Int {
        var cursor = metaDao.get()?.cursor
        var resetting = false
        val seenHabits = hashSetOf<UUID>()
        val seenLogs = hashSetOf<UUID>()
        var received = 0
        while (true) {
            val page = try {
                api.pull(cursor)
            } catch (e: ApiError.Http) {
                if (e.code != SyncContract.INVALID_CURSOR || cursor == null || resetting) throw e
                null
            }
            if (page == null || page.resetRequired) {
                if (resetting) throw ApiError.InvalidResponse(IllegalStateException("Leitura completa pediu nova leitura"))
                resetting = true
                cursor = null
                database.withTransaction { putMeta { it.copy(cursor = null) } }
                continue
            }
            database.withTransaction { applyPage(page, if (resetting) seenHabits to seenLogs else null) }
            received += page.changes.size
            cursor = page.nextCursor
            if (!page.hasMore) break
        }
        if (resetting) database.withTransaction { sweep(seenHabits, seenLogs) }
        return received
    }

    private suspend fun putMeta(change: (SyncMetaEntity) -> SyncMetaEntity) {
        metaDao.put(change(metaDao.get() ?: SyncMetaEntity()))
    }

    /** Aplica as alterações e grava o marcador e o `account` na mesma transação. */
    private suspend fun applyPage(page: SyncPage, seen: Pair<MutableSet<UUID>, MutableSet<UUID>>?) {
        val now = clock.instant()
        for (change in page.changes) {
            try {
                applyChange(change, now, seen)
            } catch (e: IllegalArgumentException) {
                // Item que o aparelho não entende (valor novo no servidor): ignora só ele, sem travar a leitura.
            } catch (e: java.time.format.DateTimeParseException) {
            }
        }
        putMeta { it.withAccount(page.account).copy(cursor = page.nextCursor) }
    }

    private suspend fun applyChange(change: SyncChange, now: Instant, seen: Pair<MutableSet<UUID>, MutableSet<UUID>>?) {
        val id = UUID.fromString(change.id)
        when (change.type) {
            SyncContract.HABIT -> if (change.removed) removeHabit(id) else change.habit?.let { upsertHabit(it, now, seen?.first) }
            SyncContract.HABIT_LOG -> if (change.removed) removeLog(id) else change.log?.let { upsertLog(it, now, seen?.second) }
        }
    }

    private suspend fun removeHabit(id: UUID) {
        val local = habits.getByIdIncludingDeleted(id) ?: return
        // Criado aqui e ainda não aceito: a marca é de outra vida do mesmo identificador.
        if (local.syncState == SyncState.PENDING && local.serverVersion == null) return
        removeHabitLocally(local, recordOwnIssue = true)
    }

    private suspend fun removeLog(id: UUID) {
        val local = logs.getByIdIncludingDeleted(id) ?: return
        // Exclusão pendente aqui e remoção lá concordam: some. Edição pendente é resolvida pelo envio (GONE).
        if (local.deletedAt != null || local.syncState == SyncState.SYNCED) logs.delete(local)
    }

    private suspend fun upsertHabit(remote: app.pequenos.passos.android.data.remote.RemoteHabit, now: Instant, seen: MutableSet<UUID>?) {
        val id = UUID.fromString(remote.id)
        seen?.add(id)
        val local = habits.getByIdIncludingDeleted(id)
        if (local != null) {
            // Edição local pendente não é sobrescrita (o envio resolve); versão já conhecida é ignorada.
            if (local.syncState == SyncState.PENDING || local.syncState == SyncState.BLOCKED) return
            if ((local.serverVersion ?: -1) >= remote.version) return
        }
        val entity = remote.toEntity(local, now)
        if (local == null) habits.insert(entity) else habits.update(entity)
        touchedHabits += id
    }

    private suspend fun upsertLog(remote: app.pequenos.passos.android.data.remote.RemoteLog, now: Instant, seen: MutableSet<UUID>?) {
        val id = UUID.fromString(remote.id)
        seen?.add(id)
        val local = logs.getByIdIncludingDeleted(id)
        if (local != null) {
            if (local.syncState == SyncState.PENDING || local.syncState == SyncState.BLOCKED) return
            if ((local.serverVersion ?: -1) >= remote.version) return
        }
        val entity = remote.toEntity(local, clock.zone, now)
        // O hábito vem antes na ordem de alteração; se não está aqui (removido nesse meio tempo), o registro não entra.
        val habit = habits.getById(entity.habitId) ?: return
        if (habit.deletedAt != null) return
        if (local == null) logs.insert(entity) else logs.update(entity)
    }

    /** Depois de uma leitura completa: o que ficou `SYNCED` sem aparecer não existe mais no servidor. */
    private suspend fun sweep(seenHabits: Set<UUID>, seenLogs: Set<UUID>) {
        for (log in logs.getSynced()) if (log.id !in seenLogs) logs.delete(log)
        for (habit in habits.getSynced()) if (habit.id !in seenHabits) removeHabitLocally(habit, recordOwnIssue = false)
    }

    private suspend fun markSynced() {
        putMeta { it.copy(lastSyncAt = clock.instant()) }
    }

    private suspend fun notifyTouched() {
        val ids = touchedHabits.toList()
        touchedHabits.clear()
        for (id in ids) runCatching { changes.onHabitChanged(id) }.onFailure { if (it is CancellationException) throw it }
    }

    private fun SyncMetaEntity.withAccount(account: RemoteAccountState) = copy(
        plan = account.plan,
        activeHabitsLimit = account.limits.activeHabits,
        dailyLogsLimit = account.limits.dailyLogsPerHabit,
        activeHabitChoicePending = account.activeHabitChoicePending,
        hiddenHabitCount = account.hiddenHabitCount,
        removalAt = account.removalAt?.let { runCatching { Instant.parse(it) }.getOrNull() },
    )

    private companion object {
        const val MAX_PUSH_PASSES = 5
        const val MAX_BATCH_BYTES = 60_000
        const val REMOVED = "HABIT_REMOVED"
    }
}
