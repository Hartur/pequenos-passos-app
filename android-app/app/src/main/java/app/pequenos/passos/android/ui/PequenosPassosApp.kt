package app.pequenos.passos.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import app.pequenos.passos.android.ui.mydata.DataRequestRoute
import app.pequenos.passos.android.ui.mydata.DataRequestViewModel
import app.pequenos.passos.android.ui.subscription.ChoiceRoute
import app.pequenos.passos.android.ui.subscription.ChoiceViewModel
import app.pequenos.passos.android.ui.subscription.PlanRoutes
import app.pequenos.passos.android.ui.subscription.SubscriptionRoute
import app.pequenos.passos.android.ui.subscription.SubscriptionViewModel
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.saveable.rememberSaveable
import app.pequenos.passos.android.ui.auth.MigrationRoute
import app.pequenos.passos.android.ui.auth.MigrationViewModel
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.pequenos.passos.android.AppContainer
import app.pequenos.passos.android.ui.auth.AuthRoutes
import app.pequenos.passos.android.ui.auth.authGraph
import app.pequenos.passos.android.ui.habits.HabitRoutes
import app.pequenos.passos.android.ui.habits.habitsGraph
import app.pequenos.passos.android.ui.navigation.Destination
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.pequenos.passos.android.data.db.DataScopeKey
import app.pequenos.passos.android.ui.more.AccountMoreViewModel
import app.pequenos.passos.android.ui.more.AppAccountMoreGateway
import app.pequenos.passos.android.ui.more.MoreRoute
import app.pequenos.passos.android.ui.more.MoreViewModel
import app.pequenos.passos.android.ui.records.RecordsRoute
import app.pequenos.passos.android.ui.records.RecordsViewModel
import app.pequenos.passos.android.ui.today.TodayRoutes
import app.pequenos.passos.android.ui.today.todayGraph
import app.pequenos.passos.android.ui.theme.PpColors

@Composable
fun PequenosPassosApp(container: AppContainer, launchRoute: String? = null, onLaunchRouteHandled: () -> Unit = {}) {
    // Trocar de modo (banco) reinicia a navegação e os ViewModels, que passam a ler o banco ativo.
    val scope by container.modeHolder.scope.collectAsState()
    // Depois de entrar com dados no aparelho, a migração vem antes de tudo (e sobrevive à troca de banco).
    val migrationPending by container.migrationPending.collectAsState()
    if (migrationPending) {
        val viewModelKey = rememberSaveable { java.util.UUID.randomUUID().toString() }
        val vm = viewModel<MigrationViewModel>(
            key = viewModelKey,
            factory = viewModelFactory { initializer { MigrationViewModel(container.migrationGateway) } },
        )
        MigrationRoute(vm, onFinished = { container.migrationPending.value = false })
    } else {
        key(scope.key) { PequenosPassosContent(container, launchRoute, onLaunchRouteHandled) }
    }
}

