package app.pequenos.passos.android.ui.more

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pequenos.passos.android.data.repository.HabitRepository
import app.pequenos.passos.android.data.repository.PreferencesRepository
import app.pequenos.passos.android.domain.model.PlanLimits
import app.pequenos.passos.android.domain.rules.ReminderPlanner
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Estado da sincronização. Só "sem conta" existe até o modo com conta (decisão D1). */
enum class SyncState { NO_ACCOUNT }

data class MoreUiState(
    val loading: Boolean = true,
    val activeHabits: Int = 0,
    val activeLimit: Int = 1,
    val syncState: SyncState = SyncState.NO_ACCOUNT,
    /** Abrir a complementação após registrar pela notificação (padrão: ativado). */
    val openDetailsAfterNotification: Boolean = true,
    /** Algum hábito ativo tem lembrete ligado. */
    val remindersActive: Boolean = false,
)

/** Mais, sem conta: uso do plano gratuito local, estado de sincronização e preferências do aparelho. */
class MoreViewModel(
    habits: HabitRepository,
    private val preferences: PreferencesRepository,
    limits: PlanLimits,
) : ViewModel() {
    val state: StateFlow<MoreUiState> = combine(
        habits.observeHabits(), preferences.observeOpenDetailsAfterNotification(),
    ) { list, openDetails ->
        MoreUiState(
            loading = false,
            activeHabits = list.count { !it.isArchived },
            activeLimit = limits.activeHabits,
            openDetailsAfterNotification = openDetails,
            remindersActive = list.any { ReminderPlanner.isActive(it) },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MoreUiState(activeLimit = limits.activeHabits))

    fun setOpenDetailsAfterNotification(enabled: Boolean) {
        viewModelScope.launch { preferences.setOpenDetailsAfterNotification(enabled) }
    }
}
