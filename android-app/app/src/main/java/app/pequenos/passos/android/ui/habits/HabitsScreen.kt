package app.pequenos.passos.android.ui.habits

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    HabitsScreen(
        state = state,
        onNew = onNew,
        onOpen = onOpen,
        onEdit = onEdit,
        onUnarchive = viewModel::unarchive,
        onDismissNotice = viewModel::dismissNotice,
    )
}

@Composable
fun HabitsScreen(
    state: HabitsUiState,
    onNew: () -> Unit,
    onOpen: (UUID) -> Unit,
    onEdit: (UUID) -> Unit,
    onUnarchive: (UUID) -> Unit,
    onDismissNotice: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showLimit by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Column {
            Text(stringResource(R.string.habits_title), style = MaterialTheme.typography.headlineLarge, color = PpColors.BrandDark)
            Text(
                text = stringResource(
                    R.string.habits_subtitle,
                    pluralStringResource(R.plurals.habits_active_count, state.active.size, state.active.size),
                    stringResource(R.string.plan_free_no_account),
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = PpColors.TextSecondary,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        // O botão continua visível no limite: o toque explica, em vez de a ação sumir.
        WideButton(
            text = stringResource(R.string.habits_new),
            onClick = { if (state.limitReached) showLimit = true else onNew() },
            outlined = state.limitReached,
        )
        if (state.limitReached) NoteCard(limitText(state.activeLimit))

        if (!state.loading && state.active.isEmpty() && state.archived.isEmpty()) {
            EmptyState()
        }

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            state.active.forEach { habit ->
                HabitCard(habit, onOpen = { onOpen(habit.id) }, onEdit = { onEdit(habit.id) })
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
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                state.archived.forEach { habit ->
                    HabitCard(habit, onOpen = { onOpen(habit.id) }, onReactivate = { onUnarchive(habit.id) })
                }
            }
        }
    }

    if (showLimit) {
        InfoDialog(
            title = stringResource(R.string.habits_limit_title),
            text = limitText(state.activeLimit),
            onDismiss = { showLimit = false },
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
internal fun limitText(limit: Int): String =
    if (limit == 1) stringResource(R.string.habits_limit_note, limit) else stringResource(R.string.habits_limit_note_many, limit)

internal fun noticeText(notice: HabitsNotice): Int = when (notice) {
    HabitsNotice.LIMIT_REACHED_ON_REACTIVATE -> R.string.habit_notice_reactivate_limit
    HabitsNotice.NOT_FOUND -> R.string.habit_notice_not_found
}

@Composable
internal fun InfoDialog(title: String?, text: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = title?.let { { Text(it) } },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.habit_notice_ok)) } },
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
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                InfoTag(HabitLabels.days(habit))
                val reminder = habit.reminderTime
                if (habit.reminderEnabled && reminder != null) {
                    InfoTag(stringResource(R.string.habit_reminder_chip, HabitLabels.time(reminder)))
                }
            }
        }
    }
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
