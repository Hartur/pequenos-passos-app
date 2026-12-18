package app.pequenos.passos.android.ui.habits

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pequenos.passos.android.data.repository.HabitRepository
import app.pequenos.passos.android.domain.model.Habit
import app.pequenos.passos.android.domain.model.HabitResult
import app.pequenos.passos.android.domain.model.PlanLimits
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
) {
    /** Com o limite atingido, "Novo hábito" continua visível e a tela explica o limite. */
    val limitReached: Boolean get() = active.size >= activeLimit
}

class HabitsViewModel(
    private val habits: HabitRepository,
    private val limits: PlanLimits,
) : ViewModel() {
    private val notice = MutableStateFlow<HabitsNotice?>(null)

    val state: StateFlow<HabitsUiState> = combine(habits.observeHabits(), notice) { list, notice ->
        HabitsUiState(
            loading = false,
            active = list.filterNot { it.isArchived },
            archived = list.filter { it.isArchived },
            activeLimit = limits.activeHabits,
            notice = notice,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HabitsUiState(activeLimit = limits.activeHabits))

    fun archive(id: UUID) {
        viewModelScope.launch { notice.value = habits.archive(id).toNotice() }
    }

    fun unarchive(id: UUID) {
        viewModelScope.launch { notice.value = habits.unarchive(id).toNotice() }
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
