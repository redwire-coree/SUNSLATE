package app.sunslate.planner.core

import java.time.LocalDate

/**
 * One definition of "late", used by every screen.
 * Overdue: the deadline has passed. Reschedule: the planned day has passed but no deadline has.
 */
object Rules {
    fun overdue(t: Task, today: LocalDate) = t.doneOn == null && t.due?.isBefore(today) == true
    fun reschedule(t: Task, today: LocalDate) = t.doneOn == null && t.day?.isBefore(today) == true && !overdue(t, today)
    fun needsAttention(t: Task, today: LocalDate) = overdue(t, today) || reschedule(t, today)
    fun label(t: Task, today: LocalDate): String? =
        if (overdue(t, today)) "Overdue" else if (reschedule(t, today)) "Reschedule" else null

    /** A task belongs to a date when it is planned for it or its deadline falls on it. */
    fun onDate(t: Task, d: LocalDate) = t.day == d || t.due == d

    /** True when this open timed item shares time with another commitment that day. */
    fun clashes(slot: Slot, busy: List<Slot>) = Planner.conflicts(slot, busy) > 1
}

enum class TaskFilter(val label: String) {
    OPEN("Open"), TODAY("Today"), UPCOMING("Upcoming"), OVERDUE("Overdue"), RESCHEDULE("Reschedule"),
    UNSCHEDULED("Unscheduled"), HIGH("High priority"), COMPLETED("Completed");

    fun matches(t: Task, today: LocalDate): Boolean {
        val open = t.doneOn == null
        return when (this) {
            OPEN -> open
            TODAY -> open && Rules.onDate(t, today)
            UPCOMING -> open && (t.day?.isAfter(today) == true || t.due?.isAfter(today) == true)
            OVERDUE -> Rules.overdue(t, today)
            RESCHEDULE -> Rules.reschedule(t, today)
            UNSCHEDULED -> open && t.start == null
            HIGH -> open && t.priority >= 3
            COMPLETED -> !open
        }
    }
}

/**
 * Completing a repeating task creates its next occurrence exactly once.
 * Undo removes that occurrence only while it is still open, so finished work is never deleted.
 */
object Completion {
    data class Change(val task: Task, val add: Task? = null, val remove: String? = null)

    fun complete(t: Task, today: LocalDate, newId: () -> String): Change? {
        if (t.doneOn != null) return null
        if (t.repeat == Repeat.NONE || t.spawnedId != null) return Change(t.copy(doneOn = today))
        var due = t.due
        var day = t.day ?: if (t.due == null) today else null
        do {
            due = due?.let { Planner.next(it, t.repeat) }
            day = day?.let { Planner.next(it, t.repeat) }
        } while ((day ?: due)?.let { !it.isAfter(today) } == true)
        val next = t.copy(id = newId(), due = due, day = day, doneOn = null, created = today, spawnedId = null)
        return Change(t.copy(doneOn = today, spawnedId = next.id), add = next)
    }

    fun undo(t: Task, next: Task?): Change? {
        if (t.doneOn == null) return null
        return if (next != null && next.doneOn == null) Change(t.copy(doneOn = null, spawnedId = null), remove = next.id)
        else Change(t.copy(doneOn = null))
    }
}
