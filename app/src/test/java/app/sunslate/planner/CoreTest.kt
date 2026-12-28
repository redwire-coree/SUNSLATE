package app.sunslate.planner

import app.sunslate.planner.core.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class CoreTest {
    private val mon = LocalDate.of(2026, 12, 21)
    private fun habit(mask: Int, vararg done: LocalDate) =
        Habit("h", "Read", mon, listOf(Schedule(mon, mask)), done.toSet())
    private fun task(id: String, pri: Int = 0, due: LocalDate? = null, dur: Int = 30) =
        Task(id, id, priority = pri, due = due, duration = dur, created = mon)

    @Test fun unscheduledDaysDoNotBreakStreak() { // Mon, Wed, Fri
        val h = habit(0b0010101, mon, mon.plusDays(2), mon.plusDays(4))
        assertEquals(3, Streaks.current(h, mon.plusDays(5)))
        assertEquals(3, Streaks.best(h, mon.plusDays(5)))
    }
    @Test fun missedDayBreaksButPendingTodayDoesNot() {
        val h = habit(127, mon, mon.plusDays(2), mon.plusDays(3))
        assertEquals(2, Streaks.current(h, mon.plusDays(4)))
        assertEquals(0, Streaks.current(h, mon.plusDays(5)))
        assertEquals(3 to 4, Streaks.rate(h, mon.plusDays(4)))
    }
    @Test fun scheduleChangeKeepsHistory() {
        val h = Habit("h", "x", mon, listOf(Schedule(mon, 127), Schedule(mon.plusDays(2), 0b0000100)),
            setOf(mon, mon.plusDays(1), mon.plusDays(2)))
        assertEquals(3, Streaks.current(h, mon.plusDays(4)))
    }
    @Test fun plannerAvoidsCommitmentsAndOrdersByDeadline() {
        val ev = Event("e", "Class", mon, 9 * 60, 10 * 60)
        val p = Planner.suggest(mon, listOf(task("later", 4), task("due", due = mon)), listOf(ev), 540, 720)
        assertEquals(listOf("due", "later"), p.placed.map { it.task.id })
        assertEquals(610, p.placed[0].start)
        assertEquals(650, p.placed[1].start)
    }
    @Test fun plannerReportsWhatCannotFit() {
        val p = Planner.suggest(mon, listOf(task("big", dur = 200)), emptyList(), 540, 660)
        assertTrue(p.placed.isEmpty())
        assertEquals("big", p.unfit.single().id)
    }
    @Test fun plannerRespectsEarliestAndEndOfDay() {
        val p = Planner.suggest(mon, listOf(task("a")), emptyList(), 540, 1080, earliest = 1042)
        assertEquals(1045, p.placed.single().start)
    }
    @Test fun recurrenceAcrossMonthYearAndLeapDay() {
        assertEquals(LocalDate.of(2028, 2, 29), Planner.next(LocalDate.of(2028, 2, 28), Repeat.DAILY))
        assertEquals(LocalDate.of(2027, 1, 4), Planner.next(LocalDate.of(2026, 12, 28), Repeat.WEEKLY))
        val e = Event("e", "w", mon, 0, 30, Repeat.WEEKLY)
        assertTrue(e.occursOn(mon.plusWeeks(3)))
        assertFalse(e.occursOn(mon.plusDays(1)))
        assertFalse(e.occursOn(mon.minusWeeks(1)))
    }
    @Test fun touchingSlotsDoNotConflict() {
        assertEquals(0, Planner.conflicts(Slot(600, 660), listOf(Slot(540, 600), Slot(660, 700))))
        assertEquals("12:05 AM", Planner.clock(5, false))
    }
}
