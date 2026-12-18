package app.pequenos.passos.android.ui.habits

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pequenos.passos.android.data.repository.HabitRepository
import app.pequenos.passos.android.domain.model.Habit
import app.pequenos.passos.android.domain.model.HabitDraft
import app.pequenos.passos.android.domain.model.HabitResult
import app.pequenos.passos.android.domain.model.CategoryKind
import app.pequenos.passos.android.domain.rules.FieldError
import app.pequenos.passos.android.domain.rules.HabitSchedule
import app.pequenos.passos.android.domain.rules.Validation
import java.math.BigDecimal
import java.time.DayOfWeek
import java.time.LocalTime
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Opções de tipo da tela. A categoria gravada continua texto livre (como na API). */
enum class CategoryChoice(val label: String) {
    READING("Leitura"), EXERCISE("Exercício"), STUDY("Estudo"), OTHER("Outro");

    companion object {
        fun of(category: String?): CategoryChoice? {
            if (category.isNullOrBlank()) return null
            return when (HabitSchedule.categoryKind(category)) {
                CategoryKind.READING -> READING
                CategoryKind.EXERCISE -> EXERCISE
                CategoryKind.STUDY -> STUDY
                CategoryKind.OTHER -> OTHER
            }
        }
    }
}

enum class EditorOutcome { NONE, SAVED, DELETED }

data class HabitEditorUiState(
    val loading: Boolean = false,
    val isNew: Boolean = true,
    val notFound: Boolean = false,
    val name: String = "",
    val category: CategoryChoice? = null,
    /** Texto da categoria quando o tipo é "Outro". */
    val otherCategory: String = "",
    val goal: String = "",
    val unit: String = "",
    val days: Set<DayOfWeek> = DayOfWeek.entries.toSet(),
    val reminderEnabled: Boolean = false,
    val reminderTime: LocalTime? = null,
    val errors: Set<FieldError> = emptySet(),
    val saving: Boolean = false,
    /** O limite de hábitos ativos impediu a criação; [limit] é o valor do plano. */
    val limitReached: Int? = null,
    val outcome: EditorOutcome = EditorOutcome.NONE,
) {
    val nameLength: Int get() = name.length
}

/** [habitId] nulo cria um hábito novo. */
class HabitEditorViewModel(
    private val habitId: UUID?,
    private val habits: HabitRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(HabitEditorUiState(loading = habitId != null, isNew = habitId == null))
    val state: StateFlow<HabitEditorUiState> = _state.asStateFlow()

    /** Campos que a tela não edita (descrição, contexto, horário preferido, início) são preservados na edição. */
    private var original: Habit? = null

    init {
        if (habitId != null) viewModelScope.launch { load(habitId) }
    }

    private suspend fun load(id: UUID) {
        val habit = habits.observeHabit(id).first()
        if (habit == null) {
            _state.update { it.copy(loading = false, notFound = true) }
            return
        }
        original = habit
        val choice = CategoryChoice.of(habit.category)
        _state.update {
            it.copy(
                loading = false, isNew = false,
                name = habit.name,
                category = choice,
                otherCategory = if (choice == CategoryChoice.OTHER) habit.category.orEmpty() else "",
                goal = habit.goal?.stripTrailingZeros()?.toPlainString().orEmpty(),
                unit = habit.unit.orEmpty(),
                days = HabitSchedule.activeDays(habit),
                reminderEnabled = habit.reminderEnabled,
                reminderTime = habit.reminderTime,
            )
        }
    }

    fun onName(value: String) = edit { copy(name = value.take(Validation.NAME_MAX)) }

    fun onCategory(choice: CategoryChoice) = edit { copy(category = if (category == choice) null else choice) }

    fun onOtherCategory(value: String) = edit { copy(otherCategory = value.take(Validation.CATEGORY_MAX)) }

    fun onGoal(value: String) = edit { copy(goal = value) }

    fun onUnit(value: String) = edit { copy(unit = value.take(Validation.UNIT_MAX)) }

    fun onToggleDay(day: DayOfWeek) = edit { copy(days = if (day in days) days - day else days + day) }

    fun onReminderEnabled(enabled: Boolean) = edit {
        copy(reminderEnabled = enabled, reminderTime = if (enabled) reminderTime ?: DEFAULT_REMINDER else reminderTime)
    }

    fun onReminderTime(time: LocalTime) = edit { copy(reminderTime = time) }

    fun dismissLimit() = edit { copy(limitReached = null) }

    /** Editar limpa erros antigos e o aviso de limite; a validação roda de novo ao salvar. */
    private fun edit(block: HabitEditorUiState.() -> HabitEditorUiState) =
        _state.update { it.block().copy(errors = emptySet(), limitReached = null) }

    fun save() {
        val current = _state.value
        if (current.saving || current.loading || current.notFound) return
        val goal = parseGoal(current.goal)
        val errors = buildSet {
            if (current.goal.isNotBlank() && goal == null) add(FieldError.GOAL_INVALID)
        }
        if (errors.isNotEmpty()) {
            _state.update { it.copy(errors = errors) }
            return
        }
        _state.update { it.copy(saving = true, errors = emptySet(), limitReached = null) }
        viewModelScope.launch {
            val draft = current.toDraft(goal, original)
            val result = if (habitId == null) habits.create(draft) else habits.update(habitId, draft)
            _state.update {
                when (result) {
                    is HabitResult.Saved -> it.copy(saving = false, outcome = EditorOutcome.SAVED)
                    is HabitResult.LimitReached -> it.copy(saving = false, limitReached = result.limit)
                    is HabitResult.Invalid -> it.copy(saving = false, errors = result.errors.toSet())
                    HabitResult.NotFound -> it.copy(saving = false, notFound = true)
                }
            }
        }
    }

    /** A exclusão apaga o hábito e os registros dele; a tela pede confirmação antes de chamar. */
    fun delete() {
        val id = habitId ?: return
        viewModelScope.launch {
            habits.delete(id)
            _state.update { it.copy(outcome = EditorOutcome.DELETED) }
        }
    }

    companion object {
        val DEFAULT_REMINDER: LocalTime = LocalTime.of(8, 0)

        /** Aceita vírgula ou ponto como separador decimal; vazio ou inválido é nulo. */
        fun parseGoal(text: String): BigDecimal? =
            text.trim().replace(',', '.').takeIf { it.isNotEmpty() }?.toBigDecimalOrNull()
    }
}

private fun HabitEditorUiState.toDraft(goal: BigDecimal?, original: Habit?): HabitDraft = HabitDraft(
    name = name,
    description = original?.description,
    category = when (category) {
        null -> null
        CategoryChoice.OTHER -> otherCategory.trim().ifEmpty { CategoryChoice.OTHER.label }
        // Mantém o texto já salvo enquanto o tipo não muda (ex.: "leitura" digitado sem acento).
        else -> original?.category?.takeIf { CategoryChoice.of(it) == category } ?: category.label
    },
    unit = unit,
    goal = goal,
    daysOfWeek = days,
    context = original?.context,
    preferredTime = original?.preferredTime,
    startDate = original?.startDate,
    reminderEnabled = reminderEnabled,
    reminderTime = reminderTime,
)
