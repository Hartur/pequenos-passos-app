package app.pequenos.passos.android.ui.today

import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import app.pequenos.passos.android.AppContainer
import app.pequenos.passos.android.data.db.DataScopeKey
import app.pequenos.passos.android.ui.subscription.PlanRoutes
import app.pequenos.passos.android.ui.auth.AuthRoutes
import app.pequenos.passos.android.ui.habits.HabitRoutes
import java.time.LocalDate
import java.util.UUID

/**
 * Rotas de Hoje. [TODAY] é o destino da barra inferior.
 *
 * [DETAIL] (`today/detail/{habitId}/{date}`) mostra a mesma tela já com a complementação ("Detalhar") aberta
 * para o hábito e o dia informados (`date` em ISO, `2026-12-18`). É o ponto de entrada que o incremento 7
 * usa a partir das notificações: basta navegar para `TodayRoutes.detail(habitId, date)`. Com `limitReached = true`
 * (`?limit=true`) a tela também explica, de forma neutra, que o limite de registros do dia já foi atingido. Dia futuro ou hábito
 * não programado para o dia mostram apenas a tela, sem a folha.
 */
object TodayRoutes {
    const val TODAY = "today"
    const val DETAIL = "today/detail/{habitId}/{date}?limit={limit}"

    fun detail(habitId: UUID, date: LocalDate, limitReached: Boolean = false) =
        "today/detail/$habitId/$date" + if (limitReached) "?limit=true" else ""

    fun belongsToToday(route: String?): Boolean = route == TODAY || route == DETAIL
}

private val detailArguments = listOf(
    navArgument("habitId") { type = NavType.StringType },
    navArgument("date") { type = NavType.StringType },
    navArgument("limit") { type = NavType.BoolType; defaultValue = false },
)

fun NavGraphBuilder.todayGraph(navController: NavHostController, container: AppContainer) {
    composable(TodayRoutes.TODAY) { entry ->
        TodayDestination(navController, container, entry, null, null, false)
    }
    composable(TodayRoutes.DETAIL, arguments = detailArguments) { entry ->
        val habitId = entry.arguments?.getString("habitId")?.let { runCatching { UUID.fromString(it) }.getOrNull() }
        val date = entry.arguments?.getString("date")?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        TodayDestination(navController, container, entry, habitId, date, entry.arguments?.getBoolean("limit") == true)
    }
}

@Composable
private fun TodayDestination(
    navController: NavHostController,
    container: AppContainer,
    entry: NavBackStackEntry,
    habitId: UUID?,
    date: LocalDate?,
    limitReached: Boolean,
) {
    val vm = viewModel<TodayViewModel>(entry, factory = viewModelFactory {
        initializer { TodayViewModel(container.habitRepository, container.habitLogRepository, container.planLimits) }
    })
    TodayRoute(
        viewModel = vm,
        openHabitId = habitId,
        openDate = date,
        showLimitNotice = limitReached,
        onOpenHabits = { navController.navigate(HabitRoutes.LIST) },
        onCreateAccount = { navController.navigate(AuthRoutes.REGISTER) },
        onSignIn = { navController.navigate(AuthRoutes.LOGIN) },
        onSeePremium = if (container.modeHolder.current.key is DataScopeKey.Account) {
            { navController.navigate(PlanRoutes.SUBSCRIPTION) }
        } else {
            null
        },
    )
}
