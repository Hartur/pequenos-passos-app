package app.pequenos.passos.android.data.repository

import androidx.room.withTransaction
import app.pequenos.passos.android.data.db.AppDatabase
import app.pequenos.passos.android.data.db.HabitLogEntity
import app.pequenos.passos.android.data.db.toDomain
import app.pequenos.passos.android.domain.model.HabitLog
import app.pequenos.passos.android.domain.model.LogDraft
import app.pequenos.passos.android.domain.model.LogResult
import app.pequenos.passos.android.domain.model.PlanLimits
import app.pequenos.passos.android.domain.model.PlanLimitsProvider
import app.pequenos.passos.android.domain.model.SyncState
import app.pequenos.passos.android.domain.rules.TodayItem
import app.pequenos.passos.android.domain.rules.TodayRules
import app.pequenos.passos.android.domain.rules.Validation
import app.pequenos.passos.android.domain.rules.normalized
import app.pequenos.passos.android.DeviceClock
import java.time.Clock
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

/**
 * Registros no Room. A criação confere o limite diário e grava na mesma transação, então dois toques
 * seguidos (ou a notificação e a tela ao mesmo tempo) nunca criam dois registros no mesmo dia sem conta.
 */
class HabitLogRepository(
    private val database: AppDatabase,
    private val limits: PlanLimitsProvider = PlanLimits.FREE_NO_ACCOUNT,
    private val clock: Clock = DeviceClock,
    /** No banco da conta, gravações ficam `PENDING` e exclusões viram marca; sem conta, `LOCAL_ONLY` e exclusão física. */
    private val accountMode: Boolean = false,
    /** Chamado depois de cada gravação no modo conta, para agendar o envio; nunca bloqueia nem falha a gravação. */
    private val onLocalWrite: () -> Unit = {},
) {
    private val pendingOrLocal = if (accountMode) SyncState.PENDING else SyncState.LOCAL_ONLY

    private val habits = database.habitDao()
    private val logs = database.habitLogDao()

    /** Hábitos programados para [date], cada um com os registros do dia (mais antigo primeiro). */
    fun observeToday(date: LocalDate): Flow<List<TodayItem>> =
        combine(habits.observeAll(), logs.observeByDate(date)) { habitList, logList ->
            TodayRules.itemsFor(date, habitList.map { it.toDomain() }, logList.map { it.toDomain() })
        }

    fun observeBetween(from: LocalDate, to: LocalDate): Flow<List<HabitLog>> =
        logs.observeBetween(from, to).map { list -> list.map { it.toDomain() } }

    /** Registros do hábito no dia, do mais antigo para o mais novo. */
    suspend fun logsOn(habitId: UUID, date: LocalDate): List<HabitLog> =
        logs.getForDay(habitId, date).map { it.toDomain() }

    /** Histórico do hábito (inclusive arquivado), do dia mais recente para o mais antigo. */
    fun observeHistory(habitId: UUID): Flow<List<HabitLog>> =
        logs.observeByHabit(habitId).map { list -> list.map { it.toDomain() } }

    /**
     * Cria o registro [logId] ou, se ele já existir, corrige/complementa (sem consumir o limite e mantendo
     * `declaredAt`). Repetir a mesma chamada é idempotente. Mudar a data de um registro confere o limite do
     * novo dia, sem contar o próprio registro.
     */
    suspend fun upsert(habitId: UUID, logId: UUID, draft: LogDraft): LogResult =
        upsert0(habitId, logId, draft).also { if (it is LogResult.Saved) signalWrite() }

    private suspend fun upsert0(habitId: UUID, logId: UUID, draft: LogDraft): LogResult {
        val zone = clock.zone
        val errors = Validation.log(draft, zone, clock.instant())
        if (errors.isNotEmpty()) return LogResult.Invalid(errors)
        return database.withTransaction {
            val plan = limits.current()
            val habit = habits.getById(habitId) ?: return@withTransaction LogResult.HabitNotFound
            val stored = logs.getByIdIncludingDeleted(logId)
            // Exclusão pendente: o mesmo id (registro rápido) reabre a linha em vez de criar outra.
            val reopened = stored?.takeIf { it.deletedAt != null }
            val existing = stored?.takeIf { it.deletedAt == null }
            if (stored != null && stored.habitId != habitId) return@withTransaction LogResult.IdInUse
            val others = logs.countForDay(habitId, draft.date, excludingId = logId)
            val now = clock.instant()
            if (existing != null) {
                if (existing.recordDate != draft.date && !plan.allowsNewLog(others)) {
                    return@withTransaction LogResult.LimitReached(plan.logsPerHabitPerDay)
                }
                val changed = existing.copy(
                    recordDate = draft.date, timezone = zone, status = draft.status, quantity = draft.quantity,
                    durationMinutes = draft.durationMinutes, observation = draft.observation.normalized(),
                    origin = draft.origin, occurredAt = draft.occurredAt, updatedAt = now,
                    version = existing.version + 1, syncState = if (accountMode) SyncState.PENDING else existing.syncState,
                )
                logs.update(changed)
                return@withTransaction LogResult.Saved(changed.toDomain(), created = false)
            }
            if (stored != null && reopened == null) return@withTransaction LogResult.IdInUse
            if (habit.archivedAt != null) return@withTransaction LogResult.HabitArchived
            if (!plan.allowsNewLog(others)) return@withTransaction LogResult.LimitReached(plan.logsPerHabitPerDay)
            val created = HabitLogEntity(
                id = logId, habitId = habitId, recordDate = draft.date, timezone = zone, status = draft.status,
                quantity = draft.quantity, durationMinutes = draft.durationMinutes,
                observation = draft.observation.normalized(), origin = draft.origin,
                declaredAt = now, occurredAt = draft.occurredAt, updatedAt = now,
                version = (reopened?.version ?: 0) + 1, serverVersion = reopened?.serverVersion,
                syncState = pendingOrLocal, deletedAt = null,
            )
            if (reopened != null) logs.update(created) else logs.insert(created)
            LogResult.Saved(created.toDomain(), created = true)
        }
    }

    /** Exclui o registro e libera o dia (marca pendente no banco da conta, se o servidor já o aceitou). Devolve se existia. */
    suspend fun delete(logId: UUID): Boolean = delete0(logId).also { if (it) signalWrite() }

    private fun signalWrite() {
        if (accountMode) runCatching { onLocalWrite() }
    }

    private suspend fun delete0(logId: UUID): Boolean = database.withTransaction {
        val current = logs.getById(logId) ?: return@withTransaction false
        if (accountMode && current.serverVersion != null) {
            val now = clock.instant()
            logs.update(current.copy(deletedAt = now, updatedAt = now, version = current.version + 1, syncState = SyncState.PENDING))
        } else {
            logs.delete(current)
        }
        true
    }
}