@Composable
private fun PequenosPassosContent(container: AppContainer, launchRoute: String?, onLaunchRouteHandled: () -> Unit) {
    // Depois do fim do premium, a escolha do hábito vem antes de qualquer tela. Até saber (leitura do banco), nada abre.
    val accountScope = container.modeHolder.current.takeIf { it.key is DataScopeKey.Account }
    val choicePending by remember(accountScope) {
        accountScope?.database?.syncMetaDao()?.observe()?.map { it?.activeHabitChoicePending == true } ?: flowOf(false)
    }.collectAsState(initial = if (accountScope == null) false else null)
    val pending = choicePending ?: run {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
        return
    }
    val navController = rememberNavController()
    // Rota pedida por uma notificação (complementação do registro): vai para Hoje e abre a rota por cima dela.
    LaunchedEffect(launchRoute) {
        if (launchRoute != null) {
            navController.navigate(launchRoute) {
                popUpTo(navController.graph.findStartDestination().id) { inclusive = false }
                launchSingleTop = true
            }
            onLaunchRouteHandled()
        }
    }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    LaunchedEffect(pending, currentRoute) {
        if (currentRoute == null) return@LaunchedEffect
        if (pending && !PlanRoutes.allowedWhileChoicePending(currentRoute)) {
            navController.navigate(PlanRoutes.CHOICE) {
                popUpTo(navController.graph.findStartDestination().id) { inclusive = true }
                launchSingleTop = true
            }
        } else if (!pending && currentRoute == PlanRoutes.CHOICE) {
            navController.navigate(Destination.Today.route) {
                popUpTo(PlanRoutes.CHOICE) { inclusive = true }
                launchSingleTop = true
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (!pending && HabitRoutes.showsBottomBar(currentRoute) && AuthRoutes.showsBottomBar(currentRoute) && PlanRoutes.showsBottomBar(currentRoute)) Box {
                NavigationBar(
                    containerColor = PpColors.Surface,
                    tonalElevation = 0.dp,
                    modifier = Modifier.height(84.dp),
                ) {
                    Destination.entries.forEach { destination ->
                        NavigationBarItem(
                            selected = currentRoute == destination.route || belongsTo(destination, currentRoute),
                            onClick = {
                                // Voltar ao início do destino: nada de restaurar telas internas (detalhe, complementação).
                                navController.navigate(destination.route) {
                                    popUpTo(navController.graph.findStartDestination().id) { inclusive = false }
                                    launchSingleTop = true
                                }
                            },
                            icon = { Icon(destination.icon, contentDescription = null) },
                            label = { Text(stringResource(destination.label), style = MaterialTheme.typography.labelSmall) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = PpColors.BrandDark,
                                selectedTextColor = PpColors.BrandDark,
                                indicatorColor = PpColors.SageLight,
                                unselectedIconColor = PpColors.TextSecondary,
                                unselectedTextColor = PpColors.TextSecondary,
                            ),
                        )
                    }
                }
                HorizontalDivider(color = PpColors.CardBorder)
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = if (pending) PlanRoutes.CHOICE else Destination.Today.route,
            modifier = Modifier.padding(innerPadding),
        ) {
            todayGraph(navController, container)
            habitsGraph(navController, container)
            authGraph(navController, container)
            composable(PlanRoutes.CHOICE) {
                val gateway = container.planGateway(container.modeHolder.current)
                val vm = viewModel<ChoiceViewModel>(factory = viewModelFactory { initializer { ChoiceViewModel(gateway) } })
                ChoiceRoute(
                    vm,
                    onSubscribeAgain = { navController.navigate(PlanRoutes.SUBSCRIPTION) },
                    onSignIn = { navController.navigate(AuthRoutes.LOGIN) },
                    onRequestData = { navController.navigate(PlanRoutes.MY_DATA) },
                )
            }
            composable(PlanRoutes.MY_DATA) {
                val gateway = container.dataRequestGateway()
                if (gateway != null) {
                    val vm = viewModel<DataRequestViewModel>(factory = viewModelFactory { initializer { DataRequestViewModel(gateway) } })
                    DataRequestRoute(vm, onBack = { navController.popBackStack() }, onSignIn = { navController.navigate(AuthRoutes.LOGIN) })
                }
            }
            composable(PlanRoutes.SUBSCRIPTION) {
                val gateway = container.planGateway(container.modeHolder.current)
                val vm = viewModel<SubscriptionViewModel>(factory = viewModelFactory { initializer { SubscriptionViewModel(gateway) } })
                SubscriptionRoute(vm, onBack = { navController.popBackStack() })
            }
            composable(Destination.Records.route) {
                val vm = viewModel<RecordsViewModel>(factory = viewModelFactory {
                    initializer { RecordsViewModel(container.habitRepository, container.recordsRepository) }
                })
                RecordsRoute(vm, onOpenHabits = { navController.navigate(Destination.Habits.route) })
            }
            composable(Destination.More.route) {
                val vm = viewModel<MoreViewModel>(factory = viewModelFactory {
                    initializer { MoreViewModel(container.habitRepository, container.preferencesRepository, container.planLimits, container.planState.map { it.premium }) }
                })
                // No modo conta, a tela ganha sincronização, pendências e a saída da conta.
                val scope = container.modeHolder.current
                val account = if (scope.key is DataScopeKey.Account) {
                    viewModel<AccountMoreViewModel>(factory = viewModelFactory {
                        initializer { AccountMoreViewModel(AppAccountMoreGateway(
                            scope.database, container.syncController.status, container.syncController::syncNow, container.accountExit,
                        )) }
                    })
                } else {
                    null
                }
                MoreRoute(
                    vm,
                    account = account,
                    onCreateAccount = { navController.navigate(AuthRoutes.REGISTER) },
                    onSignIn = { navController.navigate(AuthRoutes.LOGIN) },
                    onOpenSubscription = { navController.navigate(PlanRoutes.SUBSCRIPTION) },
                    onOpenMyData = { navController.navigate(PlanRoutes.MY_DATA) },
                )
            }
        }
    }
}

/** O destino da barra também vale para as rotas internas dele (detalhe do hábito, complementação de Hoje). */
private fun belongsTo(destination: Destination, route: String?): Boolean = when (destination) {
    Destination.Habits -> HabitRoutes.belongsToHabits(route)
    Destination.Today -> TodayRoutes.belongsToToday(route)
    else -> false
}
