package app.sunslate.planner

import app.sunslate.planner.core.*
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class GlanceTest {
    private val today = LocalDate.of(2027, 1, 2)
    private fun task(id: String, day: LocalDate? = today, start: Int? = null, doneOn: LocalDate? = null) =
        Task(id, id, day = day, start = start, doneOn = doneOn, created = today.minusDays(3))

    @Test fun lateFirstThenByTimeThenHabits() {
        val habit = Habit("h", "Read", today.minusDays(1), listOf(Schedule(today.minusDays(1), 127)))
        val view = Glance.today(listOf(task("anytime"), task("nine", start = 540), task("old", day = today.minusDays(1)),
            task("done", doneOn = today), task("later", day = today.plusDays(1))), listOf(habit), today)
        assertEquals(listOf("old", "nine", "anytime", "h"), view.rows.map { it.id })
        assertEquals(1, view.rows.first().daysLate)
        assertEquals(1, view.done)
        assertEquals(5, view.total)
    }

    @Test fun nothingPlanned() {
        val view = Glance.today(emptyList(), emptyList(), today)
        assertEquals(0, view.total)
        assertEquals(0, view.rows.size)
    }
}
