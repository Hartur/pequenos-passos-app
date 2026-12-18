package app.pequenos.passos.android.ui.subscription

import app.pequenos.passos.android.ui.auth.AuthRoutes

/** Rotas de assinatura e de escolha do hábito (telas cheias, sem barra inferior). */
object PlanRoutes {
    const val SUBSCRIPTION = "more/subscription"
    const val CHOICE = "choice"

    /**
     * Com a escolha do hábito pendente, só a própria escolha, a assinatura (que a resolve) e as telas de acesso
     * (a sessão pode ter expirado) abrem; nenhuma outra tela.
     */
    fun allowedWhileChoicePending(route: String?): Boolean =
        route == CHOICE || route == SUBSCRIPTION || AuthRoutes.isAuth(route)

    fun showsBottomBar(route: String?): Boolean = route != CHOICE && route != SUBSCRIPTION
}
