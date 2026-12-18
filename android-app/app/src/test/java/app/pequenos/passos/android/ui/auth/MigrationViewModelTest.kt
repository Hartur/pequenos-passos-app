package app.pequenos.passos.android.ui.auth

import app.pequenos.passos.android.data.migration.ActiveChoice
import app.pequenos.passos.android.data.migration.MigrationGateway
import app.pequenos.passos.android.data.migration.MigrationOffer
import app.pequenos.passos.android.data.migration.MigrationPreparation
import app.pequenos.passos.android.data.migration.MigrationResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

private class FakeMigrationGateway : MigrationGateway {
    var preparation: MigrationPreparation = MigrationPreparation.Unavailable
    var fail = false
    val migrated = mutableListOf<ActiveChoice?>()
    override suspend fun prepare() = preparation
    override suspend fun migrate(choice: ActiveChoice?): MigrationResult {
        if (fail) throw IllegalStateException("falhou")
        migrated += choice
        return MigrationResult.Migrated(1, 1, 0, 0)
    }
}

private fun offer(needsChoice: Boolean) = MigrationOffer(1, 2, null, null, needsChoice)

@OptIn(ExperimentalCoroutinesApi::class)
class MigrationViewModelTest {
    private val gateway = FakeMigrationGateway()

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun nothingToMigrateFinishesAtOnce() {
        gateway.preparation = MigrationPreparation.NothingToMigrate
        assertTrue(MigrationViewModel(gateway).state.value.finished)
    }

    @Test fun unavailableAccountShowsTheErrorAndRetryReloads() {
        val vm = MigrationViewModel(gateway)
        assertTrue(vm.state.value.failed); assertFalse(vm.state.value.loading)
        gateway.preparation = MigrationPreparation.Ready(offer(false))
        vm.load()
        assertEquals(2, vm.state.value.offer!!.logCount); assertFalse(vm.state.value.failed)
    }

    @Test fun confirmWithoutChoiceMigratesAndFinishes() {
        gateway.preparation = MigrationPreparation.Ready(offer(false))
        val vm = MigrationViewModel(gateway)
        vm.confirm()
        assertEquals(listOf<ActiveChoice?>(null), gateway.migrated)
        assertTrue(vm.state.value.finished)
    }

    @Test fun confirmWaitsForTheChoiceWhenRequired() {
        gateway.preparation = MigrationPreparation.Ready(offer(true))
        val vm = MigrationViewModel(gateway)
        assertFalse(vm.state.value.canConfirm)
        vm.confirm()
        assertTrue(gateway.migrated.isEmpty())
        vm.onChoice(ActiveChoice.LOCAL)
        vm.confirm()
        assertEquals(listOf<ActiveChoice?>(ActiveChoice.LOCAL), gateway.migrated)
    }

    @Test fun declineFinishesWithoutMigrating() {
        gateway.preparation = MigrationPreparation.Ready(offer(false))
        val vm = MigrationViewModel(gateway)
        vm.decline()
        assertTrue(vm.state.value.finished); assertTrue(gateway.migrated.isEmpty())
    }

    @Test fun failedCopyKeepsTheScreenOpenForRetry() {
        gateway.preparation = MigrationPreparation.Ready(offer(false))
        gateway.fail = true
        val vm = MigrationViewModel(gateway)
        vm.confirm()
        assertTrue(vm.state.value.failed); assertFalse(vm.state.value.finished); assertFalse(vm.state.value.busy)
        gateway.fail = false
        vm.confirm()
        assertTrue(vm.state.value.finished)
        assertNull(gateway.migrated.single())
    }
}
