package app.sunslate.planner.core

import java.time.LocalDate

/** What the home screen widget shows: unfinished things for today, most pressing first. */
object Glance {
    data class Row(val id: String, val title: String, val minute: Int?, val habit: Boolean, val daysLate: Int = 0)
    data class View(val rows: List<Row>, val done: Int, val total: Int)

    fun today(tasks: List<Task>, habits: List<Habit>, today: LocalDate): View {
        val late = tasks.filter { Rules.needsAttention(it, today) }
        val lateIds = late.mapTo(HashSet()) { it.id }
        val mine = tasks.filter { it.id !in lateIds && (Rules.onDate(it, today) && it.doneOn == null || it.doneOn == today) }
        val routine = habits.filter { it.scheduledOn(today) }
        val open = mine.filter { it.doneOn == null && Rules.canComplete(it, today) }
        val rows = late.sortedBy { it.due ?: it.day }.map {
            Row(it.id, it.title, null, false, java.time.temporal.ChronoUnit.DAYS.between(it.due ?: it.day, today).toInt())
        } +
            open.sortedWith(compareBy<Task> { it.start ?: Int.MAX_VALUE }.thenByDescending { it.priority })
                .map { Row(it.id, it.title, it.start, false) } +
            routine.filter { today !in it.done }.map { Row(it.id, it.name, null, true) }
        val done = mine.count { it.doneOn != null } + routine.count { today in it.done }
        return View(rows, done, mine.size + late.size + routine.size)
    }
}
