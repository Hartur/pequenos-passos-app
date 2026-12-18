package app.pequenos.passos.android.ui.today

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pequenos.passos.android.R
import app.pequenos.passos.android.domain.model.RecordState
import app.pequenos.passos.android.domain.rules.HabitSchedule
import app.pequenos.passos.android.domain.rules.TodayItem
import app.pequenos.passos.android.ui.habits.CategoryBadge
import app.pequenos.passos.android.ui.habits.HabitLabels
import app.pequenos.passos.android.ui.theme.PpColors
import app.pequenos.passos.android.ui.theme.PpShapes

private fun stroke(name: String, path: String, width: Float): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(
        pathData = addPathNodes(path),
        stroke = SolidColor(Color.Black),
        strokeLineWidth = width,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    ).build()

private val CheckIcon = stroke("Check", "M5 12.5l4.5 4.5L19 7.5", 2.4f)
private val DashIcon = stroke("Dash", "M7 12h10", 2.4f)
private val PencilIcon = stroke("Pencil", "M4 20h4L19 9l-4-4L4 16zM14 6l4 4", 1.8f)

/** Cores de cada estado: "não realizado" tem aparência própria, distinta de "sem registro". */
private data class StateLook(val fill: Color, val border: Color, val ink: Color, val icon: ImageVector, val text: Color)

private fun look(state: RecordState) = when (state) {
    RecordState.DONE -> StateLook(PpColors.Complete, PpColors.Complete, PpColors.PageBackground, CheckIcon, PpColors.Complete)
    RecordState.PARTIAL -> StateLook(PpColors.PartialCheckBackground, PpColors.Partial, PpColors.PartialCheckIcon, CheckIcon, PpColors.PartialText)
    RecordState.NOT_DONE -> StateLook(PpColors.SurfaceSecondary, PpColors.TextDisabled, PpColors.TextDisabled, DashIcon, PpColors.TextLabel)
    RecordState.NONE -> StateLook(Color.Transparent, PpColors.InactiveBorder, PpColors.NoRecordIcon, CheckIcon, PpColors.TextSecondary)
}

/** Card de um hábito do dia: check à direita, barra de progresso, estado em texto e "Detalhar". */
@Composable
fun TodayHabitCard(
    item: TodayItem,
    enabled: Boolean,
    onToggle: () -> Unit,
    onDetail: () -> Unit,
    modifier: Modifier = Modifier,
    /** Com mais de 1 registro por dia (Premium), o card mostra quantos já existem. */
    logLimit: Int = 1,
) {
    val habit = item.habit
    val state = item.state
    val look = look(state)
    val amount = TodayLogic.amount(item)
    val percent = TodayLogic.percent(amount, habit.goal)
    val meta = listOfNotNull(
        HabitLabels.goal(habit).ifEmpty { null },
        habit.reminderTime?.takeIf { habit.reminderEnabled }?.let(HabitLabels::time),
    ).joinToString(" · ").ifEmpty { stringResource(R.string.habit_no_goal) }
    val checkLabel = stringResource(
        if (state == RecordState.DONE) R.string.today_check_undo else R.string.today_check_complete, habit.name,
    )
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = PpColors.Surface),
        border = BorderStroke(1.dp, PpColors.CardBorder),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CategoryBadge(HabitSchedule.categoryKind(habit.category))
                Column(modifier = Modifier.weight(1f)) {
                    Text(habit.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(meta, style = MaterialTheme.typography.bodySmall, color = PpColors.TextSecondary)
                }
                Box(
                    modifier = Modifier.size(44.dp).clip(CircleShape).background(look.fill, CircleShape)
                        .border(2.dp, look.border, CircleShape)
                        .clickable(enabled = enabled, role = Role.Button, onClickLabel = checkLabel, onClick = onToggle),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(look.icon, contentDescription = null, tint = look.ink, modifier = Modifier.size(22.dp))
                }
            }
            if (habit.goal != null) {
                Box(modifier = Modifier.fillMaxWidth().height(8.dp).clip(PpShapes.ProgressBar).background(PpColors.SurfaceSecondary)) {
                    Box(
                        modifier = Modifier.fillMaxWidth(percent / 100f).height(8.dp).clip(PpShapes.ProgressBar)
                            .background(if (state == RecordState.DONE) PpColors.Complete else PpColors.Partial),
                    )
                }
            }
            if (logLimit > 1 && item.logs.isNotEmpty()) {
                Text(
                    pluralStringResource(R.plurals.today_logs_count, item.logs.size, item.logs.size),
                    style = MaterialTheme.typography.bodySmall, color = PpColors.TextSecondary,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text(
                    TodayLabels.progress(state, amount, habit.goal, habit.unit),
                    style = MaterialTheme.typography.bodySmall,
                    color = look.text,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                )
                val detailLabel = stringResource(R.string.today_detail_description, habit.name)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.defaultMinSize(minHeight = 44.dp).clip(PpShapes.Field)
                        .border(1.dp, PpColors.ControlBorder, PpShapes.Field)
                        .clickable(enabled = enabled, role = Role.Button, onClickLabel = detailLabel, onClick = onDetail)
                        .padding(horizontal = 12.dp),
                ) {
                    Icon(PencilIcon, contentDescription = null, tint = PpColors.BrandDark, modifier = Modifier.size(16.dp))
                    Text(stringResource(R.string.today_detail), style = MaterialTheme.typography.labelMedium, color = PpColors.BrandDark)
                }
            }
        }
    }
}
