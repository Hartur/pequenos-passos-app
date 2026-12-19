package app.pequenos.passos.android.ui.habits

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import app.pequenos.passos.android.domain.rules.FieldError
import java.time.DayOfWeek
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pequenos.passos.android.R
import app.pequenos.passos.android.domain.model.Habit
import app.pequenos.passos.android.domain.rules.HabitSchedule
import app.pequenos.passos.android.ui.theme.PequenosPassosTheme
import app.pequenos.passos.android.ui.theme.PpColors
import java.util.UUID

@Composable
fun HabitsRoute(
    viewModel: HabitsViewModel,
    onNew: () -> Unit,
    onOpen: (UUID) -> Unit,
    onEdit: (UUID) -> Unit,
    /** Modo conta no plano gratuito: leva à assinatura a partir da explicação do limite. */
    onSeePremium: (() -> Unit)? = null,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    HabitsScreen(
        state = state,
        onSeePremium = onSeePremium,
        onNew = onNew,
        onOpen = onOpen,
        onEdit = onEdit,
        onUnarchive = viewModel::unarchive,
        onDismissNotice = viewModel::dismissNotice,
        quick = QuickEditActions(
            onToggleDay = viewModel::quickToggleDay,
            onSetGoal = viewModel::quickSetGoal,
            onDelete = viewModel::delete,
            onDismissError = viewModel::dismissQuickError,
        ),
        selection = SelectionActions(
            onStart = viewModel::startSelecting,
            onCancel = viewModel::cancelSelecting,
            onToggle = viewModel::toggleSelected,
            onDelete = viewModel::deleteSelected,
        ),
    )
}

class QuickEditActions(
    val onToggleDay: (UUID, DayOfWeek) -> Unit = { _, _ -> },
    val onSetGoal: (UUID, String) -> Unit = { _, _ -> },
    val onDelete: (UUID) -> Unit = {},
    val onDismissError: () -> Unit = {},
)

class SelectionActions(
    val onStart: () -> Unit = {},
    val onCancel: () -> Unit = {},
    val onToggle: (UUID) -> Unit = {},
    val onDelete: () -> Unit = {},
)

private val SelectedBackground = Color(0xFFE3E3E0)

