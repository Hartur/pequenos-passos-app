package app.pequenos.passos.android.ui.records

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pequenos.passos.android.R
import app.pequenos.passos.android.domain.model.RecordState
import app.pequenos.passos.android.domain.report.Period
import app.pequenos.passos.android.domain.report.RecentDay
import app.pequenos.passos.android.domain.report.SimpleReport
import app.pequenos.passos.android.ui.habits.WideButton
import app.pequenos.passos.android.ui.theme.PpColors
import app.pequenos.passos.android.ui.theme.PpShapes
import java.time.LocalDate
import java.util.UUID

@Composable
fun RecordsRoute(viewModel: RecordsViewModel, onOpenHabits: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.refreshToday()
        onPauseOrDispose { }
    }
    RecordsScreen(state, viewModel::selectPeriod, viewModel::selectHabit, onOpenHabits)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecordsScreen(
    state: RecordsUiState,
    onPeriod: (Period) -> Unit,
    onHabit: (UUID?) -> Unit,
    onOpenHabits: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            stringResource(R.string.nav_records), style = MaterialTheme.typography.headlineLarge,
            color = MaterialTheme.colorScheme.primary, modifier = Modifier.semantics { heading() },
        )
        when {
            state.loading || state.report == null -> Text(stringResource(R.string.records_loading), style = MaterialTheme.typography.bodyMedium, color = PpColors.TextSecondary)
            !state.hasActiveHabits -> EmptyState(onOpenHabits)
            else -> {
                PeriodSelector(state.period, onPeriod)
                FlowRow(
                    modifier = Modifier.fillMaxWidth().selectableGroup().semantics { contentDescription = "Filtrar por hábito" },
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HabitChip(stringResource(R.string.records_all), state.selected == null) { onHabit(null) }
                    state.habits.forEach { habit -> HabitChip(habit.name, state.selected == habit.id) { onHabit(habit.id) } }
                }
                Report(state, state.report)
            }
        }
    }
}

@Composable
private fun Report(state: RecordsUiState, report: SimpleReport) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Stat(stringResource(R.string.records_stat_done), report.counts.done.toString(), PpColors.Complete, Modifier.weight(1f))
        Stat(stringResource(R.string.records_stat_partial), report.counts.partial.toString(), PpColors.PartialText, Modifier.weight(1f))
        Stat(stringResource(R.string.records_stat_rate), RecordsLabels.rate(report.rate), PpColors.BrandDark, Modifier.weight(1f))
    }
    Text(stringResource(R.string.records_rate_note), style = MaterialTheme.typography.bodySmall, color = PpColors.TextSecondary)

    val title = RecordsLabels.chartTitle(state.selectedHabit?.name, report.period)
    Column(
        modifier = Modifier.fillMaxWidth().clip(PpShapes.Card).background(PpColors.Surface, PpShapes.Card)
            .border(1.dp, PpColors.CardBorder, PpShapes.Card).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = PpColors.TextPrimary, modifier = Modifier.weight(1f))
            Text(RecordsLabels.range(report), style = MaterialTheme.typography.bodySmall, color = PpColors.TextSecondary)
        }
        if (state.periodIsEmpty) {
            Text(stringResource(R.string.records_period_empty), style = MaterialTheme.typography.bodySmall, color = PpColors.TextSecondary)
        }
        RecordsChart(report.period, report.buckets, RecordsLabels.chartSummary(title, report))
        RecordsLegend(state.legend)
        RecordsDataTable(RecordsLabels.tableRows(report), RecordsLabels.unit(report.period))
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.records_recent_title), style = MaterialTheme.typography.titleSmall,
            color = PpColors.TextPrimary, modifier = Modifier.semantics { heading() },
        )
        report.recent.forEach { RecentRow(it, state.today, single = state.selected != null) }
    }
}

