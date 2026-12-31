package app.sunslate.planner.core

import java.time.LocalDate

/** The words of the daily notifications and the "Next up" card. Pure, so it can be tested. */
object Digest {
    data class Message(val title: String, val lines: List<String>)
    data class Next(val title: String, val start: Int)

    private fun count(n: Int, one: String) = "$n $one" + if (n == 1) "" else "s"

    private fun open(tasks: List<Task>, day: LocalDate) =
        tasks.filter { it.doneOn == null && (Rules.onDate(it, day) || Rules.needsAttention(it, day)) }

    fun morning(tasks: List<Task>, events: List<Event>, habits: List<Habit>, day: LocalDate, h24: Boolean): Message {
        val todo = open(tasks, day)
        val now = events.filter { it.occursOn(day) }
        val routine = habits.filter { it.scheduledOn(day) && day !in it.done }
        val parts = listOfNotNull(
            count(todo.size, "task").takeIf { todo.isNotEmpty() },
            count(now.size, "event").takeIf { now.isNotEmpty() },
            count(routine.size, "habit").takeIf { routine.isNotEmpty() },
        )
        if (parts.isEmpty()) return Message("Nothing planned yet", listOf("Take one minute to plan your day."))
        val timed = now.map { it.start to it.title } +
            todo.filter { it.day == day && it.start != null }.map { it.start!! to it.title }
        val lines = timed.sortedBy { it.first }.map { Planner.clock(it.first, h24) + "  " + it.second } +
            todo.filter { it.due == day }.map { "Deadline today: ${it.title}" } +
            tasks.filter { it.doneOn == null && it.due == day.plusDays(1) }.map { "Due tomorrow: ${it.title}" } +
            todo.filter { !(it.day == day && it.start != null) && it.due != day }.map { "• ${it.title}" } +
            routine.map { "Habit: ${it.name}" }
        return Message("Today: " + parts.joinToString(", "), lines.take(6))
    }

    /** Null when there is nothing worth interrupting an evening for. */
    fun evening(tasks: List<Task>, habits: List<Habit>, day: LocalDate): Message? {
        val todo = open(tasks, day)
        val routine = habits.filter { it.scheduledOn(day) && day !in it.done }
        val names = todo.map { it.title } + routine.map { it.name }
        if (names.isNotEmpty()) return Message("${count(names.size, "thing")} still open today", names.take(5).map { "• $it" })
        val done = tasks.count { it.doneOn == day } + habits.count { day in it.done }
        return if (done == 0) null else Message("Everything is done", listOf("You finished ${count(done, "thing")} today. Rest well."))
    }

    /** The one task to do now, and why it was chosen. */
    fun pick(tasks: List<Task>, today: LocalDate, minute: Int): Pair<Task, String>? {
        val open = tasks.filter { it.doneOn == null && (Rules.onDate(it, today) || Rules.needsAttention(it, today)) }
        val late = open.filter { Rules.needsAttention(it, today) }
        fun first(list: List<Task>, why: String) = list.minWithOrNull(
            compareByDescending<Task> { it.priority }.thenBy { it.due ?: LocalDate.MAX }.thenBy { it.start ?: 1440 }.thenBy { it.created },
        )?.let { it to why }
        return first(open.filter { it.day == today && it.start != null && it.start in (minute - 30)..(minute + 60) }, "it is time")
            ?: first(late, "waiting from before")
            ?: first(open.filter { it.due == today }, "due today")
            ?: first(open.filter { it.priority >= 3 }, "important")
            ?: first(open, "next on your list")
    }

    fun next(tasks: List<Task>, events: List<Event>, day: LocalDate, minute: Int): Next? =
        (events.filter { it.occursOn(day) && it.start >= minute }.map { Next(it.title, it.start) } +
            tasks.filter { it.doneOn == null && it.day == day && it.start != null && it.start >= minute }
                .map { Next(it.title, it.start!!) }).minByOrNull { it.start }

    fun wait(minutes: Int) = when {
        minutes <= 0 -> "now"
        minutes < 60 -> "in $minutes min"
        else -> "in ${minutes / 60} h" + if (minutes % 60 == 0) "" else " ${minutes % 60} min"
    }
}
