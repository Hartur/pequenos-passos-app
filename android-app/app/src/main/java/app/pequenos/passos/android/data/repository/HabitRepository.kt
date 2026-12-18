package app.pequenos.passos.android.data.repository

import androidx.room.withTransaction
import app.pequenos.passos.android.data.db.AppDatabase
import app.pequenos.passos.android.data.db.HabitEntity
import app.pequenos.passos.android.data.db.toColumn
import app.pequenos.passos.android.data.db.toDomain
import app.pequenos.passos.android.domain.model.Habit
import app.pequenos.passos.android.domain.model.HabitDraft
import app.pequenos.passos.android.domain.model.HabitResult
import app.pequenos.passos.android.domain.model.PlanLimits
import app.pequenos.passos.android.domain.model.PlanLimitsProvider
import app.pequenos.passos.android.domain.model.SyncState
import app.pequenos.passos.android.domain.rules.HabitSchedule
import app.pequenos.passos.android.domain.rules.Validation
import app.pequenos.passos.android.domain.rules.normalized
import app.pequenos.passos.android.DeviceClock
import java.time.Clock
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Hábitos no Room. Toda regra de limite roda dentro de uma transação, para que a contagem e a
 * gravação sejam atômicas. A gravação é sempre local; a sincronização (modo com conta) vem depois.
 */
