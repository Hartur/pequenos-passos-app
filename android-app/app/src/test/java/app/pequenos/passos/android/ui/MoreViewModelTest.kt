package app.pequenos.passos.android.ui

import app.pequenos.passos.android.data.MutableClock
import app.pequenos.passos.android.data.db.AppDatabase
import app.pequenos.passos.android.data.inMemoryDatabase
import app.pequenos.passos.android.data.repository.HabitRepository
import app.pequenos.passos.android.data.repository.PreferencesRepository
import app.pequenos.passos.android.domain.model.HabitDraft
import app.pequenos.passos.android.domain.model.HabitResult
import app.pequenos.passos.android.domain.model.PlanLimits
import app.pequenos.passos.android.ui.more.MoreUiState
import app.pequenos.passos.android.ui.more.MoreViewModel
import app.pequenos.passos.android.ui.more.SyncState
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class MoreViewModelTest {
    private val clock = MutableClock(Instant.parse("2026-12-16T12:00:00Z"))
    private val limits = PlanLimits(activeHabits = 2, logsPerHabitPerDay = 1)
    private lateinit var db: AppDatabase
    private lateinit var habits: HabitRepository
    private lateinit var vm: MoreViewModel

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        db = inMemoryDatabase()
        habits = HabitRepository(db, limits, clock)
        vm = MoreViewModel(habits, PreferencesRepository(db), limits)
    }

    @After fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    private suspend fun await(predicate: (MoreUiState) -> Boolean): MoreUiState =
        withTimeout(10_000) { vm.state.first { !it.loading && predicate(it) } }

    private suspend fun create(name: String) =
        (habits.create(HabitDraft(name = name, category = "leitura", startDate = LocalDate.of(2026, 12, 1))) as HabitResult.Saved).habit

    @Test fun `starts without account, with the notification preference on and no usage`() = runBlocking {
        val state = await { true }
        assertEquals(SyncState.NO_ACCOUNT, state.syncState)
        assertTrue(state.openDetailsAfterNotification)
        assertEquals(0, state.activeHabits)
        assertEquals(2, state.activeLimit)
    }

    @Test fun `toggling the preference persists it`() = runBlocking {
        await { true }
        vm.setOpenDetailsAfterNotification(false)
        assertFalse(await { !it.openDetailsAfterNotification }.openDetailsAfterNotification)
        vm.setOpenDetailsAfterNotification(true)
        assertTrue(await { it.openDetailsAfterNotification }.openDetailsAfterNotification)
        // Uma nova tela lê o mesmo valor guardado.
        val reopened = MoreViewModel(habits, PreferencesRepository(db), limits)
        assertTrue(reopened.state.first { !it.loading }.openDetailsAfterNotification)
    }

    @Test fun `usage counts only active habits`() = runBlocking {
        create("Leitura")
        val walking = create("Caminhada")
        assertEquals(2, await { it.activeHabits == 2 }.activeHabits)
        habits.archive(walking.id)
        assertEquals(1, await { it.activeHabits == 1 }.activeHabits)
    }
}
