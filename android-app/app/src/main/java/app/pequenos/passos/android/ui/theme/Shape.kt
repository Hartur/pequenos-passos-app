package app.pequenos.passos.android.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/** Raios da identidade visual que o Material 3 não nomeia. */
object PpShapes {
    val ProgressBar = RoundedCornerShape(4.dp)
    val Tag = RoundedCornerShape(10.dp)
    val Field = RoundedCornerShape(12.dp)
    val PrimaryButton = RoundedCornerShape(14.dp)
    val ActiveIndicator = RoundedCornerShape(15.dp)
    val GroupedList = RoundedCornerShape(16.dp)
    val Card = RoundedCornerShape(18.dp)
    val BottomSheetTop = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
}

val PpMaterialShapes = Shapes(
    extraSmall = PpShapes.Tag,
    small = PpShapes.Field,
    medium = PpShapes.PrimaryButton,
    large = PpShapes.Card,
    extraLarge = PpShapes.BottomSheetTop,
)
