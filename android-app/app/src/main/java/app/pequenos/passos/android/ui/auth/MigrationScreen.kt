package app.pequenos.passos.android.ui.auth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pequenos.passos.android.R
import app.pequenos.passos.android.data.migration.ActiveChoice
import app.pequenos.passos.android.ui.habits.WideButton
import app.pequenos.passos.android.ui.theme.PpColors
import app.pequenos.passos.android.ui.theme.PpShapes

/** Pergunta, depois de entrar, se os dados feitos sem conta vão para a conta; explica cada escolha antes de confirmar. */
@Composable
fun MigrationRoute(viewModel: MigrationViewModel, onFinished: () -> Unit) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(s.finished) { if (s.finished) onFinished() }
    Column(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 32.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            stringResource(R.string.migration_title), style = MaterialTheme.typography.headlineMedium, color = PpColors.BrandDark,
            modifier = Modifier.semantics { heading() },
        )
        val offer = s.offer
        when {
            s.loading -> Text(stringResource(R.string.migration_loading), style = MaterialTheme.typography.bodyMedium, color = PpColors.TextSecondary)
            offer == null -> {
                FormMessage(stringResource(R.string.migration_failed), error = true)
                WideButton(stringResource(R.string.migration_retry), viewModel::load)
                WideButton(stringResource(R.string.migration_decline), viewModel::decline, outlined = true)
            }
            else -> {
                Text(
                    stringResource(R.string.migration_summary, offer.habitCount, offer.logCount),
                    style = MaterialTheme.typography.bodyMedium, color = PpColors.TextLabel,
                )
                Text(stringResource(R.string.migration_explain_accept), style = MaterialTheme.typography.bodyMedium, color = PpColors.TextSecondary)
                if (offer.needsChoice) {
                    Text(stringResource(R.string.migration_choice_title), style = MaterialTheme.typography.titleSmall, color = PpColors.BrandDark)
                    ChoiceRow(
                        stringResource(R.string.migration_choice_local, offer.localActive?.name.orEmpty()),
                        s.choice == ActiveChoice.LOCAL,
                    ) { viewModel.onChoice(ActiveChoice.LOCAL) }
                    ChoiceRow(
                        stringResource(R.string.migration_choice_account, offer.accountActive?.name.orEmpty()),
                        s.choice == ActiveChoice.ACCOUNT,
                    ) { viewModel.onChoice(ActiveChoice.ACCOUNT) }
                    Text(stringResource(R.string.migration_choice_note), style = MaterialTheme.typography.bodySmall, color = PpColors.TextSecondary)
                }
                Text(stringResource(R.string.migration_limits_note), style = MaterialTheme.typography.bodySmall, color = PpColors.TextSecondary)
                Text(stringResource(R.string.migration_explain_decline), style = MaterialTheme.typography.bodyMedium, color = PpColors.TextSecondary)
                if (s.failed) FormMessage(stringResource(R.string.migration_failed), error = true)
                WideButton(
                    stringResource(if (s.busy) R.string.migration_busy else R.string.migration_confirm), viewModel::confirm,
                    enabled = s.canConfirm,
                )
                WideButton(stringResource(R.string.migration_decline), viewModel::decline, enabled = !s.busy, outlined = true)
            }
        }
    }
}

@Composable
private fun ChoiceRow(label: String, selected: Boolean, onClick: () -> Unit) {
    val border = if (selected) PpColors.BrandDark else PpColors.ControlBorder
    Text(
        label, style = MaterialTheme.typography.bodyMedium, color = if (selected) PpColors.BrandDark else PpColors.TextLabel,
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).clip(PpShapes.Field)
            .background(if (selected) PpColors.SageLight else PpColors.Surface, PpShapes.Field)
            .border(BorderStroke(1.5.dp, border), PpShapes.Field)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    )
}
