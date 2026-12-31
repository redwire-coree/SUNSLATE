package app.sunslate.planner.core

import java.time.DayOfWeek
import java.time.LocalDate

/** Reads "Call mom tomorrow 5pm" into a title, a day and a time. Only unmistakable words count. */
object QuickAdd {
    data class Result(val title: String, val day: LocalDate?, val start: Int?)

    private fun rx(s: String) = Regex(s, RegexOption.IGNORE_CASE)
    private val twelve = rx("""(?<![\w:])(?:at\s+)?(1[0-2]|0?[1-9])(?::([0-5]\d))?\s*([ap])\.?m\b\.?""")
    private val clock = rx("""(?<![\w:])(?:at\s+)?([01]?\d|2[0-3]):([0-5]\d)(?![\w:])""")
    // At the start or the end only, so "Read Today in history" keeps its words.
    private const val DAY = """(today|tonight|tomorrow|(?:on\s+|next\s+)?(?:monday|tuesday|wednesday|thursday|friday|saturday|sunday))"""
    private val dayAtEnd = rx("""(?<=\s)$DAY\s*$""")
    private val dayAtStart = rx("""^\s*$DAY(?=\s)""")

    fun parse(text: String, today: LocalDate): Result {
        var rest = text
        var start: Int? = null
        var day: LocalDate? = null
        twelve.find(rest)?.let { m ->
            val (h, min, half) = m.destructured
            start = (h.toInt() % 12 + if (half.lowercase() == "p") 12 else 0) * 60 + (min.toIntOrNull() ?: 0)
            rest = rest.removeRange(m.range)
        } ?: clock.find(rest)?.let { m ->
            start = m.groupValues[1].toInt() * 60 + m.groupValues[2].toInt()
            rest = rest.removeRange(m.range)
        }
        rest = rest.replace(Regex("\\s+"), " ").trim()
        (dayAtEnd.find(rest) ?: dayAtStart.find(rest))?.let { m ->
            val word = m.groupValues[1].lowercase().split(Regex("\\s+")).last()
            day = when (word) {
                "today", "tonight" -> today
                "tomorrow" -> today.plusDays(1)
                else -> {
                    val ahead = (DayOfWeek.valueOf(word.uppercase()).value - today.dayOfWeek.value + 7) % 7
                    today.plusDays(if (ahead == 0) 7L else ahead.toLong())
                }
            }
            if (word == "tonight" && start == null) start = 20 * 60
            rest = rest.removeRange(m.range).trim()
        }
        if (rest.isEmpty()) return Result(text.trim(), null, null)
        if (start != null && day == null) day = today
        return Result(rest, day, start)
    }
}
