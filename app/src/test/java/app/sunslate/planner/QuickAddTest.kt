package app.sunslate.planner

import app.sunslate.planner.core.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class QuickAddTest {
    private val today = LocalDate.of(2026, 12, 31) // a Thursday
    private fun parse(s: String) = QuickAdd.parse(s, today)

    @Test fun dayAndTime() = assertEquals(QuickAdd.Result("Call mom", today.plusDays(1), 17 * 60), parse("Call mom tomorrow 5pm"))
    @Test fun timeAloneMeansToday() = assertEquals(QuickAdd.Result("Gym", today, 18 * 60 + 30), parse("Gym at 18:30"))
    @Test fun weekday() = assertEquals(today.plusDays(1), parse("Pay rent on Friday").day)
    @Test fun ordinaryWordsStay() {
        assertEquals(QuickAdd.Result("Buy 5 eggs", null, null), parse("Buy 5 eggs"))
        assertEquals("Read today in history", parse("Read today in history").title)
        assertEquals(QuickAdd.Result("tomorrow", null, null), parse("tomorrow"))
    }
    @Test fun pickPrefersWhatIsOverdue() {
        val old = Task("a", "Old", day = today.minusDays(2), created = today)
        val new = Task("b", "New", day = today, created = today)
        assertEquals("Old", Digest.pick(listOf(new, old), today, 600)?.first?.title)
    }
}
