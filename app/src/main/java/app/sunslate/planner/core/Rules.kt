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

    /** Replans a task for [date]. A deadline that would already be missed by then moves with it. */
    fun moved(t: Task, date: LocalDate) = t.copy(day = date, due = t.due?.let { if (it.isBefore(date)) date else it })

    /** Work planned for a later day cannot be ticked off before that day arrives. */
    fun canComplete(t: Task, today: LocalDate) = t.day?.isAfter(today) != true

    /** A task belongs to a date when it is planned for it or its deadline falls on it. */
    fun onDate(t: Task, d: LocalDate) = t.day == d || t.due == d

    /** True when this open timed item shares time with another commitment that day. */
    fun clashes(slot: Slot, busy: List<Slot>) = Planner.conflicts(slot, busy) > 1
}

enum class TaskFilter(val label: String) {
    OPEN("To do"), LATE("Late"), COMPLETED("Done");

    fun matches(t: Task, today: LocalDate) = when (this) {
        OPEN -> t.doneOn == null
        LATE -> Rules.needsAttention(t, today)
        COMPLETED -> t.doneOn != null
    }
}

/**
 * Completing a repeating task creates its next occurrence exactly once.
 * Undo removes that occurrence only while it is still open, so finished work is never deleted.
 */
object Completion {
    data class Change(val task: Task, val add: Task? = null, val remove: String? = null)

    fun complete(t: Task, today: LocalDate, newId: () -> String): Change? {
        if (t.doneOn != null || !Rules.canComplete(t, today)) return null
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
