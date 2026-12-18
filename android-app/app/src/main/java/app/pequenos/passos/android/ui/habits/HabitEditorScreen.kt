package app.pequenos.passos.android.ui.habits

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import app.pequenos.passos.android.ui.notifications.NotificationsOffNote
import app.pequenos.passos.android.ui.notifications.rememberNotificationsEnabled
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pequenos.passos.android.R
import app.pequenos.passos.android.domain.rules.FieldError
import app.pequenos.passos.android.domain.rules.Validation
import app.pequenos.passos.android.ui.theme.PequenosPassosTheme
import app.pequenos.passos.android.ui.theme.PpColors
import app.pequenos.passos.android.ui.theme.PpShapes
import java.time.DayOfWeek
import java.time.LocalTime

private val UnitSuggestions = listOf("páginas", "minutos", "horas", "quilômetros", "repetições", "lições", "vezes")

@Composable
fun HabitEditorRoute(
    viewModel: HabitEditorViewModel,
    onBack: () -> Unit,
    onFinished: (EditorOutcome) -> Unit,
    /** Só no modo conta: leva à assinatura a partir da mensagem de limite. */
    onSeePremium: (() -> Unit)? = null,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.outcome) { if (state.outcome != EditorOutcome.NONE) onFinished(state.outcome) }
    HabitEditorScreen(
        state = state,
        onBack = onBack,
        onName = viewModel::onName,
        onCategory = viewModel::onCategory,
        onOtherCategory = viewModel::onOtherCategory,
        onGoal = viewModel::onGoal,
        onUnit = viewModel::onUnit,
        onToggleDay = viewModel::onToggleDay,
        onReminderEnabled = viewModel::onReminderEnabled,
        onReminderTime = viewModel::onReminderTime,
        onSave = viewModel::save,
        onDelete = viewModel::delete,
        onSeePremium = onSeePremium,
    )
}

@Composable
private fun errorText(error: FieldError): String = when (error) {
    FieldError.NAME_BLANK -> stringResource(R.string.error_name_blank)
    FieldError.NAME_TOO_LONG -> pluralStringResource(R.plurals.error_name_too_long, Validation.NAME_MAX, Validation.NAME_MAX)
    FieldError.CATEGORY_TOO_LONG -> pluralStringResource(R.plurals.error_category_too_long, Validation.CATEGORY_MAX, Validation.CATEGORY_MAX)
    FieldError.UNIT_TOO_LONG -> pluralStringResource(R.plurals.error_unit_too_long, Validation.UNIT_MAX, Validation.UNIT_MAX)
    FieldError.GOAL_INVALID -> stringResource(R.string.error_goal_invalid)
    FieldError.NO_DAYS_SELECTED -> stringResource(R.string.error_no_days)
    FieldError.REMINDER_TIME_MISSING -> stringResource(R.string.error_reminder_time)
    else -> stringResource(R.string.error_generic)
}

