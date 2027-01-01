package app.sunslate.planner.core

import java.time.LocalDate

enum class Repeat { NONE, DAILY, WEEKLY }

data class Task(
    val id: String, val title: String, val notes: String = "",
    val priority: Int = 0,                 // 0 none .. 4 urgent
    val due: LocalDate? = null,            // deadline, distinct from the scheduled slot
    val day: LocalDate? = null, val start: Int? = null, // scheduled day + minute of day
    val duration: Int = 30, val repeat: Repeat = Repeat.NONE,
    val remind: Boolean = false, val doneOn: LocalDate? = null,
    val created: LocalDate, val spawnedId: String? = null,
)

data class Event(
    val id: String, val title: String, val day: LocalDate, val start: Int, val end: Int,
    val repeat: Repeat = Repeat.NONE, val block: Boolean = false, val remind: Boolean = false,
) {
    fun occursOn(d: LocalDate): Boolean = when (repeat) {
        Repeat.NONE -> d == day
        Repeat.DAILY -> !d.isBefore(day)
        Repeat.WEEKLY -> !d.isBefore(day) && d.dayOfWeek == day.dayOfWeek
    }
}

/** A schedule version: weekday mask (bit 0 = Monday) in force from [from]. */
data class Schedule(val from: LocalDate, val mask: Int)

data class Habit(
    val id: String, val name: String, val created: LocalDate,
    val schedules: List<Schedule>, val done: Set<LocalDate> = emptySet(),
) {
    fun maskOn(d: LocalDate): Int = schedules.filter { !it.from.isAfter(d) }.maxByOrNull { it.from }?.mask ?: 0
    fun scheduledOn(d: LocalDate): Boolean =
        !d.isBefore(created) && maskOn(d) and (1 shl (d.dayOfWeek.value - 1)) != 0
}

/** What got finished lately, for the week card. [days] holds one date per finished thing. */
object Week {
    /** Counts for the seven days ending today, oldest first. */
    fun counts(days: List<LocalDate>, today: LocalDate): List<Int> = (6L downTo 0L).map { back -> days.count { it == today.minusDays(back) } }

    /** Days in a row with something finished. A today with nothing yet does not break the run. */
    fun run(days: List<LocalDate>, today: LocalDate): Int {
        val active = days.toHashSet()
        var day = if (today in active) today else today.minusDays(1)
        var count = 0
        while (day in active) { count++; day = day.minusDays(1) }
        return count
    }
}

object Streaks {
    /** Consecutive scheduled days completed. Unscheduled days never break it; today only counts once done. */
    fun current(h: Habit, today: LocalDate): Int {
        var d = today
        var n = 0
        if (d !in h.done) d = d.minusDays(1)
        while (!d.isBefore(h.created)) {
            if (h.scheduledOn(d)) { if (d in h.done) n++ else break }
            d = d.minusDays(1)
        }
        return n
    }

    fun best(h: Habit, today: LocalDate): Int {
        var d = h.created
        var run = 0
        var best = 0
        while (!d.isAfter(today)) {
            if (h.scheduledOn(d)) {
                if (d in h.done) { run++; best = maxOf(best, run) } else if (d != today) run = 0
            }
            d = d.plusDays(1)
        }
        return best
    }

    /** done / scheduled over the last [days]; null when nothing was scheduled. An unfinished today is left out. */
    fun rate(h: Habit, today: LocalDate, days: Int = 30): Pair<Int, Int>? {
        var due = 0
        var done = 0
        for (i in 0 until days) {
            val d = today.minusDays(i.toLong())
            if (!h.scheduledOn(d) || (i == 0 && d !in h.done)) continue
            due++
            if (d in h.done) done++
        }
        return if (due == 0) null else done to due
    }
}

data class Slot(val start: Int, val end: Int)
data class Proposal(val task: Task, val start: Int, val reason: String)
data class Plan(val placed: List<Proposal>, val unfit: List<Task>)

object Planner {
    fun busy(day: LocalDate, tasks: List<Task>, events: List<Event>): List<Slot> =
        (events.filter { it.occursOn(day) }.map { Slot(it.start, it.end) } +
            tasks.filter { it.day == day && it.start != null && it.doneOn == null }
                .map { Slot(it.start!!, it.start + it.duration) }).sortedBy { it.start }

    fun overlaps(a: Slot, b: Slot) = a.start < b.end && b.start < a.end

    fun conflicts(slot: Slot, busy: List<Slot>) = busy.count { overlaps(slot, it) }

    /**
     * Greedy first-fit: overdue and nearest deadline first, then priority. It only proposes;
     * existing commitments are never moved. Not guaranteed optimal.
     */
    fun suggest(
        day: LocalDate, tasks: List<Task>, events: List<Event>,
        workStart: Int, workEnd: Int, earliest: Int = 0, buffer: Int = 10, today: LocalDate = day,
    ): Plan {
        val taken = busy(day, tasks, events).toMutableList()
        val candidates = tasks
            .filter { it.doneOn == null && it.start == null && (it.day == null || !it.day.isAfter(day)) }
            .sortedWith(compareBy<Task> { it.due ?: LocalDate.MAX }.thenByDescending { it.priority }.thenBy { it.created })
        val placed = mutableListOf<Proposal>()
        val unfit = mutableListOf<Task>()
        for (t in candidates) {
            var at = roundUp(maxOf(workStart, earliest))
            for (s in taken.sortedBy { it.start }) {
                if (at + t.duration + buffer <= s.start) break
                if (s.end + buffer > at) at = roundUp(s.end + buffer)
            }
            if (at + t.duration <= workEnd) {
                placed += Proposal(t, at, reason(t, day, today))
                taken += Slot(at, at + t.duration)
            } else unfit += t
        }
        return Plan(placed, unfit)
    }

    private fun roundUp(m: Int) = (m + 4) / 5 * 5

    private fun reason(t: Task, day: LocalDate, today: LocalDate) = when {
        Rules.overdue(t, today) -> "overdue"
        t.due != null && t.due.isBefore(day) -> "deadline is before this day"
        t.due == day -> "due that day"
        t.due != null -> "due " + t.due
        t.priority >= 3 -> "high priority"
        else -> "fits the free time"
    }

    fun next(d: LocalDate, r: Repeat): LocalDate = if (r == Repeat.WEEKLY) d.plusWeeks(1) else d.plusDays(1)

    fun clock(m: Int, h24: Boolean): String {
        val h = (m / 60) % 24
        val mm = (m % 60).toString().padStart(2, '0')
        return if (h24) "${h.toString().padStart(2, '0')}:$mm"
        else "${if (h % 12 == 0) 12 else h % 12}:$mm ${if (h < 12) "AM" else "PM"}"
    }
}
