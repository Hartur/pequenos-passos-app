package app.pequenos.passos.android.ui.habits

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pequenos.passos.android.data.repository.HabitLogRepository
import app.pequenos.passos.android.data.repository.HabitRepository
import app.pequenos.passos.android.domain.model.Habit
import app.pequenos.passos.android.domain.model.HabitLog
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class HabitDetailUiState(
    val loading: Boolean = true,
    /** Nulo e sem [loading]: o hábito não existe (mais). */
    val habit: Habit? = null,
    /** Do mais recente para o mais antigo. */
    val history: List<HabitLog> = emptyList(),
    val activeLimit: Int = 1,
    val notice: HabitsNotice? = null,
)

class HabitDetailViewModel(
    private val habitId: UUID,
    private val habits: HabitRepository,
    logs: HabitLogRepository,
    private val activeLimits: StateFlow<Int>,
) : ViewModel() {
    /** Limite fixo (sem conta, testes). */
    constructor(habitId: UUID, habits: HabitRepository, logs: HabitLogRepository, activeLimit: Int) :
        this(habitId, habits, logs, MutableStateFlow(activeLimit))

    private val notice = MutableStateFlow<HabitsNotice?>(null)

    val state: StateFlow<HabitDetailUiState> =
        combine(habits.observeHabit(habitId), logs.observeHistory(habitId), notice, activeLimits) { habit, history, notice, activeLimit ->
            HabitDetailUiState(loading = false, habit = habit, history = history, activeLimit = activeLimit, notice = notice)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HabitDetailUiState(activeLimit = activeLimits.value))

    fun archive() {
        viewModelScope.launch { notice.value = habits.archive(habitId).toNotice() }
    }

    fun unarchive() {
        viewModelScope.launch { notice.value = habits.unarchive(habitId).toNotice() }
    }

    fun dismissNotice() {
        notice.value = null
    }
}
