package app.pequenos.passos.android.ui.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pequenos.passos.android.data.repository.HabitLogRepository
import app.pequenos.passos.android.data.repository.HabitRepository
import app.pequenos.passos.android.domain.model.Habit
import app.pequenos.passos.android.domain.model.HabitLog
import app.pequenos.passos.android.domain.model.LogDraft
import app.pequenos.passos.android.domain.model.LogOrigin
import app.pequenos.passos.android.domain.model.LogResult
import app.pequenos.passos.android.domain.model.LogStatus
import app.pequenos.passos.android.domain.model.PlanLimits
import app.pequenos.passos.android.domain.model.RecordState
import app.pequenos.passos.android.domain.rules.FieldError
import app.pequenos.passos.android.domain.rules.RecordStates
import app.pequenos.passos.android.domain.rules.TodayItem
import app.pequenos.passos.android.domain.rules.TodayRules
import app.pequenos.passos.android.domain.rules.Validation
import java.math.BigDecimal
import app.pequenos.passos.android.DeviceClock
import java.time.Clock
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Avisos depois de uma ação. Recusas são explicadas com neutralidade e nunca tiram o que já está disponível. */
enum class TodayNotice { LIMIT_REACHED, NOT_SAVED }

/** Complementação ("Detalhar") em edição. */
data class DetailSheetState(
    val habit: Habit,
    val date: LocalDate,
    /** Registro do dia que está sendo complementado; `null` quando ainda não há registro. */
    val existing: HabitLog?,
    val quantityText: String,
    /** Resultado escolhido (ou o do registro existente). Com meta e quantidade informada, a quantidade decide. */
    val chosen: LogStatus?,
    val observation: String,
    val logLimit: Int,
    val saving: Boolean = false,
    val errors: Set<FieldError> = emptySet(),
) {
    val goal: BigDecimal? get() = habit.goal
    val quantity: BigDecimal? get() = TodayLogic.parseQuantity(quantityText)
    private val quantityTyped: Boolean get() = quantityText.isNotBlank()

    /** Texto digitado que não é um número válido (vazio é permitido: a quantidade é opcional). */
    val quantityInvalid: Boolean get() = quantityTyped && quantity == null

    val status: LogStatus? get() = if (quantityInvalid) null else TodayLogic.statusFor(goal, quantity, chosen)
    val percent: Int get() = TodayLogic.percent(quantity, goal)
    val canSave: Boolean get() = status != null && !saving

    /** Com 1 registro por dia, salvar atualiza o registro do dia em vez de criar outro. */
    val limitApplies: Boolean get() = existing != null && logLimit <= 1
}

data class TodayUiState(
    val loading: Boolean = true,
    val today: LocalDate,
    val selected: LocalDate,
    val week: List<LocalDate>,
    /** Estado de cada dia da semana; "não realizado" é distinto de "sem registro". */
    val weekStates: List<RecordState> = emptyList(),
    val items: List<TodayItem> = emptyList(),
    /** Há hábito ativo (programado ou não) para o dia em foco? Distingue as duas listas vazias. */
    val hasActiveHabits: Boolean = false,
    val logLimit: Int = 1,
    val sheet: DetailSheetState? = null,
    val notice: TodayNotice? = null,
) {
    val isPast: Boolean get() = selected.isBefore(today)
    /** Dia futuro: pode ser visto, mas não registrado. */
    val isFuture: Boolean get() = TodayLogic.isFuture(selected, today)
    val summary: DaySummary get() = TodayLogic.counts(items)
}

