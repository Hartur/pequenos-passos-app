package app.pequenos.passos.android.ui.navigation

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Ícones de navegação desenhados à mão (traço de 1,8 em grade de 24), conforme a identidade
 * visual: sol, lista, três barras e três pontos. Evita a dependência material-icons-extended.
 */
object NavIcons {
    private fun icon(name: String, block: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                pathBuilder = block,
            )
        }.build()

    val Sun = icon("Sun") {
        moveTo(17f, 12f)
        arcToRelative(5f, 5f, 0f, true, true, -10f, 0f)
        arcToRelative(5f, 5f, 0f, true, true, 10f, 0f)
        for ((x1, y1, x2, y2) in listOf(
            listOf(12f, 2.5f, 12f, 4.5f), listOf(12f, 19.5f, 12f, 21.5f),
            listOf(2.5f, 12f, 4.5f, 12f), listOf(19.5f, 12f, 21.5f, 12f),
            listOf(5.3f, 5.3f, 6.7f, 6.7f), listOf(17.3f, 17.3f, 18.7f, 18.7f),
            listOf(5.3f, 18.7f, 6.7f, 17.3f), listOf(17.3f, 6.7f, 18.7f, 5.3f),
        )) {
            moveTo(x1, y1)
            lineTo(x2, y2)
        }
    }

    val List = icon("List") {
        for (y in listOf(6f, 12f, 18f)) {
            moveTo(9f, y); lineTo(20f, y)
            moveTo(4f, y); lineTo(5f, y)
        }
    }

    val Bars = icon("Bars") {
        moveTo(6f, 20f); lineTo(6f, 12f)
        moveTo(12f, 20f); lineTo(12f, 5f)
        moveTo(18f, 20f); lineTo(18f, 9f)
    }

    val Dots = icon("Dots") {
        for (x in listOf(5f, 12f, 19f)) {
            moveTo(x, 12f); lineTo(x + 0.01f, 12f)
        }
    }
}