@Composable
internal fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = PpColors.Sage,
    unfocusedBorderColor = PpColors.ControlBorder,
    focusedContainerColor = PpColors.Surface,
    unfocusedContainerColor = PpColors.Surface,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HabitEditorScreen(
    state: HabitEditorUiState,
    onBack: () -> Unit,
    onName: (String) -> Unit,
    onCategory: (CategoryChoice) -> Unit,
    onOtherCategory: (String) -> Unit,
    onGoal: (String) -> Unit,
    onUnit: (String) -> Unit,
    onToggleDay: (DayOfWeek) -> Unit,
    onReminderEnabled: (Boolean) -> Unit,
    onReminderTime: (LocalTime) -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    onSeePremium: (() -> Unit)? = null,
) {
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var pickTime by rememberSaveable { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxSize().imePadding()) {
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                TextAction(
                    "‹ " + stringResource(R.string.habit_back_to_habits), onBack, PpColors.BrandDark,
                    stringResource(R.string.habit_back_description),
                )
                if (!state.isNew) {
                    TextAction(
                        stringResource(R.string.editor_delete), { confirmDelete = true }, PpColors.Destructive,
                        stringResource(R.string.editor_delete_description),
                    )
                }
            }
            Text(
                stringResource(if (state.isNew) R.string.editor_title_new else R.string.editor_title_edit),
                style = MaterialTheme.typography.headlineLarge, color = PpColors.BrandDark,
            )
            if (state.notFound) {
                Text(stringResource(R.string.editor_not_found), color = PpColors.TextSecondary)
            }

            // Nome
            val nameError = state.errors.firstOrNull { it == FieldError.NAME_BLANK || it == FieldError.NAME_TOO_LONG }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Label(stringResource(R.string.editor_name))
                OutlinedTextField(
                    value = state.name, onValueChange = onName, singleLine = true, shape = PpShapes.Field,
                    isError = nameError != null, colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp),
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        nameError?.let { errorText(it) } ?: stringResource(R.string.editor_name_help),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (nameError != null) PpColors.Destructive else PpColors.TextSecondary,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        stringResource(R.string.editor_name_counter, state.nameLength, Validation.NAME_MAX),
                        style = MaterialTheme.typography.bodySmall, color = PpColors.TextSecondary,
                    )
                }
            }

            // Tipo
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Label(stringResource(R.string.editor_category))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CategoryChoice.entries.forEach { choice ->
                        SelectableChip(choice.label, state.category == choice) { onCategory(choice) }
                    }
                }
                if (state.category == CategoryChoice.OTHER) {
                    OutlinedTextField(
                        value = state.otherCategory, onValueChange = onOtherCategory, singleLine = true,
                        label = { Text(stringResource(R.string.editor_other_category)) },
                        shape = PpShapes.Field, colors = fieldColors(), modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            // Meta
            val goalError = FieldError.GOAL_INVALID in state.errors
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Label(stringResource(R.string.editor_goal_section))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = state.goal, onValueChange = onGoal, singleLine = true, isError = goalError,
                        label = { Text(stringResource(R.string.editor_goal_quantity)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = PpShapes.Field, colors = fieldColors(), modifier = Modifier.width(120.dp),
                    )
                    OutlinedTextField(
                        value = state.unit, onValueChange = onUnit, singleLine = true,
                        label = { Text(stringResource(R.string.editor_goal_unit)) },
                        shape = PpShapes.Field, colors = fieldColors(), modifier = Modifier.weight(1f),
                    )
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    UnitSuggestions.forEach { SelectableChip(it, state.unit == it) { onUnit(it) } }
                }
                Text(
                    if (goalError) stringResource(R.string.error_goal_invalid) else stringResource(R.string.editor_goal_help),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (goalError) PpColors.Destructive else PpColors.TextSecondary,
                )
            }

            // Dias
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Label(stringResource(R.string.editor_days))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    HabitLabels.orderedDays.forEach { day ->
                        DayToggle(day, day in state.days) { onToggleDay(day) }
                    }
                }
                if (FieldError.NO_DAYS_SELECTED in state.errors) {
                    Text(stringResource(R.string.error_no_days), style = MaterialTheme.typography.bodySmall, color = PpColors.Destructive)
                }
            }

            // Lembrete: ao ligar, pede a permissão de notificações (API 33+) e, se estiverem desativadas, explica.
            val notificationsEnabled by rememberNotificationsEnabled()
            val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
            Column(
                modifier = Modifier.fillMaxWidth().clip(PpShapes.GroupedList).background(PpColors.Surface)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.editor_reminder_title), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(R.string.editor_reminder_help), style = MaterialTheme.typography.bodySmall, color = PpColors.TextSecondary)
                    }
                    val reminderLabel = stringResource(R.string.editor_reminder_title)
                    Switch(
                        checked = state.reminderEnabled,
                        onCheckedChange = { enabled ->
                            onReminderEnabled(enabled)
                            if (enabled && Build.VERSION.SDK_INT >= 33 && !notificationsEnabled) {
                                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        },
                        colors = SwitchDefaults.colors(checkedTrackColor = PpColors.Complete, uncheckedTrackColor = PpColors.InactiveBorder,
                            checkedThumbColor = PpColors.Surface, uncheckedThumbColor = PpColors.Surface, uncheckedBorderColor = Color.Transparent),
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp).semantics { contentDescription = reminderLabel },
                    )
                }
                if (state.reminderEnabled) {
                    val time = state.reminderTime ?: HabitEditorViewModel.DEFAULT_REMINDER
                    val timeDescription = stringResource(R.string.editor_reminder_time_description, HabitLabels.time(time))
                    Row(
                        Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(R.string.editor_reminder_time), style = MaterialTheme.typography.bodyMedium, color = PpColors.TextLabel)
                        Box(
                            Modifier.defaultMinSize(minHeight = 44.dp, minWidth = 120.dp).clip(PpShapes.Field)
                                .outlined(PpColors.ControlBorder)
                                .clickable(role = Role.Button) { pickTime = true }
                                .semantics { contentDescription = timeDescription },
                            contentAlignment = Alignment.Center,
                        ) { Text(HabitLabels.time(time), style = MaterialTheme.typography.bodyLarge) }
                    }
                    if (FieldError.REMINDER_TIME_MISSING in state.errors) {
                        Text(stringResource(R.string.error_reminder_time), style = MaterialTheme.typography.bodySmall, color = PpColors.Destructive)
                    }
                    if (!notificationsEnabled) NotificationsOffNote()
                }
            }

            state.limitReached?.let { limit ->
                NoteCard(limitText(limit, accountMode = onSeePremium != null))
                // O Premium só é oferecido a quem ainda está no gratuito (limite de 1 hábito).
                if (onSeePremium != null && limit <= 1) {
                    TextAction(stringResource(R.string.limit_see_premium), onSeePremium, PpColors.BrandDark, stringResource(R.string.limit_see_premium))
                }
            }
        }

        HorizontalDivider(color = PpColors.CardBorder)
        Box(Modifier.fillMaxWidth().background(PpColors.PageBackground).padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 20.dp)) {
            WideButton(
                text = stringResource(if (state.saving) R.string.editor_saving else R.string.editor_save),
                onClick = onSave, enabled = !state.saving && !state.loading && !state.notFound,
            )
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.editor_delete_confirm_title)) },
            text = { Text(stringResource(R.string.editor_delete_confirm_body)) },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete() }) {
                    Text(stringResource(R.string.editor_delete_confirm_action), color = PpColors.Destructive)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
            containerColor = PpColors.Surface,
        )
    }
    if (pickTime) {
        TimeDialog(
            initial = state.reminderTime ?: HabitEditorViewModel.DEFAULT_REMINDER,
            onConfirm = { onReminderTime(it); pickTime = false },
            onDismiss = { pickTime = false },
        )
    }
}

