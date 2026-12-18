package app.pequenos.passos.android.ui.records

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pequenos.passos.android.data.repository.HabitRepository
import app.pequenos.passos.android.data.repository.RecordsRepository
import app.pequenos.passos.android.domain.model.Habit
import app.pequenos.passos.android.domain.model.RecordState
import app.pequenos.passos.android.domain.report.Period
import app.pequenos.passos.android.domain.report.SimpleReport
import app.pequenos.passos.android.DeviceClock
import java.time.Clock
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** Um item da legenda do gráfico; o texto fica na interface ([RecordsLabels.legend]). */
data class LegendItem(val state: RecordState)

data class RecordsUiState(
    val loading: Boolean = true,
    val period: Period = Period.WEEK,
    /** Hábitos ativos para os chips; arquivados ficam de fora. */
    val habits: List<Habit> = emptyList(),
    /** `null` soma todos os hábitos ativos. */
    val selected: UUID? = null,
    val report: SimpleReport? = null,
    val today: LocalDate,
) {
    val hasActiveHabits: Boolean get() = habits.isNotEmpty()
    val selectedHabit: Habit? get() = habits.firstOrNull { it.id == selected }

    /** Estados do gráfico, sempre os quatro: "sem registro" é neutro, nunca falha. */
    val legend: List<LegendItem> = listOf(RecordState.DONE, RecordState.PARTIAL, RecordState.NOT_DONE, RecordState.NONE).map(::LegendItem)

    /** Não há dias considerados no período (nada programado nem registrado). */
    val periodIsEmpty: Boolean get() = report?.total == 0
}

/** Registros: relatório simples calculado sobre os dados locais. Semana é o período inicial. */
@OptIn(ExperimentalCoroutinesApi::class)
class RecordsViewModel(
    habits: HabitRepository,
    private val records: RecordsRepository,
    private val clock: Clock = DeviceClock,
) : ViewModel() {
    private val today = MutableStateFlow(LocalDate.now(clock))
    private val period = MutableStateFlow(Period.WEEK)
    private val requested = MutableStateFlow<UUID?>(null)

    private val activeHabits = habits.observeHabits().map { list -> list.filterNot { it.isArchived } }

    /** Um hábito que deixou de existir (arquivado ou excluído) volta para "Todos". */
    private val selection = combine(activeHabits, requested) { list, id -> id?.takeIf { wanted -> list.any { it.id == wanted } } }

    val state: StateFlow<RecordsUiState> = combine(period, today, activeHabits, selection) { period, today, list, selected ->
        Query(period, today, list, selected)
    }.flatMapLatest { query ->
        records.observeReport(query.period, query.today, query.selected).map {
            RecordsUiState(false, query.period, query.habits, query.selected, it, query.today)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RecordsUiState(today = today.value))

    private class Query(val period: Period, val today: LocalDate, val habits: List<Habit>, val selected: UUID?)

    fun selectPeriod(value: Period) {
        period.value = value
    }

    /** `null` mostra todos os hábitos. */
    fun selectHabit(id: UUID?) {
        requested.value = id
    }

    /** Ao voltar para a tela depois da meia-noite, "hoje" acompanha o relógio. */
    fun refreshToday() {
        today.value = LocalDate.now(clock)
    }
}
