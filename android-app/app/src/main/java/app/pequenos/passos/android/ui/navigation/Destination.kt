package app.pequenos.passos.android.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.vector.ImageVector
import app.pequenos.passos.android.R

/** Os quatro destinos da barra inferior. */
enum class Destination(
    val route: String,
    @StringRes val label: Int,
    val icon: ImageVector,
) {
    Today("today", R.string.nav_today, NavIcons.Sun),
    Habits("habits", R.string.nav_habits, NavIcons.List),
    Records("records", R.string.nav_records, NavIcons.Bars),
    More("more", R.string.nav_more, NavIcons.Dots),
}
