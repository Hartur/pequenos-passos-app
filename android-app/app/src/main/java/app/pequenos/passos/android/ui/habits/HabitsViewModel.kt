package app.pequenos.passos.android.ui.habits

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pequenos.passos.android.data.repository.HabitRepository
import app.pequenos.passos.android.domain.model.Habit
import app.pequenos.passos.android.domain.model.HabitDraft
import app.pequenos.passos.android.domain.model.HabitResult
import app.pequenos.passos.android.domain.rules.FieldError
import java.time.DayOfWeek
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import app.pequenos.passos.android.domain.model.PlanLimits
import app.pequenos.passos.android.domain.rules.HabitSchedule
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.launch

/** Aviso exibido pela tela depois de uma ação. Recusas são explicadas, nunca tratadas como erro. */
enum class HabitsNotice { LIMIT_REACHED_ON_REACTIVATE, NOT_FOUND }

data class HabitsUiState(
    val loading: Boolean = true,
    val active: List<Habit> = emptyList(),
    val archived: List<Habit> = emptyList(),
    val activeLimit: Int = 1,
    val notice: HabitsNotice? = null,
    /** Modo "Remover vários": cards compactos, sem edição rápida; tocar no card seleciona. */
    val selecting: Boolean = false,
    val selected: Set<UUID> = emptySet(),
    /** Erro da última edição rápida, junto do hábito afetado. */
    val quickError: QuickEditError? = null,
) {
    val selectedCount: Int get() = selected.size
    /** Só com ao menos um hábito selecionado existe a ação de excluir. */
    val canDelete: Boolean get() = selecting && selected.isNotEmpty()

    /** Com o limite atingido, "Novo hábito" continua visível e a tela explica o limite. */
    val limitReached: Boolean get() = active.size >= activeLimit
}

data class QuickEditError(val habitId: UUID, val error: FieldError)

class HabitsViewModel(
    private val habits: HabitRepository,
    private val limitsFlow: StateFlow<PlanLimits>,
) : ViewModel() {
    /** Limites fixos (sem conta, testes). */
    constructor(habits: HabitRepository, limits: PlanLimits) : this(habits, MutableStateFlow(limits))

    private val limits: PlanLimits get() = limitsFlow.value
    private val notice = MutableStateFlow<HabitsNotice?>(null)

    private val selecting = MutableStateFlow(false)
    private val selection = MutableStateFlow<Set<UUID>>(emptySet())
    private val quickError = MutableStateFlow<QuickEditError?>(null)

    val state: StateFlow<HabitsUiState> = combine(
        habits.observeHabits(), notice, selecting, selection, quickError,
    ) { list, notice, selecting, selection, quickError ->
        HabitsUiState(
            loading = false,
            active = list.filterNot { it.isArchived },
            archived = list.filter { it.isArchived },
            notice = notice,
            selecting = selecting,
            // Hábitos que deixaram de existir saem da seleção.
            selected = selection.filter { id -> list.any { it.id == id } }.toSet(),
            quickError = quickError,
        )
    }.combine(limitsFlow) { state, limits -> state.copy(activeLimit = limits.activeHabits) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HabitsUiState(activeLimit = limits.activeHabits))

    fun archive(id: UUID) {
        viewModelScope.launch { notice.value = habits.archive(id).toNotice() }
    }

    fun unarchive(id: UUID) {
        viewModelScope.launch { notice.value = habits.unarchive(id).toNotice() }
    }

    /** Alterna um dia da semana pelo card; a validação e o reagendamento são os da edição normal. */
    fun quickToggleDay(id: UUID, day: DayOfWeek) = quickEdit(id) { habit ->
        val days = HabitSchedule.activeDays(habit)
        habit.toDraft().copy(daysOfWeek = if (day in days) days - day else days + day)
    }

    /** Texto vazio remove a meta; vírgula ou ponto valem como separador decimal. */
    fun quickSetGoal(id: UUID, text: String) {
        val goal = HabitEditorViewModel.parseGoal(text)
        if (text.isNotBlank() && goal == null) {
            quickError.value = QuickEditError(id, FieldError.GOAL_INVALID)
            return
        }
        quickEdit(id) { it.toDraft().copy(goal = goal) }
    }

    private fun quickEdit(id: UUID, change: (Habit) -> HabitDraft) {
        viewModelScope.launch {
            val habit = habits.observeHabit(id).first() ?: run { notice.value = HabitsNotice.NOT_FOUND; return@launch }
            when (val result = habits.update(id, change(habit))) {
                is HabitResult.Saved -> quickError.value = null
                is HabitResult.Invalid -> quickError.value = QuickEditError(id, result.errors.first())
                else -> notice.value = result.toNotice()
            }
        }
    }

    fun dismissQuickError() {
        quickError.value = null
    }

    fun startSelecting() {
        quickError.value = null
        selection.value = emptySet()
        selecting.value = true
    }

    fun cancelSelecting() {
        selecting.value = false
        selection.value = emptySet()
    }

    fun toggleSelected(id: UUID) {
        if (!selecting.value) return
        selection.update { if (id in it) it - id else it + id }
    }

    /** A tela confirma antes de chamar. Exclui hábitos e registros; os lembretes são cancelados pelo repositório. */
    fun deleteSelected() {
        if (!selecting.value) return
        val ids = selection.value.ifEmpty { return }
        viewModelScope.launch {
            ids.forEach { habits.delete(it) }
            cancelSelecting()
        }
    }

    /** Remoção de um hábito pelo card; a tela confirma antes. */
    fun delete(id: UUID) {
        viewModelScope.launch { habits.delete(id) }
    }

    fun dismissNotice() {
        notice.value = null
    }
}

internal fun HabitResult.toNotice(): HabitsNotice? = when (this) {
    is HabitResult.LimitReached -> HabitsNotice.LIMIT_REACHED_ON_REACTIVATE
    HabitResult.NotFound -> HabitsNotice.NOT_FOUND
    else -> null
}

/** Todos os campos atuais do hábito, para que a edição rápida só mude o que foi pedido. */
internal fun Habit.toDraft(): HabitDraft = HabitDraft(
    name = name, description = description, category = category, unit = unit, goal = goal,
    daysOfWeek = HabitSchedule.activeDays(this), context = context, preferredTime = preferredTime,
    startDate = startDate, reminderEnabled = reminderEnabled, reminderTime = reminderTime,
)
