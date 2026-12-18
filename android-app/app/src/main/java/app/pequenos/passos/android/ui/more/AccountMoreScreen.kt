package app.pequenos.passos.android.ui.more

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.pequenos.passos.android.R
import app.pequenos.passos.android.data.sync.SyncStatus
import app.pequenos.passos.android.ui.auth.AccessField
import app.pequenos.passos.android.ui.auth.FieldError
import app.pequenos.passos.android.ui.habits.TextAction
import app.pequenos.passos.android.ui.habits.WideButton
import app.pequenos.passos.android.ui.theme.PpColors
import app.pequenos.passos.android.ui.theme.PpShapes
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

private val LastSyncFormat: DateTimeFormatter =
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).withLocale(Locale.forLanguageTag("pt-BR"))
private val DayFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM", Locale.forLanguageTag("pt-BR"))

/** Estado da sincronização, "Sincronizar agora" e a lista de pendências. */
@Composable
fun AccountSyncSection(state: AccountMoreState, onSyncNow: () -> Unit, onSignIn: () -> Unit, onDismissIssue: (Long) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(
            modifier = Modifier.fillMaxWidth().clip(PpShapes.GroupedList).background(PpColors.Surface, PpShapes.GroupedList)
                .border(1.dp, PpColors.CardBorder, PpShapes.GroupedList).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(stringResource(R.string.account_sync_title), style = MaterialTheme.typography.titleSmall, color = PpColors.BrandDark)
            Text(syncHeadline(state.status), style = MaterialTheme.typography.bodyMedium, color = PpColors.TextPrimary)
            val last = state.lastSyncAt?.let { formatLast(it) }
            Text(
                if (last != null) stringResource(R.string.account_sync_last, last) else stringResource(R.string.account_sync_never),
                style = MaterialTheme.typography.bodySmall, color = PpColors.TextSecondary,
            )
            WideButton(
                stringResource(if (state.syncing) R.string.account_syncing else R.string.account_sync_now), onSyncNow,
                enabled = !state.syncing && state.status != SyncStatus.SessionExpired, outlined = true,
            )
            if (state.status == SyncStatus.SessionExpired) {
                WideButton(stringResource(R.string.account_sign_in_again), onSignIn)
            }
        }
        if (state.issues.isNotEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth().clip(PpShapes.Card).background(PpColors.NoticeBackground, PpShapes.Card).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(stringResource(R.string.account_issues_title), style = MaterialTheme.typography.titleSmall, color = PpColors.BrandDark)
                Text(stringResource(R.string.account_issues_intro), style = MaterialTheme.typography.bodySmall, color = PpColors.TextLabel)
                state.issues.forEach { IssueRow(it, onDismissIssue) }
            }
        }
    }
}

@Composable
private fun syncHeadline(status: SyncStatus): String = when (status) {
    SyncStatus.NoAccount, is SyncStatus.Synced -> stringResource(R.string.account_sync_synced)
    is SyncStatus.Pending -> pluralStringResource(R.plurals.account_sync_pending, status.count, status.count)
    SyncStatus.Unavailable -> stringResource(R.string.account_sync_unavailable)
    SyncStatus.SessionExpired -> stringResource(R.string.account_sync_expired)
}

private fun formatLast(instant: Instant): String = LastSyncFormat.format(instant.atZone(ZoneId.systemDefault()))

@Composable
private fun IssueRow(issue: SyncIssue, onDismiss: (Long) -> Unit) {
    val title = when {
        issue.isHabit -> issue.habitName?.let { stringResource(R.string.account_issue_habit, it) } ?: stringResource(R.string.account_issue_habit_unknown)
        else -> issue.logDate?.let { stringResource(R.string.account_issue_log, DayFormat.format(it)) } ?: stringResource(R.string.account_issue_log_unknown)
    }
    val message = stringResource(
        when (issue.kind) {
            IssueKind.CONFLICT -> R.string.account_issue_conflict
            IssueKind.LIMIT -> R.string.account_issue_limit
            IssueKind.REMOVED -> R.string.account_issue_removed
            IssueKind.OTHER -> R.string.account_issue_other
        },
    )
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { }, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = PpColors.TextPrimary)
            Text(message, style = MaterialTheme.typography.bodySmall, color = PpColors.TextLabel)
        }
        TextAction(
            stringResource(R.string.account_issue_dismiss), { onDismiss(issue.id) }, PpColors.BrandDark,
            stringResource(R.string.account_issue_dismiss_description, title),
        )
    }
}

