package app.pequenos.passos.android.domain

import app.pequenos.passos.android.domain.model.LogStatus
import app.pequenos.passos.android.domain.model.RecordState
import app.pequenos.passos.android.domain.rules.RecordStates
import app.pequenos.passos.android.domain.rules.TodayRules
import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecordStatesTest {
    private fun d(s: String) = LocalDate.parse(s)

    @Test
    fun `quantity zero is not done, below the goal is partial and the goal or more is done`() {
        val goal = BigDecimal("10")
        assertEquals(LogStatus.NOT_DONE, RecordStates.statusForQuantity(BigDecimal.ZERO, goal))
        assertEquals(LogStatus.PARTIALLY_DONE, RecordStates.statusForQuantity(BigDecimal("5"), goal))
        assertEquals(LogStatus.PARTIALLY_DONE, RecordStates.statusForQuantity(BigDecimal("9.999"), goal))
        assertEquals(LogStatus.DONE, RecordStates.statusForQuantity(BigDecimal("10.0"), goal))
        assertEquals(LogStatus.DONE, RecordStates.statusForQuantity(BigDecimal("12"), goal))
    }

    @Test
    fun `day state summarises the scheduled habits`() {
        assertEquals(RecordState.NONE, RecordStates.dayState(emptyList()))
        assertEquals(RecordState.DONE, RecordStates.dayState(listOf(RecordState.DONE, RecordState.DONE)))
        assertEquals(RecordState.PARTIAL, RecordStates.dayState(listOf(RecordState.DONE, RecordState.NONE)))
        assertEquals(RecordState.PARTIAL, RecordStates.dayState(listOf(RecordState.PARTIAL, RecordState.NOT_DONE)))
        assertEquals(RecordState.NOT_DONE, RecordStates.dayState(listOf(RecordState.NOT_DONE, RecordState.NONE)))
        assertEquals(RecordState.NONE, RecordStates.dayState(listOf(RecordState.NONE)))
    }

    @Test
    fun `the latest log of the day wins and ties are broken by id`() {
        val older = log(1, "2026-12-15", LogStatus.DONE, order = 1)
        val newer = log(1, "2026-12-15", LogStatus.NOT_DONE, order = 2)
        assertEquals(newer, RecordStates.latest(listOf(newer, older)))
        assertNull(RecordStates.latest(emptyList()))
    }

    @Test
    fun `today lists only scheduled habits, from the start date, with that day's logs`() {
        val habits = listOf(habit(1), habit(2, startDate = "2026-12-20"), habit(3, archived = true))
        val items = TodayRules.itemsFor(
            d("2026-12-16"), habits,
            listOf(log(1, "2026-12-16", LogStatus.DONE), log(1, "2026-12-15", LogStatus.NOT_DONE)),
        )
        assertEquals(listOf(habitId(1)), items.map { it.habit.id })
        assertEquals(RecordState.DONE, items.single().state)
    }

    @Test
    fun `week states use the last status of each day`() {
        val logs = listOf(
            log(1, "2026-12-14", LogStatus.NOT_DONE, order = 1),
            log(1, "2026-12-14", LogStatus.DONE, order = 2),
            log(1, "2026-12-15", LogStatus.NOT_DONE, order = 3),
        )
        val days = listOf(d("2026-12-14"), d("2026-12-15"), d("2026-12-16"))
        assertEquals(
            listOf(RecordState.DONE, RecordState.NOT_DONE, RecordState.NONE),
            TodayRules.weekStates(days, listOf(habit(1, startDate = "2026-12-01")), logs),
        )
    }
}