class HabitRepository(
    private val database: AppDatabase,
    private val limits: PlanLimitsProvider = PlanLimits.FREE_NO_ACCOUNT,
    private val clock: Clock = DeviceClock,
    private val changes: HabitChangeListener = HabitChangeListener.None,
    /** No banco da conta, gravações ficam `PENDING` e exclusões viram marca; sem conta, `LOCAL_ONLY` e exclusão física. */
    private val accountMode: Boolean = false,
    /** Chamado depois de cada gravação no modo conta, para agendar o envio; nunca bloqueia nem falha a gravação. */
    private val onLocalWrite: () -> Unit = {},
) {
    private val pendingOrLocal = if (accountMode) SyncState.PENDING else SyncState.LOCAL_ONLY

    private val dao = database.habitDao()

    /** Ativos primeiro, depois arquivados. */
    fun observeHabits(): Flow<List<Habit>> = dao.observeAll().map { list -> list.map { it.toDomain() } }

    fun observeHabit(id: UUID): Flow<Habit?> = dao.observeById(id).map { it?.toDomain() }

    suspend fun create(draft: HabitDraft, id: UUID = UUID.randomUUID()): HabitResult =
        create0(draft, id).also { notifyIfSaved(it, id) }

    private suspend fun create0(draft: HabitDraft, id: UUID): HabitResult {
        val errors = Validation.habit(draft)
        if (errors.isNotEmpty()) return HabitResult.Invalid(errors)
        return database.withTransaction {
            val plan = limits.current()
            if (!plan.allowsNewHabit(dao.countActive())) return@withTransaction HabitResult.LimitReached(plan.activeHabits)
            val now = clock.instant()
            val entity = draft.toEntity(id, now, clock).copy(
                createdAt = now, updatedAt = now, version = 1, serverVersion = null, syncState = pendingOrLocal,
            )
            dao.insert(entity)
            HabitResult.Saved(entity.toDomain())
        }
    }

    suspend fun update(id: UUID, draft: HabitDraft): HabitResult = update0(id, draft).also { notifyIfSaved(it, id) }

    private suspend fun update0(id: UUID, draft: HabitDraft): HabitResult {
        val errors = Validation.habit(draft)
        if (errors.isNotEmpty()) return HabitResult.Invalid(errors)
        return database.withTransaction {
            val current = dao.getById(id) ?: return@withTransaction HabitResult.NotFound
            val changed = draft.toEntity(id, clock.instant(), clock).copy(
                createdAt = current.createdAt, archivedAt = current.archivedAt,
                startDate = draft.startDate ?: current.startDate,
                version = current.version + 1, serverVersion = current.serverVersion, syncState = if (accountMode) SyncState.PENDING else current.syncState,
            )
            dao.update(changed)
            HabitResult.Saved(changed.toDomain())
        }
    }

    suspend fun archive(id: UUID): HabitResult = archive0(id).also { notifyIfSaved(it, id) }

    private suspend fun archive0(id: UUID): HabitResult = database.withTransaction {
        val current = dao.getById(id) ?: return@withTransaction HabitResult.NotFound
        if (current.archivedAt != null) return@withTransaction HabitResult.Saved(current.toDomain())
        val now = clock.instant()
        val changed = current.copy(
            archivedAt = now, updatedAt = now, version = current.version + 1, syncState = stateAfterEdit(current),
        )
        dao.update(changed)
        HabitResult.Saved(changed.toDomain())
    }

    /** Reativar volta a contar no limite de hábitos ativos, como na API. */
    suspend fun unarchive(id: UUID): HabitResult = unarchive0(id).also { notifyIfSaved(it, id) }

    private suspend fun unarchive0(id: UUID): HabitResult = database.withTransaction {
        val current = dao.getById(id) ?: return@withTransaction HabitResult.NotFound
        if (current.archivedAt == null) return@withTransaction HabitResult.Saved(current.toDomain())
        val plan = limits.current()
        if (!plan.allowsNewHabit(dao.countActive())) return@withTransaction HabitResult.LimitReached(plan.activeHabits)
        val changed = current.copy(
            archivedAt = null, updatedAt = clock.instant(), version = current.version + 1, syncState = stateAfterEdit(current),
        )
        dao.update(changed)
        HabitResult.Saved(changed.toDomain())
    }

    /**
     * Exclui o hábito e os registros dele. Sem conta, ou se o servidor nunca o aceitou, a exclusão é física; no banco
     * da conta vira marca pendente (os registros saem do aparelho, o servidor os remove junto). Devolve se existia.
     */
    suspend fun delete(id: UUID): Boolean = delete0(id).also {
        if (it) {
            changes.onHabitChanged(id)
            signalWrite()
        }
    }

    private suspend fun delete0(id: UUID): Boolean = database.withTransaction {
        val current = dao.getById(id) ?: return@withTransaction false
        if (accountMode && current.serverVersion != null) {
            database.habitLogDao().deleteByHabit(id)
            val now = clock.instant()
            dao.update(current.copy(deletedAt = now, updatedAt = now, version = current.version + 1, syncState = SyncState.PENDING))
        } else {
            dao.delete(current)
        }
        true
    }

    private fun stateAfterEdit(current: HabitEntity) = if (accountMode) SyncState.PENDING else current.syncState

    /** Avisa só depois da transação: os lembretes leem o estado já gravado. */
    private suspend fun notifyIfSaved(result: HabitResult, id: UUID) {
        if (result is HabitResult.Saved) {
            changes.onHabitChanged(id)
            signalWrite()
        }
    }

    private fun signalWrite() {
        if (accountMode) runCatching { onLocalWrite() }
    }
}

/** Quem precisa reagir a mudanças de hábito (hoje, o agendamento de lembretes). Excluir também avisa. */
fun interface HabitChangeListener {
    suspend fun onHabitChanged(id: UUID)

    companion object {
        val None = HabitChangeListener { }
    }
}

private fun HabitDraft.toEntity(id: UUID, now: java.time.Instant, clock: Clock): HabitEntity {
    val schedule = HabitSchedule.of(daysOfWeek)
    return HabitEntity(
        id = id,
        name = name.trim(),
        description = description.normalized(),
        category = category.normalized(),
        unit = unit.normalized(),
        goal = goal,
        frequency = schedule.frequency,
        daysOfWeek = schedule.daysOfWeek.toColumn(),
        context = context.normalized(),
        preferredTime = preferredTime,
        startDate = startDate ?: LocalDate.now(clock),
        reminderEnabled = reminderEnabled,
        reminderTime = reminderTime,
        archivedAt = null,
        createdAt = now,
        updatedAt = now,
        version = 1,
        serverVersion = null,
        syncState = SyncState.LOCAL_ONLY,
        deletedAt = null,
    )
}
