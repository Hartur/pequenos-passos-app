package app.pequenos.passos.android.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val PpColorScheme = lightColorScheme(
    primary = PpColors.BrandDark,
    onPrimary = PpColors.PageBackground,
    primaryContainer = PpColors.SageLight,
    onPrimaryContainer = PpColors.BrandDark,
    secondary = PpColors.Sage,
    onSecondary = PpColors.PageBackground,
    secondaryContainer = PpColors.SageLight,
    onSecondaryContainer = PpColors.BrandDark,
    tertiary = PpColors.Terracotta,
    background = PpColors.PageBackground,
    onBackground = PpColors.TextPrimary,
    surface = PpColors.Surface,
    onSurface = PpColors.TextPrimary,
    surfaceVariant = PpColors.SurfaceSecondary,
    onSurfaceVariant = PpColors.TextSecondary,
    surfaceContainer = PpColors.Surface,
    surfaceContainerLow = PpColors.Surface,
    surfaceContainerHigh = PpColors.SurfaceSecondary,
    outline = PpColors.ControlBorder,
    outlineVariant = PpColors.CardBorder,
    error = PpColors.Destructive,
)

/** Somente tema claro: o modo escuro está fora de escopo. */
@Composable
fun PequenosPassosTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = PpColorScheme,
        typography = PpTypography,
        shapes = PpMaterialShapes,
        content = content,
    )
}
