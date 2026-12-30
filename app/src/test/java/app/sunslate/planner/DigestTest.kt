package app.sunslate.planner

import app.sunslate.planner.core.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class DigestTest {
    private val today = LocalDate.of(2026, 12, 30)
    private fun task(title: String, start: Int? = null) = Task(title, title, day = today, start = start, created = today)

    @Test fun morningCountsAndOrdersByTime() {
        val m = Digest.morning(listOf(task("Later", 900), task("Early", 540)), emptyList(), emptyList(), today, true)
        assertEquals("Today: 2 tasks", m.title)
        assertEquals("09:00  Early", m.lines.first())
    }

    @Test fun eveningIsSilentOnAnEmptyDay() = assertNull(Digest.evening(emptyList(), emptyList(), today))

    @Test fun nextSkipsWhatHasPassed() {
        val tasks = listOf(task("A", 540), task("B", 900))
        assertEquals("B", Digest.next(tasks, emptyList(), today, 600)?.title)
        assertEquals("in 5 h", Digest.wait(300))
    }

    @Test fun streakSurvivesAnEmptyTodayButNotAGap() {
        val tasks = listOf(1L, 2L, 4L).map { task("T$it").copy(doneOn = today.minusDays(it)) }
        assertEquals(2, Digest.streak(tasks, emptyList(), today))
    }
}