/**
 * Tela Hoje. Todas as ações gravam primeiro no Room (a sincronização, quando houver, vem depois).
 * Dias futuros podem ser vistos, mas não aceitam registro. Um toque no check conclui o hábito; tocar de novo num
 * hábito concluído exclui o registro, sem gravar resultado negativo.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TodayViewModel(
    habits: HabitRepository,
    private val logs: HabitLogRepository,
    private val limitsFlow: StateFlow<PlanLimits>,
    private val clock: Clock = DeviceClock,
) : ViewModel() {
    /** Limites fixos (sem conta, testes). */
    constructor(habits: HabitRepository, logs: HabitLogRepository, limits: PlanLimits, clock: Clock = DeviceClock) :
        this(habits, logs, MutableStateFlow(limits), clock)

    /** Limites vigentes agora; com conta, seguem o plano e mudam ao assinar ou cancelar. */
    private val limits: PlanLimits get() = limitsFlow.value

    private class Loaded(val date: LocalDate, val habits: List<Habit>, val logs: List<HabitLog>)

    private val today = MutableStateFlow(LocalDate.now(clock))
    private val selected = MutableStateFlow(today.value)
    private val sheet = MutableStateFlow<DetailSheetState?>(null)
    private val notice = MutableStateFlow<TodayNotice?>(null)
    private val actionLock = Mutex()

    /** Ids de registros novos ainda não confirmados: repetir o toque não cria outro registro. */
    private val draftIds = mutableMapOf<Pair<UUID, LocalDate>, UUID>()

    private val data = selected.flatMapLatest { date ->
        val week = TodayLogic.weekOf(date)
        combine(habits.observeHabits(), logs.observeBetween(week.first(), week.last())) { habitList, logList ->
            Loaded(date, habitList, logList)
        }
    }

    val state: StateFlow<TodayUiState> = combine(data, today, sheet, notice, limitsFlow) { loaded, today, sheet, notice, limits ->
        val week = TodayLogic.weekOf(loaded.date)
        TodayUiState(
            loading = false,
            today = today,
            selected = loaded.date,
            week = week,
            weekStates = TodayRules.weekStates(week, loaded.habits, loaded.logs),
            items = TodayRules.itemsFor(loaded.date, loaded.habits, loaded.logs),
            hasActiveHabits = loaded.habits.any { !it.isArchived },
            logLimit = limits.logsPerHabitPerDay,
            sheet = sheet,
            notice = notice,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initialState())

    private fun initialState() = TodayUiState(
        today = today.value, selected = selected.value, week = TodayLogic.weekOf(selected.value), logLimit = limits.logsPerHabitPerDay,
    )

    /** Chamado ao voltar para a tela: depois da meia-noite, quem estava em "hoje" continua em hoje. */
    fun refreshToday() {
        val now = LocalDate.now(clock)
        val before = today.value
        if (now == before) return
        today.value = now
        if (selected.value == before) selected.value = now
    }

    /** Qualquer dia pode ser visto; os futuros só não aceitam registro. */
    fun selectDay(date: LocalDate) {
        sheet.value = null
        selected.value = date
    }

    fun backToToday() = selectDay(today.value)

    /** Explica o limite quando a notificação não pôde criar um registro novo. */
    fun showLimitNotice() {
        notice.value = TodayNotice.LIMIT_REACHED
    }

    fun dismissNotice() {
        notice.value = null
    }

    private suspend fun loadedFor(date: LocalDate): Loaded = data.first { it.date == date }

    private suspend fun itemOf(date: LocalDate, habitId: UUID): TodayItem? {
        val loaded = loadedFor(date)
        return TodayRules.itemsFor(date, loaded.habits, loaded.logs).firstOrNull { it.habit.id == habitId }
    }

    /** Toque no check: conclui; se já estava concluído, exclui o registro do dia. */
    fun toggle(habitId: UUID) {
        viewModelScope.launch {
            actionLock.withLock {
                val date = selected.value
                if (TodayLogic.isFuture(date, today.value)) return@withLock
                val item = itemOf(date, habitId) ?: return@withLock
                val last = item.latest
                if (last?.status == LogStatus.DONE) {
                    logs.delete(last.id)
                    return@withLock
                }
                val goal = item.habit.goal
                val quantity = if (goal != null) (last?.quantity ?: BigDecimal.ZERO).max(goal) else last?.quantity
                val draft = LogDraft(
                    date = date, status = LogStatus.DONE, quantity = quantity,
                    durationMinutes = last?.durationMinutes, observation = last?.observation,
                    origin = last?.origin ?: LogOrigin.ANDROID, occurredAt = last?.occurredAt,
                )
                handle(habitId, date, last?.id, draft)
            }
        }
    }

    /**
     * Abre a complementação de [habitId] em [date] (o dia em foco quando omitido). É o ponto de entrada da rota
     * que a notificação usará. Dia futuro ou hábito não programado para o dia não abre nada.
     */
    fun openDetail(habitId: UUID, date: LocalDate? = null) {
        viewModelScope.launch {
            val target = date ?: selected.value
            if (TodayLogic.isFuture(target, today.value)) return@launch
            selected.value = target
            val item = itemOf(target, habitId) ?: return@launch
            val log = item.latest
            sheet.value = DetailSheetState(
                habit = item.habit, date = target, existing = log,
                quantityText = log?.quantity?.let(TodayLogic::format).orEmpty(),
                chosen = log?.status, observation = log?.observation.orEmpty(), logLimit = limits.logsPerHabitPerDay,
            )
        }
    }

    fun dismissDetail() {
        sheet.value = null
    }

    private fun edit(change: (DetailSheetState) -> DetailSheetState) {
        sheet.value = sheet.value?.takeIf { !it.saving }?.let { change(it).copy(errors = emptySet()) }
    }

    fun onQuantity(text: String) = edit { it.copy(quantityText = text.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(13)) }

    fun step(delta: Int) = edit {
        val next = ((it.quantity ?: BigDecimal.ZERO) + BigDecimal(delta)).max(BigDecimal.ZERO)
        it.copy(quantityText = TodayLogic.format(next.min(BigDecimal(TodayLogic.QUANTITY_MAX_TEXT))))
    }

    fun choose(choice: ResultChoice) = edit {
        val goal = it.goal
        if (goal != null) it.copy(quantityText = TodayLogic.format(TodayLogic.fill(goal, choice)), chosen = choice.status)
        else it.copy(chosen = choice.status)
    }

    fun onObservation(text: String) = edit { it.copy(observation = text.take(Validation.OBSERVATION_MAX)) }

    /** Salva ou complementa o registro do dia (a complementação não consome o limite). */
    fun saveDetail() {
        val current = sheet.value ?: return
        val status = current.status ?: return
        if (current.saving) return
        sheet.value = current.copy(saving = true, errors = emptySet())
        viewModelScope.launch {
            actionLock.withLock {
                // Relê o registro do dia: a notificação (ou outra tela) pode tê-lo criado ou excluído com a folha
                // aberta, e a complementação deve ir para o mesmo registro, sem esbarrar no limite.
                val existing = RecordStates.latest(logs.logsOn(current.habit.id, current.date))
                val draft = LogDraft(
                    date = current.date, status = status, quantity = current.quantity,
                    durationMinutes = existing?.durationMinutes, observation = current.observation,
                    origin = existing?.origin ?: LogOrigin.ANDROID, occurredAt = existing?.occurredAt,
                )
                val result = handle(current.habit.id, current.date, existing?.id, draft)
                sheet.value = when (result) {
                    is LogResult.Invalid -> current.copy(saving = false, errors = result.errors.toSet())
                    else -> null
                }
            }
        }
    }

    /** Grava e converte a recusa em aviso. Devolve o resultado para quem precisa reagir a ele. */
    private suspend fun handle(habitId: UUID, date: LocalDate, logId: UUID?, draft: LogDraft): LogResult {
        val key = habitId to date
        val id = logId ?: draftIds.getOrPut(key) { UUID.randomUUID() }
        val result = logs.upsert(habitId, id, draft)
        when (result) {
            is LogResult.Saved -> draftIds.remove(key)
            is LogResult.LimitReached -> notice.value = TodayNotice.LIMIT_REACHED
            is LogResult.Invalid -> if (result.errors.any { it != FieldError.QUANTITY_INVALID && it != FieldError.OBSERVATION_TOO_LONG }) {
                notice.value = TodayNotice.NOT_SAVED
            }
            LogResult.HabitNotFound, LogResult.HabitArchived, LogResult.IdInUse -> notice.value = TodayNotice.NOT_SAVED
        }
        return result
    }
}
