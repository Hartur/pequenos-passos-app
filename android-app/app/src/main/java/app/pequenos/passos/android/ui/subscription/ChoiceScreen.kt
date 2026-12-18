package app.pequenos.passos.android.ui.subscription

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pequenos.passos.android.R
import app.pequenos.passos.android.domain.rules.HabitSchedule
import app.pequenos.passos.android.ui.auth.FormMessage
import app.pequenos.passos.android.ui.habits.CategoryBadge
import app.pequenos.passos.android.ui.habits.TextAction
import app.pequenos.passos.android.ui.habits.WideButton
import app.pequenos.passos.android.ui.theme.PpColors
import app.pequenos.passos.android.ui.theme.PpShapes

private val ShortDate: java.time.format.DateTimeFormatter = java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy")

/**
 * Tela bloqueante depois do fim do premium: a pessoa escolhe 1 hábito para seguir no gratuito. Linguagem neutra:
 * nada é cobrado nem apagado agora, e os demais ficam guardados por 3 meses.
 */
@Composable
fun ChoiceRoute(viewModel: ChoiceViewModel, onSubscribeAgain: () -> Unit, onSignIn: () -> Unit, onRequestData: () -> Unit) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    Column(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 32.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            stringResource(R.string.choice_title), style = MaterialTheme.typography.headlineMedium, color = PpColors.BrandDark,
            modifier = Modifier.semantics { heading() },
        )
        Text(stringResource(R.string.choice_intro), style = MaterialTheme.typography.bodyMedium, color = PpColors.TextLabel)
        FormMessage(
            s.info?.removalAt?.let { stringResource(R.string.choice_notice_until, formatLongDate(it)) } ?: stringResource(R.string.choice_notice),
            error = false,
        )
        when {
            s.loading -> Text(stringResource(R.string.choice_loading), style = MaterialTheme.typography.bodyMedium, color = PpColors.TextSecondary)
            s.loadError != null -> {
                FormMessage(stringResource(errorRes(s.loadError!!, load = true)), error = true)
                WideButton(stringResource(R.string.choice_retry), viewModel::load, outlined = true)
            }
            s.chosen -> Text(stringResource(R.string.choice_updating), style = MaterialTheme.typography.bodyMedium, color = PpColors.TextSecondary)
            else -> {
                s.info?.candidates?.forEach { c ->
                    CandidateRow(c, c.id == s.selected) { viewModel.select(c.id) }
                }
                s.saveError?.let { FormMessage(stringResource(errorRes(it, load = false)), error = true) }
                WideButton(stringResource(R.string.choice_confirm), viewModel::askConfirm, enabled = s.candidate != null && !s.saving)
            }
        }
        if (s.loadError == ChoiceError.SESSION_EXPIRED || s.saveError == ChoiceError.SESSION_EXPIRED) {
            WideButton(stringResource(R.string.account_sign_in_again), onSignIn)
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.choice_other_title), style = MaterialTheme.typography.titleSmall, color = PpColors.BrandDark)
            Text(stringResource(R.string.choice_other_body), style = MaterialTheme.typography.bodySmall, color = PpColors.TextSecondary)
            WideButton(stringResource(R.string.choice_subscribe_again), onSubscribeAgain, outlined = true)
            TextAction(stringResource(R.string.choice_request_data), onRequestData, PpColors.BrandDark, stringResource(R.string.choice_request_data))
            TextAction(stringResource(R.string.account_sign_out), viewModel::requestSignOut, PpColors.BrandDark, stringResource(R.string.account_sign_out))
        }
    }
    s.candidate?.let { candidate ->
        if (s.confirming) {
            AlertDialog(
                onDismissRequest = viewModel::dismissConfirm,
                title = { Text(stringResource(R.string.choice_confirm_title, candidate.name)) },
                text = { Text(stringResource(R.string.choice_confirm_body)) },
                confirmButton = {
                    TextButton(onClick = viewModel::confirm, enabled = !s.saving) { Text(stringResource(R.string.choice_confirm_keep), color = PpColors.BrandDark) }
                },
                dismissButton = { TextButton(onClick = viewModel::dismissConfirm, enabled = !s.saving) { Text(stringResource(R.string.cancel)) } },
                containerColor = PpColors.Surface,
            )
        }
    }
    if (s.signOutDialog) {
        AlertDialog(
            onDismissRequest = viewModel::dismissSignOut,
            title = { Text(stringResource(R.string.account_sign_out_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (s.unsynced > 0) Text(pluralStringResource(R.plurals.account_sign_out_pending, s.unsynced, s.unsynced))
                    Text(stringResource(R.string.account_sign_out_body))
                }
            },
            confirmButton = {
                TextButton(onClick = viewModel::confirmSignOut) {
                    Text(
                        stringResource(if (s.unsynced > 0) R.string.account_sign_out_anyway else R.string.account_sign_out_confirm),
                        color = if (s.unsynced > 0) PpColors.Destructive else PpColors.BrandDark,
                    )
                }
            },
            dismissButton = { TextButton(onClick = viewModel::dismissSignOut) { Text(stringResource(R.string.cancel)) } },
            containerColor = PpColors.Surface,
        )
    }
}

@Composable
private fun CandidateRow(candidate: ChoiceCandidate, selected: Boolean, onClick: () -> Unit) {
    val border = if (selected) PpColors.BrandDark else PpColors.ControlBorder
    Row(
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 64.dp).clip(PpShapes.Field)
            .background(if (selected) PpColors.SageLight else PpColors.Surface, PpShapes.Field)
            .border(BorderStroke(1.5.dp, border), PpShapes.Field)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CategoryBadge(HabitSchedule.categoryKind(candidate.category))
        Column(Modifier.weight(1f)) {
            Text(candidate.name, style = MaterialTheme.typography.titleSmall, color = if (selected) PpColors.BrandDark else PpColors.TextPrimary)
            val last = candidate.lastLogDate?.let { stringResource(R.string.choice_last_log, ShortDate.format(it)) } ?: stringResource(R.string.choice_no_log)
            Text(last, style = MaterialTheme.typography.bodySmall, color = PpColors.TextSecondary)
        }
    }
}

@androidx.annotation.StringRes
private fun errorRes(error: ChoiceError, load: Boolean): Int = when (error) {
    ChoiceError.NETWORK -> if (load) R.string.choice_error_load_network else R.string.choice_error_save_network
    ChoiceError.SESSION_EXPIRED -> R.string.choice_error_expired
    ChoiceError.GENERIC -> if (load) R.string.choice_error_load else R.string.choice_error_save
}