/** Alternativa ao gráfico para leitores de tela (e para quem prefere números): como "Ver os dados em tabela" da web. */
@Composable
private fun RecordsDataTable(rows: List<TableRow>, unit: String) {
    var open by rememberSaveable { mutableStateOf(false) }
    val toggle = stringResource(if (open) R.string.records_table_hide else R.string.records_table_show)
    Column {
        Box(
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 44.dp).clip(PpShapes.Field)
                .clickable(role = Role.Button, onClick = { open = !open })
                .semantics { stateDescription = if (open) "Expandido" else "Recolhido" },
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(toggle, style = MaterialTheme.typography.labelLarge, color = PpColors.BrandDark)
        }
        if (open) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.records_table_unit, unit), style = MaterialTheme.typography.bodySmall, color = PpColors.TextSecondary)
                rows.forEach { row ->
                    // Cada linha é lida de uma vez: "Seg 14/12: 1 completo, 0 parciais, ...".
                    Text(
                        RecordsLabels.tableRowDescription(row),
                        style = MaterialTheme.typography.bodySmall, color = PpColors.TextPrimary,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).semantics(mergeDescendants = true) { },
                    )
                }
            }
        }
    }
}

@Composable
private fun PeriodSelector(selected: Period, onPick: (Period) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(PpShapes.GroupedList).background(PpColors.SurfaceSecondary).padding(4.dp)
            .selectableGroup().semantics { contentDescription = "Período" },
    ) {
        Period.entries.forEach { period ->
            val on = period == selected
            Box(
                modifier = Modifier.weight(1f).defaultMinSize(minHeight = 44.dp).clip(PpShapes.Field)
                    .background(if (on) PpColors.Surface else Color.Transparent)
                    .selectable(selected = on, role = Role.Tab, onClick = { onPick(period) }),
                contentAlignment = Alignment.Center,
            ) {
                Text(RecordsLabels.period(period), style = MaterialTheme.typography.labelLarge, color = PpColors.BrandDark)
            }
        }
    }
}

private val ChipShape = RoundedCornerShape(20.dp)

@Composable
private fun HabitChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier.defaultMinSize(minHeight = 44.dp).clip(ChipShape)
            .background(if (selected) PpColors.BrandDark else PpColors.Surface, ChipShape)
            .border(BorderStroke(1.5.dp, if (selected) PpColors.BrandDark else PpColors.ControlBorder), ChipShape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = if (selected) PpColors.PageBackground else PpColors.BrandDark, maxLines = 1)
    }
}

@Composable
private fun Stat(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.clip(PpShapes.GroupedList).background(PpColors.Surface, PpShapes.GroupedList)
            .border(1.dp, PpColors.CardBorder, PpShapes.GroupedList).padding(12.dp)
            .semantics(mergeDescendants = true) { },
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = PpColors.TextSecondary)
        Text(value, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = color, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun RecentRow(day: RecentDay, today: LocalDate, single: Boolean) {
    val tag = RecordsLabels.recentState(day)
    Row(
        modifier = Modifier.fillMaxWidth().clip(PpShapes.GroupedList).background(PpColors.Surface, PpShapes.GroupedList)
            .border(1.dp, PpColors.CardBorder, PpShapes.GroupedList).padding(horizontal = 14.dp, vertical = 12.dp)
            .semantics(mergeDescendants = true) { },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(RecordsLabels.recentDate(day.date, today), style = MaterialTheme.typography.bodyMedium, color = PpColors.TextPrimary)
            Text(RecordsLabels.recentDetail(day, single), style = MaterialTheme.typography.bodySmall, color = PpColors.TextSecondary)
        }
        if (tag != null) {
            val (background, ink) = when (day.state) {
                RecordState.DONE -> PpColors.SageLight to PpColors.BrandDark
                RecordState.PARTIAL -> PpColors.PartialCheckBackground to PpColors.PartialText
                else -> PpColors.SurfaceSecondary to PpColors.TextLabel
            }
            Text(
                tag, style = MaterialTheme.typography.labelMedium, color = ink,
                modifier = Modifier.clip(PpShapes.Tag).background(background).padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun EmptyState(onOpenHabits: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 8.dp)) {
        Text(stringResource(R.string.records_empty_title), style = MaterialTheme.typography.titleMedium, color = PpColors.BrandDark)
        Text(stringResource(R.string.records_empty_body), style = MaterialTheme.typography.bodyMedium, color = PpColors.TextSecondary)
        WideButton(stringResource(R.string.records_empty_action), onOpenHabits)
    }
}
