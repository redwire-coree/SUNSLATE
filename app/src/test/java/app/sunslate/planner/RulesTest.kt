package app.sunslate.planner

import app.sunslate.planner.core.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class RulesTest {
    private val today = LocalDate.of(2026, 12, 29)
    private fun task(due: LocalDate? = null, day: LocalDate? = null, repeat: Repeat = Repeat.NONE, done: LocalDate? = null) =
        Task("a", "A", due = due, day = day, repeat = repeat, doneOn = done, created = today.minusDays(9))

    @Test fun missedDeadlineAndMissedPlanAreDifferent() {
        assertEquals("Overdue", Rules.label(task(due = today.minusDays(1), day = today.minusDays(2)), today))
        assertEquals("Reschedule", Rules.label(task(due = today.plusDays(3), day = today.minusDays(1)), today))
        assertNull(Rules.label(task(due = today, day = today), today))
        assertNull(Rules.label(task(due = today.minusDays(1), done = today), today))
    }
    @Test fun movingClearsLatenessAndKeepsLaterDeadlines() {
        val late = Rules.moved(task(due = today.minusDays(2), day = today.minusDays(3)), today)
        assertFalse(Rules.needsAttention(late, today))
        assertEquals(today, late.due)
        assertEquals(today.plusDays(5), Rules.moved(task(due = today.plusDays(5)), today).due)
        assertNull(Rules.moved(task(), today).due)
    }
    @Test fun filtersUseTheSameDefinitions() {
        val missed = task(day = today.minusDays(1))
        assertTrue(TaskFilter.LATE.matches(missed, today))
        assertTrue(TaskFilter.OPEN.matches(missed, today))
        assertTrue(TaskFilter.COMPLETED.matches(task(done = today), today))
        assertFalse(TaskFilter.LATE.matches(task(day = today), today))
    }
    @Test fun tomorrowsWorkCannotBeFinishedToday() {
        val t = task(day = today.plusDays(1))
        assertFalse(Rules.canComplete(t, today))
        assertNull(Completion.complete(t, today) { "x" })
        assertTrue(Rules.canComplete(task(due = today.plusDays(3)), today)) // a deadline may be met early
    }

    private var ids = 0
    private fun complete(t: Task, on: LocalDate = today) = Completion.complete(t, on) { "next${++ids}" }

    @Test fun completingOnceSpawnsOneAndADuplicateTapDoesNothing() {
        val c = complete(task(day = today, repeat = Repeat.DAILY))!!
        assertEquals(today.plusDays(1), c.add!!.day)
        assertEquals(c.add!!.id, c.task.spawnedId)
        assertNull(complete(c.task))
    }
    @Test fun undoBeforeNextIsDoneRemovesIt() {
        val c = complete(task(day = today, repeat = Repeat.DAILY))!!
        val u = Completion.undo(c.task, c.add)!!
        assertEquals(c.add!!.id, u.remove)
        assertNull(u.task.doneOn)
        assertNull(u.task.spawnedId)
    }
    @Test fun undoAfterNextIsDoneKeepsBothAndCompletingAgainAddsNothing() {
        val c = complete(task(day = today, repeat = Repeat.DAILY))!!
        val u = Completion.undo(c.task, c.add!!.copy(doneOn = today))!!
        assertNull(u.remove)
        assertEquals(c.add!!.id, u.task.spawnedId)
        assertNull(complete(u.task)!!.add)
    }
    @Test fun undoOfAnOpenTaskDoesNothing() = assertNull(Completion.undo(task(), null))
    @Test fun weeklyMovesBothDatesAcrossTheYear() {
        val n = complete(task(day = today, due = today.plusDays(2), repeat = Repeat.WEEKLY))!!.add!!
        assertEquals(LocalDate.of(2027, 1, 5), n.day)
        assertEquals(LocalDate.of(2027, 1, 7), n.due)
    }
    @Test fun deadlineOnlyRepeatKeepsNoPlannedDayAndSkipsToTheFuture() {
        val n = complete(task(due = today.minusDays(20), repeat = Repeat.WEEKLY))!!.add!!
        assertNull(n.day)
        assertTrue(n.due!!.isAfter(today))
        assertEquals(today.minusDays(20).dayOfWeek, n.due!!.dayOfWeek)
    }
    @Test fun dailyAcrossAMonthEnd() {
        val d = LocalDate.of(2026, 11, 30)
        assertEquals(LocalDate.of(2026, 12, 1), complete(task(day = d, repeat = Repeat.DAILY), d)!!.add!!.day)
    }
}
