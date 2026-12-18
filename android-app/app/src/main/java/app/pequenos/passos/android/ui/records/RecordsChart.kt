package app.pequenos.passos.android.ui.records

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pequenos.passos.android.domain.model.RecordState
import app.pequenos.passos.android.domain.report.Bucket
import app.pequenos.passos.android.domain.report.Period
import app.pequenos.passos.android.ui.theme.PpColors

/** Cores dos quatro estados. "Sem registro" é um cinza neutro e discreto: não é falha. */
internal object RecordsColors {
    fun of(state: RecordState): Color = when (state) {
        RecordState.DONE -> PpColors.Complete
        RecordState.PARTIAL -> PpColors.Partial
        RecordState.NOT_DONE -> PpColors.Sage
        RecordState.NONE -> PpColors.CardBorder
    }
}

private val PLOT_HEIGHT = 140.dp
private val LABEL_HEIGHT = 20.dp

/**
 * Barras empilhadas desenhadas no Canvas (sem biblioteca). A altura da pilha é proporcional ao total de dias do
 * balde em relação ao maior balde; de baixo para cima: completo, parcial, não realizado e sem registro.
 * O gráfico inteiro tem uma descrição única para leitores de tela; legenda e tabela de dados ficam fora dele.
 */
@Composable
fun RecordsChart(period: Period, buckets: List<Bucket>, description: String, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, color = PpColors.TextSecondary)
    val labels = remember(period, buckets) { buckets.map { RecordsLabels.bucketLabel(period, it) } }
    val maxTotal = buckets.maxOfOrNull { if (it.future) 0 else it.counts.total } ?: 0
    Canvas(
        modifier = modifier.fillMaxWidth().height(PLOT_HEIGHT + LABEL_HEIGHT)
            .clearAndSetSemantics { contentDescription = description },
    ) {
        val plot = PLOT_HEIGHT.toPx()
        val count = buckets.size.coerceAtLeast(1)
        val slot = size.width / count
        val gap = if (count > 14) slot * 0.2f else slot * 0.3f
        val barWidth = slot - gap
        val radius = CornerRadius(minOf(4.dp.toPx(), barWidth / 2))
        buckets.forEachIndexed { index, bucket ->
            val x = index * slot + gap / 2
            val counts = bucket.counts
            if (!bucket.future && counts.total > 0 && maxTotal > 0) {
                val unit = plot * (counts.total.toFloat() / maxTotal) / counts.total
                var bottom = plot
                val stack = listOf(
                    RecordState.DONE to counts.done, RecordState.PARTIAL to counts.partial,
                    RecordState.NOT_DONE to counts.notDone, RecordState.NONE to counts.none,
                ).filter { it.second > 0 }
                stack.forEachIndexed { position, (state, amount) ->
                    val height = unit * amount
                    val top = bottom - height
                    val last = position == stack.lastIndex
                    if (last) {
                        val path = Path().apply {
                            addRoundRect(androidx.compose.ui.geometry.RoundRect(x, top, x + barWidth, bottom, radius, radius, CornerRadius.Zero, CornerRadius.Zero))
                        }
                        drawPath(path, RecordsColors.of(state))
                    } else {
                        drawRect(RecordsColors.of(state), Offset(x, top), Size(barWidth, height))
                    }
                    bottom = top
                }
            }
            val label = labels[index]
            if (label.isNotEmpty()) {
                val layout = measurer.measure(label, labelStyle)
                drawText(layout, topLeft = Offset(index * slot + (slot - layout.size.width) / 2, plot + 4.dp.toPx()))
            }
        }
        drawLine(PpColors.ControlBorder, Offset(0f, plot), Offset(size.width, plot), strokeWidth = 1.dp.toPx())
    }
}

/** Legenda dos quatro estados, com o mesmo nome usado nas listas. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecordsLegend(items: List<LegendItem>, modifier: Modifier = Modifier) {
    FlowRow(
        modifier = modifier.fillMaxWidth().semantics { contentDescription = "Legenda" },
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items.forEach { item ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Column(
                    Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(RecordsColors.of(item.state))
                        .then(if (item.state == RecordState.NONE) Modifier.border(1.dp, PpColors.ControlBorder, RoundedCornerShape(3.dp)) else Modifier),
                ) {}
                Text(RecordsLabels.state(item.state), style = MaterialTheme.typography.bodySmall, color = PpColors.TextLabel)
            }
        }
    }
}