private fun Modifier.outlined(color: Color, shape: androidx.compose.ui.graphics.Shape = PpShapes.Field): Modifier =
    this.border(BorderStroke(1.5.dp, color), shape)

@Composable
private fun Label(text: String) =
    Text(text, style = MaterialTheme.typography.titleSmall, color = PpColors.TextLabel)

@Composable
private fun SelectableChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier.defaultMinSize(minHeight = 44.dp).clip(RoundedChip)
            .background(if (selected) PpColors.BrandDark else PpColors.Surface, RoundedChip)
            .then(if (selected) Modifier else Modifier.outlined(PpColors.ControlBorder, RoundedChip))
            .semantics { this.selected = selected; role = Role.Button }
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = if (selected) PpColors.PageBackground else PpColors.BrandDark)
    }
}

private val RoundedChip = androidx.compose.foundation.shape.RoundedCornerShape(22.dp)

@Composable
internal fun DayToggle(day: DayOfWeek, selected: Boolean, onClick: () -> Unit) {
    val name = HabitLabels.fullDay(day)
    Box(
        modifier = Modifier.size(44.dp).clip(CircleShape)
            .background(if (selected) PpColors.BrandDark else PpColors.Surface, CircleShape)
            .then(if (selected) Modifier else Modifier.outlined(PpColors.ControlBorder, CircleShape))
            .semantics { this.selected = selected; role = Role.Checkbox; contentDescription = name }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(HabitLabels.dayLetter(day), style = MaterialTheme.typography.titleSmall, color = if (selected) PpColors.PageBackground else PpColors.BrandDark)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(initial: LocalTime, onConfirm: (LocalTime) -> Unit, onDismiss: () -> Unit) {
    val picker = rememberTimePickerState(initialHour = initial.hour, initialMinute = initial.minute, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { TimePicker(state = picker) },
        confirmButton = {
            TextButton(onClick = { onConfirm(LocalTime.of(picker.hour, picker.minute)) }) { Text(stringResource(R.string.editor_time_ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
        containerColor = PpColors.Surface,
    )
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun HabitEditorPreview() {
    PequenosPassosTheme {
        HabitEditorScreen(
            state = HabitEditorUiState(name = "Leitura", category = CategoryChoice.READING, goal = "10", unit = "páginas", reminderEnabled = true, reminderTime = LocalTime.of(7, 30), isNew = false),
            onBack = {}, onName = {}, onCategory = {}, onOtherCategory = {}, onGoal = {}, onUnit = {},
            onToggleDay = {}, onReminderEnabled = {}, onReminderTime = {}, onSave = {}, onDelete = {},
        )
    }
}
