package app.pequenos.passos.android.ui.today

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pequenos.passos.android.R
import app.pequenos.passos.android.domain.model.LogStatus
import app.pequenos.passos.android.domain.rules.FieldError
import app.pequenos.passos.android.ui.habits.HabitLabels
import app.pequenos.passos.android.ui.habits.NoteCard
import app.pequenos.passos.android.ui.habits.fieldColors
import app.pequenos.passos.android.ui.theme.PpColors
import app.pequenos.passos.android.ui.theme.PpShapes
import java.time.LocalDate

/**
 * Complementação ("Detalhar"): quantidade na unidade da meta, prévia da barra, opções que acompanham a quantidade e
 * observação. Salvar atualiza o registro do dia (a complementação não consome o limite).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailSheet(
    sheet: DetailSheetState,
    today: LocalDate,
    onDismiss: () -> Unit,
    onQuantity: (String) -> Unit,
    onStep: (Int) -> Unit,
    onChoose: (ResultChoice) -> Unit,
    onObservation: (String) -> Unit,
    onSave: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = PpColors.Surface,
        shape = PpShapes.BottomSheetTop,
        dragHandle = {
            Box(
                Modifier.padding(top = 12.dp, bottom = 4.dp).size(width = 40.dp, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp)).background(PpColors.ControlBorder),
            )
        },
    ) {
        val habit = sheet.habit
        val status = sheet.status
        Column(
            modifier = Modifier.fillMaxWidth().imePadding().navigationBarsPadding().verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column {
                Text(habit.name, style = MaterialTheme.typography.titleLarge, color = PpColors.BrandDark, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    TodayLabels.sheetSubtitle(sheet.date, today, HabitLabels.goal(habit)),
                    style = MaterialTheme.typography.bodyMedium, color = PpColors.TextSecondary,
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.sheet_quantity_label), style = MaterialTheme.typography.labelMedium, color = PpColors.BrandDark)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StepButton("−", stringResource(R.string.sheet_decrease)) { onStep(-1) }
                    val quantityDescription = habit.unit?.let { stringResource(R.string.sheet_quantity_description, it) }
                        ?: stringResource(R.string.sheet_quantity_description_plain)
                    OutlinedTextField(
                        value = sheet.quantityText,
                        onValueChange = onQuantity,
                        singleLine = true,
                        isError = sheet.quantityInvalid || FieldError.QUANTITY_INVALID in sheet.errors,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        textStyle = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.Bold, color = PpColors.BrandDark, textAlign = TextAlign.End),
                        suffix = habit.unit?.let { { Text(it, style = MaterialTheme.typography.bodyMedium, color = PpColors.TextSecondary) } },
                        shape = PpShapes.PrimaryButton,
                        colors = fieldColors(),
                        modifier = Modifier.weight(1f).semantics { contentDescription = quantityDescription },
                    )
                    StepButton("+", stringResource(R.string.sheet_increase)) { onStep(1) }
                }
                if (sheet.quantityInvalid || FieldError.QUANTITY_INVALID in sheet.errors) {
                    Text(stringResource(R.string.sheet_quantity_invalid), style = MaterialTheme.typography.bodySmall, color = PpColors.Destructive)
                }
                if (habit.goal != null) {
                    Box(modifier = Modifier.fillMaxWidth().height(8.dp).clip(PpShapes.ProgressBar).background(PpColors.SurfaceSecondary)) {
                        Box(
                            modifier = Modifier.fillMaxWidth(sheet.percent / 100f).height(8.dp).clip(PpShapes.ProgressBar)
                                .background(if (status == LogStatus.DONE) PpColors.Complete else PpColors.Partial),
                        )
                    }
                }
                Text(statusText(sheet), style = MaterialTheme.typography.bodySmall, color = statusInk(status))
            }
            val resultGroup = stringResource(R.string.sheet_result_group)
            Row(
                modifier = Modifier.fillMaxWidth().selectableGroup().semantics { contentDescription = resultGroup },
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ResultOption(stringResource(R.string.sheet_choice_none), status == LogStatus.NOT_DONE, Color(0xFF8C948A), PpColors.TextPrimary, Modifier.weight(1f)) { onChoose(ResultChoice.NOT_DONE) }
                ResultOption(stringResource(R.string.sheet_choice_partial), status == LogStatus.PARTIALLY_DONE, PpColors.Partial, Color(0xFF3D2E08), Modifier.weight(1f)) { onChoose(ResultChoice.PARTIAL) }
                ResultOption(stringResource(R.string.sheet_choice_done), status == LogStatus.DONE, PpColors.Complete, PpColors.PageBackground, Modifier.weight(1f)) { onChoose(ResultChoice.DONE) }
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = sheet.observation,
                    onValueChange = onObservation,
                    label = { Text(stringResource(R.string.sheet_observation)) },
                    placeholder = { Text(stringResource(R.string.sheet_observation_placeholder), color = PpColors.TextDisabled) },
                    singleLine = true,
                    shape = PpShapes.Field,
                    colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (sheet.limitApplies) {
                NoteCard(pluralStringResource(R.plurals.sheet_limit_note, sheet.logLimit, sheet.logLimit))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = PpShapes.PrimaryButton,
                    border = BorderStroke(1.dp, PpColors.ControlBorder),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = PpColors.BrandDark),
                    modifier = Modifier.weight(1f).height(52.dp),
                ) { Text(stringResource(R.string.cancel), style = MaterialTheme.typography.labelLarge) }
                Button(
                    onClick = onSave,
                    enabled = sheet.canSave,
                    shape = PpShapes.PrimaryButton,
                    colors = ButtonDefaults.buttonColors(containerColor = PpColors.BrandDark, contentColor = PpColors.PageBackground),
                    modifier = Modifier.weight(2f).height(52.dp),
                ) {
                    Text(
                        stringResource(if (sheet.saving) R.string.sheet_saving else R.string.sheet_save),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}

@Composable
private fun StepButton(symbol: String, description: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier.size(52.dp).clip(PpShapes.PrimaryButton).background(PpColors.PageBackground, PpShapes.PrimaryButton)
            .border(1.dp, PpColors.ControlBorder, PpShapes.PrimaryButton)
            .clickable(role = Role.Button, onClickLabel = description, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(symbol, fontSize = 24.sp, color = PpColors.BrandDark, modifier = Modifier.semantics { contentDescription = description })
    }
}

@Composable
private fun ResultOption(label: String, selected: Boolean, fill: Color, ink: Color, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier.height(48.dp).clip(PpShapes.Field)
            .background(if (selected) fill else Color.Transparent, PpShapes.Field)
            .border(1.dp, if (selected) fill else PpColors.ControlBorder, PpShapes.Field)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label, style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) ink else PpColors.BrandDark,
        )
    }
}

@Composable
private fun statusText(sheet: DetailSheetState): String = when (sheet.status) {
    null -> stringResource(R.string.sheet_status_none)
    LogStatus.NOT_DONE -> stringResource(R.string.sheet_status_not_done)
    LogStatus.DONE -> stringResource(if (sheet.goal != null) R.string.sheet_status_done else R.string.sheet_status_done_no_goal)
    LogStatus.PARTIALLY_DONE ->
        if (sheet.goal != null && sheet.quantity != null) stringResource(R.string.sheet_status_partial_percent, sheet.percent)
        else stringResource(R.string.sheet_status_partial)
}

private fun statusInk(status: LogStatus?): Color = when (status) {
    LogStatus.DONE -> PpColors.Complete
    LogStatus.PARTIALLY_DONE -> PpColors.PartialText
    else -> PpColors.TextSecondary
}
