package app.pequenos.passos.android.ui.auth

import android.net.Uri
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
import app.pequenos.passos.android.ui.navigation.Destination
import java.time.ZoneId

/** Rotas de acesso: telas sem barra inferior, abertas a partir de Mais e de Hoje. */
object AuthRoutes {
    const val LOGIN = "auth/login"
    const val REGISTER = "auth/register"
    const val CONFIRM_EMAIL = "auth/confirm-email?email={email}"
    const val RESET_REQUEST = "auth/reset-request?email={email}"
    const val RESET = "auth/reset?email={email}"

    fun confirmEmail(email: String) = "auth/confirm-email?email=${Uri.encode(email)}"
    fun resetRequest(email: String = "") = "auth/reset-request?email=${Uri.encode(email)}"
    fun reset(email: String) = "auth/reset?email=${Uri.encode(email)}"

    fun isAuth(route: String?): Boolean = route != null && route.startsWith("auth/")

    /** A barra inferior some em todas as telas de acesso. */
    fun showsBottomBar(route: String?): Boolean = !isAuth(route)
}

private val emailArgument = listOf(navArgument("email") { type = NavType.StringType; defaultValue = "" })

fun NavGraphBuilder.authGraph(navController: NavHostController, container: AppContainer) {
    val gateway = container.accessGateway
    val back: () -> Unit = { navController.popBackStack() }
    // Entrar com sucesso leva a Hoje. Se a conta é nova neste aparelho, o banco ativo já trocou e a navegação
    // foi refeita; se a sessão só estava expirada, este destino fecha a tela de acesso.
    val toToday: () -> Unit = {
        navController.navigate(Destination.Today.route) {
            popUpTo(Destination.Today.route) { inclusive = false }
            launchSingleTop = true
        }
    }
    // Troca de tela de acesso para Entrar: substitui a atual em vez de empilhar telas de acesso.
    val toLogin: () -> Unit = {
        navController.navigate(AuthRoutes.LOGIN) { popUpTo(AuthRoutes.LOGIN) { inclusive = true }; launchSingleTop = true }
    }
    composable(AuthRoutes.LOGIN) {
        val vm = viewModel<LoginViewModel>(factory = viewModelFactory { initializer { LoginViewModel(gateway) } })
        LoginRoute(
            vm, onBack = back,
            onSignedIn = { offerMigration ->
                if (offerMigration) container.migrationPending.value = true
                toToday()
            },
            onForgotPassword = { navController.navigate(AuthRoutes.resetRequest(vm.state.value.email.trim())) },
            onConfirmEmail = { navController.navigate(AuthRoutes.confirmEmail(it)) },
            onCreateAccount = { navController.navigate(AuthRoutes.REGISTER) { launchSingleTop = true } },
        )
    }
    composable(AuthRoutes.REGISTER) {
        val vm = viewModel<RegisterViewModel>(factory = viewModelFactory {
            initializer { RegisterViewModel(gateway, ZoneId.systemDefault().id) }
        })
        RegisterRoute(vm, onBack = back, onConfirmEmail = { navController.navigate(AuthRoutes.confirmEmail(it)) }, onSignIn = toLogin)
    }
    composable(AuthRoutes.CONFIRM_EMAIL, arguments = emailArgument) { entry ->
        val email = entry.arguments?.getString("email").orEmpty()
        val vm = viewModel<ConfirmEmailViewModel>(factory = viewModelFactory { initializer { ConfirmEmailViewModel(gateway, email) } })
        ConfirmEmailRoute(vm, onBack = back, onSignIn = toLogin)
    }
    composable(AuthRoutes.RESET_REQUEST, arguments = emailArgument) { entry ->
        val email = entry.arguments?.getString("email").orEmpty()
        val vm = viewModel<PasswordResetRequestViewModel>(factory = viewModelFactory {
            initializer { PasswordResetRequestViewModel(gateway, email) }
        })
        PasswordResetRequestRoute(vm, onBack = back, onHaveCode = { navController.navigate(AuthRoutes.reset(it)) })
    }
    composable(AuthRoutes.RESET, arguments = emailArgument) { entry ->
        val email = entry.arguments?.getString("email").orEmpty()
        val vm = viewModel<PasswordResetViewModel>(factory = viewModelFactory { initializer { PasswordResetViewModel(gateway, email) } })
        PasswordResetRoute(
            vm, onBack = back, onSignIn = toLogin,
            onRequestAgain = { navController.navigate(AuthRoutes.resetRequest(vm.state.value.email.trim())) },
        )
    }
}
