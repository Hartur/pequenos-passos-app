package app.pequenos.passos.android.ui.subscription

import app.pequenos.passos.android.ui.auth.AuthRoutes
import app.pequenos.passos.android.ui.habits.HabitRoutes
import app.pequenos.passos.android.ui.navigation.Destination
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanRoutesTest {
    @Test fun withTheChoicePendingOnlyChoiceSubscriptionAndAccessOpen() {
        assertTrue(PlanRoutes.allowedWhileChoicePending(PlanRoutes.CHOICE))
        assertTrue(PlanRoutes.allowedWhileChoicePending(PlanRoutes.SUBSCRIPTION))
        // A API permite a solicitação de dados enquanto a escolha está pendente.
        assertTrue(PlanRoutes.allowedWhileChoicePending(PlanRoutes.MY_DATA))
        assertTrue(PlanRoutes.allowedWhileChoicePending(AuthRoutes.LOGIN))
        assertTrue(PlanRoutes.allowedWhileChoicePending(AuthRoutes.CONFIRM_EMAIL))
        for (route in Destination.entries.map { it.route } + listOf(HabitRoutes.LIST, HabitRoutes.NEW, HabitRoutes.DETAIL, HabitRoutes.EDIT)) {
            assertFalse("$route deveria estar bloqueada", PlanRoutes.allowedWhileChoicePending(route))
        }
    }

    @Test fun fullScreenRoutesHideTheBottomBar() {
        assertFalse(PlanRoutes.showsBottomBar(PlanRoutes.CHOICE))
        assertFalse(PlanRoutes.showsBottomBar(PlanRoutes.SUBSCRIPTION))
        assertFalse(PlanRoutes.showsBottomBar(PlanRoutes.MY_DATA))
        assertTrue(PlanRoutes.showsBottomBar(Destination.More.route))
    }
}
