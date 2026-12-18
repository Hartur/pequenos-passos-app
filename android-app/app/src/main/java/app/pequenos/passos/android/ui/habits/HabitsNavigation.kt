package app.pequenos.passos.android.ui.habits

import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import app.pequenos.passos.android.AppContainer
import app.pequenos.passos.android.data.db.DataScopeKey
import app.pequenos.passos.android.ui.subscription.PlanRoutes
import java.util.UUID

/** Rotas do fluxo de hábitos. A lista é o destino da barra inferior; as demais ficam dentro dele. */
object HabitRoutes {
    const val LIST = "habits"
    const val NEW = "habit-new"
    const val DETAIL = "habit/{id}"
    const val EDIT = "habit/{id}/edit"

    fun detail(id: UUID) = "habit/$id"
    fun edit(id: UUID) = "habit/$id/edit"

    /** A barra inferior some no editor, como no desenho. */
    fun showsBottomBar(route: String?): Boolean = route != NEW && route != EDIT

    fun belongsToHabits(route: String?): Boolean = route == LIST || route == NEW || route == DETAIL || route == EDIT
}

private val idArgument = listOf(navArgument("id") { type = NavType.StringType })

fun NavGraphBuilder.habitsGraph(navController: NavHostController, container: AppContainer) {
    composable(HabitRoutes.LIST) {
        val vm = viewModel<HabitsViewModel>(factory = viewModelFactory {
            initializer { HabitsViewModel(container.habitRepository, container.planLimits) }
        })
        HabitsRoute(
            viewModel = vm,
            onNew = { navController.navigate(HabitRoutes.NEW) },
            onOpen = { navController.navigate(HabitRoutes.detail(it)) },
            onEdit = { navController.navigate(HabitRoutes.edit(it)) },
            onSeePremium = if (container.modeHolder.current.key is DataScopeKey.Account) {
                { navController.navigate(PlanRoutes.SUBSCRIPTION) }
            } else {
                null
            },
        )
    }
    composable(HabitRoutes.DETAIL, arguments = idArgument) { entry ->
        val id = UUID.fromString(entry.arguments!!.getString("id"))
        val vm = viewModel<HabitDetailViewModel>(factory = viewModelFactory {
            initializer {
                HabitDetailViewModel(id, container.habitRepository, container.habitLogRepository, container.activeHabitLimit)
            }
        })
        HabitDetailRoute(vm, onBack = { navController.popBackStack() }, onEdit = { navController.navigate(HabitRoutes.edit(id)) })
    }
    composable(HabitRoutes.NEW) { EditorDestination(navController, container, null) }
    composable(HabitRoutes.EDIT, arguments = idArgument) { entry ->
        EditorDestination(navController, container, UUID.fromString(entry.arguments!!.getString("id")))
    }
}

@Composable
private fun EditorDestination(navController: NavHostController, container: AppContainer, id: UUID?) {
    val vm = viewModel<HabitEditorViewModel>(factory = viewModelFactory {
        initializer { HabitEditorViewModel(id, container.habitRepository) }
    })
    HabitEditorRoute(
        viewModel = vm,
        onBack = { navController.popBackStack() },
        onSeePremium = if (container.modeHolder.current.key is DataScopeKey.Account) {
            { navController.navigate(PlanRoutes.SUBSCRIPTION) }
        } else {
            null
        },
        onFinished = { outcome ->
            // Excluído: o detalhe também deixou de existir, então volta para a lista.
            if (outcome == EditorOutcome.DELETED) navController.popBackStack(HabitRoutes.LIST, inclusive = false)
            else navController.popBackStack()
        },
    )
}