/** Grupo "Conta": sair e excluir. */
@Composable
fun AccountActionsSection(state: AccountMoreState, onSignOut: () -> Unit, onDelete: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().clip(PpShapes.GroupedList).background(PpColors.Surface, PpShapes.GroupedList)
            .border(1.dp, PpColors.CardBorder, PpShapes.GroupedList).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(R.string.account_group), style = MaterialTheme.typography.titleSmall, color = PpColors.BrandDark)
        if (state.exitFailed) FieldError(stringResource(R.string.account_exit_failed))
        WideButton(stringResource(R.string.account_sign_out), onSignOut, enabled = !state.busy, outlined = true)
        TextAction(stringResource(R.string.account_delete), onDelete, PpColors.Destructive, stringResource(R.string.account_delete))
    }
}

/** Confirmações de sair (com aviso das alterações não sincronizadas) e de excluir a conta (com senha). */
@Composable
fun AccountExitDialogs(state: AccountMoreState, vm: AccountMoreViewModel) {
    when (state.dialog) {
        ExitDialog.NONE -> Unit
        ExitDialog.SIGN_OUT -> AlertDialog(
            onDismissRequest = vm::cancelDialog,
            title = { Text(stringResource(R.string.account_sign_out_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.unsynced > 0) {
                        Text(pluralStringResource(R.plurals.account_sign_out_pending, state.unsynced, state.unsynced))
                    }
                    Text(stringResource(R.string.account_sign_out_body))
                }
            },
            confirmButton = {
                TextButton(onClick = vm::confirmSignOut, enabled = !state.busy) {
                    Text(
                        stringResource(if (state.unsynced > 0) R.string.account_sign_out_anyway else R.string.account_sign_out_confirm),
                        color = if (state.unsynced > 0) PpColors.Destructive else PpColors.BrandDark,
                    )
                }
            },
            dismissButton = {
                Row {
                    if (state.unsynced > 0) {
                        TextButton(onClick = vm::syncNow, enabled = !state.syncing && !state.busy) {
                            Text(stringResource(if (state.syncing) R.string.account_syncing else R.string.account_sync_now))
                        }
                    }
                    TextButton(onClick = vm::cancelDialog, enabled = !state.busy) { Text(stringResource(R.string.cancel)) }
                }
            },
            containerColor = PpColors.Surface,
        )
        ExitDialog.DELETE -> {
            var password by rememberSaveable { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = vm::cancelDialog,
                title = { Text(stringResource(R.string.account_delete_title)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(stringResource(R.string.account_delete_body))
                        AccessField(
                            stringResource(R.string.account_delete_password), password, { password = it }, password = true,
                            imeAction = androidx.compose.ui.text.input.ImeAction.Done, onDone = { vm.confirmDelete(password) },
                            error = state.deleteError?.let { stringResource(deleteErrorRes(it)) },
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = { vm.confirmDelete(password) }, enabled = !state.busy) {
                        Text(stringResource(R.string.account_delete_confirm), color = PpColors.Destructive)
                    }
                },
                dismissButton = { TextButton(onClick = vm::cancelDialog, enabled = !state.busy) { Text(stringResource(R.string.cancel)) } },
                containerColor = PpColors.Surface,
            )
        }
    }
}

@androidx.annotation.StringRes
private fun deleteErrorRes(error: DeleteError): Int = when (error) {
    DeleteError.WRONG_PASSWORD -> R.string.account_delete_error_password
    DeleteError.NETWORK -> R.string.account_delete_error_network
    DeleteError.SESSION_EXPIRED -> R.string.account_delete_error_expired
    DeleteError.GENERIC -> R.string.account_delete_error_generic
}
