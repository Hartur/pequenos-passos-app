package app.pequenos.passos.android

import app.pequenos.passos.android.ui.navigation.Destination
import org.junit.Assert.assertEquals
import org.junit.Test

class AppSmokeTest {
    @Test
    fun bottomNavigationHasFourDestinationsWithUniqueRoutes() {
        assertEquals(4, Destination.entries.size)
        assertEquals(4, Destination.entries.map { it.route }.toSet().size)
    }
}
