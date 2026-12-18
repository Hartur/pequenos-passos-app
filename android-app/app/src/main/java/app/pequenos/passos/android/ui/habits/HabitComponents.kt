package app.pequenos.passos.android.ui.habits

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import app.pequenos.passos.android.domain.model.CategoryKind
import app.pequenos.passos.android.ui.theme.PpColors
import app.pequenos.passos.android.ui.theme.PpShapes

/** Ícone e cores de cada categoria, como no desenho. "Outro" ganha um desenho neutro. */
private data class CategoryLook(val tint: Color, val ink: Color, val icon: ImageVector)

private fun strokeIcon(name: String, path: String): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(
        pathData = addPathNodes(path),
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 1.8f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    ).build()

private val CategoryLooks = mapOf(
    CategoryKind.READING to CategoryLook(
        Color(0xFFE3EAE0), PpColors.BrandDark,
        strokeIcon("Book", "M3 5h6a3 3 0 0 1 3 3v12a2 2 0 0 0-2-2H3zM21 5h-6a3 3 0 0 0-3 3v12a2 2 0 0 1 2-2h7z"),
    ),
    CategoryKind.EXERCISE to CategoryLook(
        Color(0xFFF4E1D8), PpColors.Destructive,
        strokeIcon("Dumbbell", "M6 7v10M18 7v10M3 10v4M21 10v4M6 12h12"),
    ),
    CategoryKind.STUDY to CategoryLook(
        Color(0xFFF5EAD0), PpColors.PartialText,
        strokeIcon("Pencil", "M4 20h4L19 9l-4-4L4 16zM14 6l4 4"),
    ),
    CategoryKind.OTHER to CategoryLook(
        PpColors.SurfaceSecondary, PpColors.TextLabel,
        strokeIcon("Dot", "M12 8a4 4 0 1 0 0.01 0z"),
    ),
)

/** Quadro 44 × 44 com o ícone da categoria; decorativo (o nome do hábito já está ao lado). */
@Composable
fun CategoryBadge(kind: CategoryKind, modifier: Modifier = Modifier) {
    val look = CategoryLooks.getValue(kind)
    Box(
        modifier = modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(look.tint).clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        Icon(look.icon, contentDescription = null, tint = look.ink, modifier = Modifier.size(22.dp))
    }
}

/** Etiqueta pequena (dias, horário do lembrete). */
@Composable
fun InfoTag(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = PpColors.TextLabel,
        modifier = modifier.clip(PpShapes.Tag).background(PpColors.SurfaceSecondary).padding(horizontal = 10.dp, vertical = 6.dp),
    )
}

/** Botão principal de largura total (52 dp), com variante contornada para quando o limite foi atingido. */
@Composable
fun WideButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, outlined: Boolean = false) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = PpShapes.PrimaryButton,
        border = if (outlined) BorderStroke(1.5.dp, PpColors.ControlBorder) else null,
        colors = if (outlined) {
            ButtonDefaults.buttonColors(containerColor = PpColors.Surface, contentColor = PpColors.BrandDark)
        } else {
            ButtonDefaults.buttonColors(containerColor = PpColors.BrandDark, contentColor = PpColors.PageBackground)
        },
        modifier = modifier.fillMaxWidth().height(52.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

/** Botão pequeno contornado com alvo de toque de pelo menos 44 dp ("Editar", "Reativar"). */
@Composable
fun SmallOutlinedAction(text: String, description: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 44.dp, minWidth = 44.dp)
            .clip(PpShapes.Field)
            .clickable(role = Role.Button, onClickLabel = description, onClick = onClick)
            .background(PpColors.Surface, PpShapes.Field)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = PpColors.BrandDark)
    }
}

/** Texto de ação sem moldura (voltar, excluir), com 44 dp de altura mínima. */
@Composable
fun TextAction(text: String, onClick: () -> Unit, color: Color, description: String, modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier
            .defaultMinSize(minHeight = 44.dp)
            .clip(PpShapes.Tag)
            .clickable(role = Role.Button, onClickLabel = description, onClick = onClick)
            .padding(horizontal = 6.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = color)
    }
}

/** Faixa de aviso neutra (limite do plano, hábito arquivado). */
@Composable
fun NoteCard(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = PpColors.TextLabel,
        modifier = modifier.fillMaxWidth().clip(PpShapes.Field).background(PpColors.SurfaceSecondary).padding(horizontal = 14.dp, vertical = 12.dp),
    )
}
