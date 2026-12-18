package app.pequenos.passos.android.ui.habits

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pequenos.passos.android.R
import app.pequenos.passos.android.domain.model.HabitLog
import app.pequenos.passos.android.domain.rules.HabitSchedule
import app.pequenos.passos.android.ui.theme.PpColors

@Composable
fun HabitDetailRoute(viewModel: HabitDetailViewModel, onBack: () -> Unit, onEdit: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    HabitDetailScreen(
        state = state,
        onBack = onBack,
        onEdit = onEdit,
        onArchive = viewModel::archive,
        onUnarchive = viewModel::unarchive,
        onDismissNotice = viewModel::dismissNotice,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HabitDetailScreen(
    state: HabitDetailUiState,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onArchive: () -> Unit,
    onUnarchive: () -> Unit,
    onDismissNotice: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var confirmArchive by rememberSaveable { mutableStateOf(false) }
    val habit = state.habit
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        TextAction(
            text = "‹ " + stringResource(R.string.habit_back_to_habits),
            onClick = onBack,
            color = PpColors.BrandDark,
            description = stringResource(R.string.habit_back_description),
        )
        when {
            state.loading -> Text(stringResource(R.string.habit_loading), color = PpColors.TextSecondary)
            habit == null -> Text(stringResource(R.string.habit_not_found_title), style = MaterialTheme.typography.titleMedium)
            else -> {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CategoryBadge(HabitSchedule.categoryKind(habit.category))
                    Column(Modifier.weight(1f)) {
                        Text(habit.name, style = MaterialTheme.typography.headlineMedium, color = PpColors.BrandDark)
                        Text(
                            HabitLabels.goal(habit).ifEmpty { stringResource(R.string.habit_no_goal) },
                            style = MaterialTheme.typography.bodyMedium,
                            color = PpColors.TextSecondary,
                        )
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    InfoTag(HabitLabels.days(habit))
                    habit.reminderTime?.takeIf { habit.reminderEnabled }?.let {
                        InfoTag(stringResource(R.string.habit_reminder_chip, HabitLabels.time(it)))
                    }
                    if (habit.isArchived) InfoTag(stringResource(R.string.habit_archived_chip))
                }
                if (habit.isArchived) NoteCard(stringResource(R.string.habit_archived_note))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SmallOutlinedAction(
                        stringResource(R.string.habit_edit),
                        stringResource(R.string.habit_edit_description, habit.name),
                        onEdit,
                    )
                    if (habit.isArchived) {
                        SmallOutlinedAction(
                            stringResource(R.string.habit_reactivate),
                            stringResource(R.string.habit_reactivate_description, habit.name),
                            onUnarchive,
                        )
                    } else {
                        SmallOutlinedAction(
                            stringResource(R.string.habit_archive),
                            stringResource(R.string.habit_archive),
                            { confirmArchive = true },
                        )
                    }
                }
                Text(stringResource(R.string.habit_history_title), style = MaterialTheme.typography.titleMedium, color = PpColors.BrandDark)
                if (state.history.isEmpty()) {
                    Text(stringResource(R.string.habit_history_empty), style = MaterialTheme.typography.bodyMedium, color = PpColors.TextSecondary)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        state.history.forEach { LogRow(it, habit.unit) }
                    }
                }
            }
        }
    }

    if (confirmArchive) {
        AlertDialog(
            onDismissRequest = { confirmArchive = false },
            title = { Text(stringResource(R.string.habit_archive_confirm_title)) },
            text = { Text(stringResource(R.string.habit_archive_confirm_body)) },
            confirmButton = {
                TextButton(onClick = { confirmArchive = false; onArchive() }) {
                    Text(stringResource(R.string.habit_archive_confirm_action))
                }
            },
            dismissButton = { TextButton(onClick = { confirmArchive = false }) { Text(stringResource(R.string.cancel)) } },
            containerColor = PpColors.Surface,
        )
    }
    state.notice?.let { InfoDialog(null, stringResource(noticeText(it)), onDismissNotice) }
}

/** Um registro: data, estado e, se houver, quantidade, duração e observação. Dado ausente simplesmente não aparece. */
@Composable
private fun LogRow(log: HabitLog, unit: String?) {
    Card(
        shape = MaterialTheme.shapes.small,
        colors = CardDefaults.cardColors(containerColor = PpColors.Surface),
        border = BorderStroke(1.dp, PpColors.CardBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text(HabitLabels.date(log.date), style = MaterialTheme.typography.bodyMedium)
                Text(HabitLabels.status(log.status), style = MaterialTheme.typography.labelMedium, color = PpColors.TextLabel)
            }
            val details = listOfNotNull(
                log.quantity?.let { HabitLabels.quantity(it, unit) },
                log.durationMinutes?.let { "$it min" },
            )
            if (details.isNotEmpty()) {
                Text(details.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = PpColors.TextSecondary)
            }
            log.observation?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = PpColors.TextSecondary) }
        }
    }
}
