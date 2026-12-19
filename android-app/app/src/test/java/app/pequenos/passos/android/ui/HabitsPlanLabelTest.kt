package app.pequenos.passos.android.ui

import app.pequenos.passos.android.R
import app.pequenos.passos.android.ui.habits.planLabelRes
import org.junit.Assert.assertEquals
import org.junit.Test

class HabitsPlanLabelTest {
    @Test fun `subtitle says there is an account in account mode`() {
        assertEquals(R.string.plan_free_account, planLabelRes(accountMode = true))
    }

    @Test fun `subtitle says there is no account in local mode`() {
        assertEquals(R.string.plan_free_no_account, planLabelRes(accountMode = false))
    }
}