@Composable
fun HabitsScreen(
    state: HabitsUiState,
    onNew: () -> Unit,
    onOpen: (UUID) -> Unit,
    onEdit: (UUID) -> Unit,
    onUnarchive: (UUID) -> Unit,
    onDismissNotice: () -> Unit,
    modifier: Modifier = Modifier,
    quick: QuickEditActions = QuickEditActions(),
    selection: SelectionActions = SelectionActions(),
    onSeePremium: (() -> Unit)? = null,
) {
    var showLimit by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var singleDelete by remember { mutableStateOf<Habit?>(null) }
    Box(modifier = modifier.fillMaxSize()) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = if (state.canDelete) 96.dp else 24.dp),
        verticalArrangement = Arrangement.spacedBy(if (state.selecting) 8.dp else 18.dp),
    ) {
        if (state.selecting) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    pluralStringResource(R.plurals.habits_selected_count, state.selectedCount, state.selectedCount),
                    style = MaterialTheme.typography.titleLarge, color = PpColors.BrandDark,
                    modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                )
                TextAction(
                    stringResource(R.string.habits_selecting_cancel), selection.onCancel, PpColors.BrandDark,
                    stringResource(R.string.habits_selecting_cancel),
                )
            }
        } else {
            Row(verticalAlignment = Alignment.Top) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.habits_title), style = MaterialTheme.typography.headlineLarge, color = PpColors.BrandDark)
                    Text(
                        text = stringResource(
                            R.string.habits_subtitle,
                            pluralStringResource(R.plurals.habits_active_count, state.active.size, state.active.size),
                            stringResource(planLabelRes(accountMode = onSeePremium != null)),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = PpColors.TextSecondary,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                if (state.active.isNotEmpty() || state.archived.isNotEmpty()) {
                    TextAction(
                        stringResource(R.string.habits_remove_many), selection.onStart, PpColors.Destructive,
                        stringResource(R.string.habits_remove_many),
                    )
                }
            }

            // O botão continua visível no limite: o toque explica, em vez de a ação sumir.
            WideButton(
                text = stringResource(R.string.habits_new),
                onClick = { if (state.limitReached) showLimit = true else onNew() },
                outlined = state.limitReached,
            )
            if (state.limitReached) NoteCard(limitText(state.activeLimit))
        }

        if (!state.loading && state.active.isEmpty() && state.archived.isEmpty()) {
            EmptyState()
        }

        Column(verticalArrangement = Arrangement.spacedBy(if (state.selecting) 8.dp else 12.dp)) {
            state.active.forEach { habit ->
                if (state.selecting) {
                    SelectableHabitCard(habit, habit.id in state.selected) { selection.onToggle(habit.id) }
                } else {
                    HabitCard(
                        habit, onOpen = { onOpen(habit.id) }, onEdit = { onEdit(habit.id) },
                        quick = QuickEdit(
                            error = state.quickError?.takeIf { it.habitId == habit.id }?.error,
                            onToggleDay = { quick.onToggleDay(habit.id, it) },
                            onSetGoal = { quick.onSetGoal(habit.id, it) },
                            onRemove = { singleDelete = habit },
                            onDismissError = quick.onDismissError,
                        ),
                    )
                }
            }
        }

        if (state.archived.isNotEmpty()) {
            Column {
                Text(stringResource(R.string.habits_archived_title), style = MaterialTheme.typography.titleMedium, color = PpColors.BrandDark)
                Text(
                    stringResource(R.string.habits_archived_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = PpColors.TextSecondary,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(if (state.selecting) 8.dp else 12.dp)) {
                state.archived.forEach { habit ->
                    if (state.selecting) {
                        SelectableHabitCard(habit, habit.id in state.selected) { selection.onToggle(habit.id) }
                    } else {
                        HabitCard(habit, onOpen = { onOpen(habit.id) }, onReactivate = { onUnarchive(habit.id) })
                    }
                }
            }
        }
    }
    if (state.canDelete) {
        ExtendedFloatingActionButton(
            onClick = { confirmDelete = true },
            containerColor = PpColors.Destructive,
            contentColor = PpColors.PageBackground,
            modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp).defaultMinSize(minHeight = 52.dp),
        ) {
            Text(
                pluralStringResource(R.plurals.habits_delete_action, state.selectedCount, state.selectedCount),
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
    }

    if (confirmDelete && state.canDelete) {
        DeleteConfirmDialog(
            count = state.selectedCount,
            onConfirm = { confirmDelete = false; selection.onDelete() },
            onDismiss = { confirmDelete = false },
        )
    }
    singleDelete?.let { habit ->
        DeleteConfirmDialog(
            count = 1,
            onConfirm = { singleDelete = null; quick.onDelete(habit.id) },
            onDismiss = { singleDelete = null },
        )
    }

    if (showLimit) {
        InfoDialog(
            title = stringResource(R.string.habits_limit_title),
            text = limitText(state.activeLimit, accountMode = onSeePremium != null),
            onDismiss = { showLimit = false },
            // O Premium só é oferecido a quem ainda está no gratuito.
            actionLabel = onSeePremium?.takeIf { state.activeLimit <= 1 }?.let { stringResource(R.string.limit_see_premium) },
            onAction = { showLimit = false; onSeePremium?.invoke() },
        )
    }
    state.notice?.let { notice ->
        InfoDialog(
            title = null,
            text = stringResource(noticeText(notice)),
            onDismiss = onDismissNotice,
        )
    }
}

@Composable
private fun DeleteConfirmDialog(count: Int, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(pluralStringResource(R.plurals.habits_delete_confirm_title, count, count)) },
        text = { Text(stringResource(R.string.habits_delete_confirm_body)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(pluralStringResource(R.plurals.habits_delete_action, count, count), color = PpColors.Destructive)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
        containerColor = PpColors.Surface,
    )
}

/** Modo "Remover vários": card compacto; tocar no card inteiro seleciona (sem checkbox ou radio). */
@Composable
private fun SelectableHabitCard(habit: Habit, selected: Boolean, onToggle: () -> Unit) {
    val description = stringResource(if (selected) R.string.habit_selected_description else R.string.habit_select_description, habit.name)
    Row(
        modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large)
            .background(if (selected) SelectedBackground else PpColors.Surface, MaterialTheme.shapes.large)
            .border(1.dp, PpColors.CardBorder, MaterialTheme.shapes.large)
            .semantics { this.selected = selected; contentDescription = description }
            .clickable(role = Role.Button, onClick = onToggle)
            .defaultMinSize(minHeight = 56.dp).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CategoryBadge(HabitSchedule.categoryKind(habit.category))
        Text(
            habit.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
            textDecoration = if (selected) TextDecoration.LineThrough else TextDecoration.None,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
internal fun limitText(limit: Int, accountMode: Boolean = false): String =
    if (accountMode && limit <= 1) stringResource(R.string.habits_limit_note_free_account, limit)
    else pluralStringResource(R.plurals.habits_limit_note, limit, limit)

internal fun planLabelRes(accountMode: Boolean): Int =
    if (accountMode) R.string.plan_free_account else R.string.plan_free_no_account

internal fun noticeText(notice: HabitsNotice): Int = when (notice) {
    HabitsNotice.LIMIT_REACHED_ON_REACTIVATE -> R.string.habit_notice_reactivate_limit
    HabitsNotice.NOT_FOUND -> R.string.habit_notice_not_found
}

@Composable
internal fun InfoDialog(
    title: String?,
    text: String,
    onDismiss: () -> Unit,
    /** Ação opcional além de "Entendi" (por exemplo, ver o Premium). */
    actionLabel: String? = null,
    onAction: () -> Unit = {},
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = title?.let { { Text(it) } },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.habit_notice_ok)) } },
        dismissButton = actionLabel?.let { label -> { TextButton(onClick = onAction) { Text(label, color = PpColors.BrandDark) } } },
        containerColor = PpColors.Surface,
    )
}

