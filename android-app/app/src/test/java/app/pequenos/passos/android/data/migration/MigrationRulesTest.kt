package app.pequenos.passos.android.data.migration

import app.pequenos.passos.android.data.sync.habitRow
import app.pequenos.passos.android.domain.model.PlanLimits
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MigrationRulesTest {
    private fun habit(offset: Long = 0) = habitRow().copy(createdAt = Instant.parse("2026-12-01T00:00:00Z").plusSeconds(offset))

    @Test fun choiceOnlyInTheFreeOneAgainstOneCase() {
        assertTrue(MigrationRules.needsChoice(listOf(habit()), listOf(habit()), PlanLimits.FREE))
        assertFalse(MigrationRules.needsChoice(listOf(habit()), emptyList(), PlanLimits.FREE))
        assertFalse(MigrationRules.needsChoice(emptyList(), listOf(habit()), PlanLimits.FREE))
        assertFalse(MigrationRules.needsChoice(listOf(habit()), listOf(habit()), PlanLimits.PREMIUM))
    }

    @Test fun everythingFitsWhenThereIsRoom() {
        val r = MigrationRules.resolve(listOf(habit()), emptyList(), PlanLimits.FREE, null)
        assertTrue(r.localToArchive.isEmpty() && r.accountToArchive.isEmpty())
    }

    @Test fun localChoiceArchivesTheAccountHabit() {
        val account = habit(); val local = habit(1)
        val r = MigrationRules.resolve(listOf(local), listOf(account), PlanLimits.FREE, ActiveChoice.LOCAL)
        assertEquals(setOf(account.id), r.accountToArchive); assertTrue(r.localToArchive.isEmpty())
    }

    @Test fun accountChoiceOrNoChoiceArchivesTheLocalHabit() {
        val account = habit(); val local = habit(1)
        for (choice in listOf(ActiveChoice.ACCOUNT, null)) {
            val r = MigrationRules.resolve(listOf(local), listOf(account), PlanLimits.FREE, choice)
            assertEquals(setOf(local.id), r.localToArchive); assertTrue(r.accountToArchive.isEmpty())
        }
    }

    @Test fun overflowKeepsTheOldestLocalHabitsThatFit() {
        val a = habit(0); val b = habit(10); val c = habit(20)
        val r = MigrationRules.resolve(listOf(c, a, b), listOf(habit()), PlanLimits(activeHabits = 3, logsPerHabitPerDay = 1), null)
        assertEquals(setOf(c.id), r.localToArchive)
    }
}