@Composable
private fun EmptyState() {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(stringResource(R.string.habits_empty_title), style = MaterialTheme.typography.titleMedium, color = PpColors.BrandDark)
        Text(stringResource(R.string.habits_empty_body), style = MaterialTheme.typography.bodyMedium, color = PpColors.TextSecondary)
    }
}

/** Card de hábito. Toda a área abre o detalhe; "Editar" (ativos) e "Reativar" (arquivados) são ações próprias. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HabitCard(
    habit: Habit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    onEdit: (() -> Unit)? = null,
    onReactivate: (() -> Unit)? = null,
    quick: QuickEdit? = null,
) {
    val openLabel = stringResource(R.string.habit_open_description, habit.name)
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = PpColors.Surface),
        border = BorderStroke(1.dp, PpColors.CardBorder),
        modifier = modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = openLabel, onClick = onOpen),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CategoryBadge(HabitSchedule.categoryKind(habit.category))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        habit.name,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        HabitLabels.goal(habit).ifEmpty { stringResource(R.string.habit_no_goal) },
                        style = MaterialTheme.typography.bodySmall,
                        color = PpColors.TextSecondary,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                if (onEdit != null) {
                    SmallOutlinedAction(
                        text = stringResource(R.string.habit_edit),
                        description = stringResource(R.string.habit_edit_description, habit.name),
                        onClick = onEdit,
                    )
                }
                if (onReactivate != null) {
                    SmallOutlinedAction(
                        text = stringResource(R.string.habit_reactivate),
                        description = stringResource(R.string.habit_reactivate_description, habit.name),
                        onClick = onReactivate,
                    )
                }
            }
            if (quick == null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    InfoTag(HabitLabels.days(habit))
                    val reminder = habit.reminderTime
                    if (habit.reminderEnabled && reminder != null) {
                        InfoTag(stringResource(R.string.habit_reminder_chip, HabitLabels.time(reminder)))
                    }
                }
            } else {
                QuickEditControls(habit, quick)
            }
        }
    }
}

/** Ações da edição rápida de um card ativo. */
class QuickEdit(
    val error: FieldError?,
    val onToggleDay: (DayOfWeek) -> Unit,
    val onSetGoal: (String) -> Unit,
    val onRemove: () -> Unit,
    val onDismissError: () -> Unit,
)

/** Dias da semana e meta ajustáveis no próprio card, mais o lembrete e a ação de remover. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickEditControls(habit: Habit, quick: QuickEdit) {
    val days = HabitSchedule.activeDays(habit)
    // Reinicia o texto quando o valor salvo muda; o que foi digitado fica até salvar.
    val saved = habit.goal?.stripTrailingZeros()?.toPlainString().orEmpty()
    var goalText by remember(habit.id, saved) { mutableStateOf(saved) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
            HabitLabels.orderedDays.forEach { day ->
                DayToggle(day, day in days) { quick.onToggleDay(day) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val goalError = quick.error == FieldError.GOAL_INVALID
            OutlinedTextField(
                value = goalText,
                onValueChange = { goalText = it; if (quick.error != null) quick.onDismissError() },
                label = { Text(stringResource(R.string.habits_quick_goal_label)) },
                suffix = habit.unit?.takeIf { it.isNotBlank() }?.let { { Text(it) } },
                singleLine = true, isError = goalError,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { quick.onSetGoal(goalText) }),
                colors = fieldColors(),
                modifier = Modifier.weight(1f).defaultMinSize(minHeight = 56.dp)
                    .semantics { contentDescription = "Meta de ${habit.name}" },
            )
            SmallOutlinedAction(
                text = stringResource(R.string.habits_quick_goal_save),
                description = stringResource(R.string.habits_quick_goal_description, habit.name),
                onClick = { quick.onSetGoal(goalText) },
            )
        }
        when (quick.error) {
            FieldError.GOAL_INVALID -> ErrorLine(stringResource(R.string.error_goal_invalid))
            FieldError.NO_DAYS_SELECTED -> ErrorLine(stringResource(R.string.error_no_days))
            null -> {}
            else -> ErrorLine(stringResource(R.string.error_generic))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val reminder = habit.reminderTime
            if (habit.reminderEnabled && reminder != null) {
                InfoTag(stringResource(R.string.habit_reminder_chip, HabitLabels.time(reminder)))
            }
            Box(Modifier.weight(1f))
            TextAction(
                stringResource(R.string.habit_remove), quick.onRemove, PpColors.Destructive,
                stringResource(R.string.habit_remove_description, habit.name),
            )
        }
    }
}

@Composable
private fun ErrorLine(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = PpColors.Destructive, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}

@Preview(showBackground = true, widthDp = 390)
@Composable
private fun HabitsScreenPreview() {
    PequenosPassosTheme {
        HabitsScreen(
            state = HabitsUiState(loading = false, activeLimit = 1),
            onNew = {}, onOpen = {}, onEdit = {}, onUnarchive = {}, onDismissNotice = {},
        )
    }
}
