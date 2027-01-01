package app.sunslate.planner.core

/** The backup format, checked completely before any stored data is touched. */
object Backup {
    const val APP = "sunslate"
    const val VERSION = 2            // 1: data only. 2: adds "settings".
    const val MAX_BYTES = 5_000_000
    const val MAX_ROWS = 50_000

    private class Col(val name: String, val range: LongRange?, val required: Boolean = true, val filled: Boolean = false)
    private fun text(name: String, required: Boolean = true, filled: Boolean = false) = Col(name, null, required, filled)
    private fun int(name: String, range: LongRange, required: Boolean = true) = Col(name, range, required)

    private val DAY = -100_000L..200_000L
    private val MINUTE = 0L..1439L
    private val FLAG = 0L..1L

    private class Table(val key: List<String>, val columns: List<Col>)
    private val TABLES = linkedMapOf(
        "tasks" to Table(listOf("id"), listOf(text("id", filled = true), text("title", filled = true), text("notes"),
            int("priority", 0L..4L), int("due", DAY, false), int("day", DAY, false), int("start", MINUTE, false),
            int("duration", 1L..1440L), int("repeat", 0L..2L), int("remind", FLAG), int("done_on", DAY, false),
            int("created", DAY), text("spawned_id", required = false))),
        "events" to Table(listOf("id"), listOf(text("id", filled = true), text("title", filled = true), int("day", DAY),
            int("start", MINUTE), int("end", 1L..1440L), int("repeat", 0L..2L), int("block", FLAG), int("remind", FLAG))),
        "habits" to Table(listOf("id"), listOf(text("id", filled = true), text("name", filled = true), int("created", DAY))),
        "habit_schedule" to Table(listOf("habit_id", "from_day"),
            listOf(text("habit_id", filled = true), int("from_day", DAY), int("mask", 1L..127L))),
        "habit_log" to Table(listOf("habit_id", "day"), listOf(text("habit_id", filled = true), int("day", DAY))),
        "notes" to Table(listOf("id"), listOf(text("id", filled = true), text("body"), int("updated", 0L..Long.MAX_VALUE))),
    )
    val tableNames: List<String> get() = TABLES.keys.toList()

    /** Returns null when the file is safe to restore, otherwise a sentence saying what is wrong. */
    fun problem(app: Any?, version: Any?, tables: Map<String, List<Map<String, Any?>>?>): String? {
        if (app != APP) return "That is not a Sunslate backup."
        val v = whole(version) ?: return "That is not a Sunslate backup."
        if (v > VERSION) return "This backup was made by a newer version of Sunslate."
        if (v < 1) return "That is not a Sunslate backup."
        if (tables.values.sumOf { it?.size ?: 0 } > MAX_ROWS) return "The backup is too large."
        for ((name, table) in TABLES) {
            val rows = tables[name] ?: return "The backup is missing its $name list."
            val seen = HashSet<List<Any?>>()
            for (row in rows) {
                if (row.keys.any { k -> table.columns.none { it.name == k } }) return "Unknown field in $name."
                for (col in table.columns) {
                    val value = row[col.name]
                    if (value == null) { if (col.required) return "A $name entry has no ${col.name}."; continue }
                    if (col.range == null) {
                        if (value !is String || (col.filled && value.isBlank())) return "A $name entry has a bad ${col.name}."
                    } else if (whole(value)?.let { it in col.range } != true) return "A $name entry has a bad ${col.name}."
                }
                if (!seen.add(table.key.map { k -> row[k].let { whole(it) ?: it } })) return "The backup repeats an entry in $name."
                if (name == "events" && whole(row["end"])!! <= whole(row["start"])!!) return "An event ends before it starts."
            }
        }
        val habits = tables.getValue("habits")!!.map { it["id"] }.toSet()
        for (name in listOf("habit_schedule", "habit_log"))
            if (tables.getValue(name)!!.any { it["habit_id"] !in habits }) return "The backup has $name for a missing habit."
        return null
    }

    private fun whole(v: Any?): Long? = when (v) { is Int -> v.toLong(); is Long -> v; else -> null }

    /** Keeps only known preferences with sensible values; anything else is ignored. */
    fun settings(raw: Map<String, Any?>): Map<String, Any> {
        val out = linkedMapOf<String, Any>()
        (raw["name"] as? String)?.let { out["name"] = it.take(60) }
        for (k in listOf("mondayFirst", "onboarded", "sound", "haptics", "morning", "evening")) (raw[k] as? Boolean)?.let { out[k] = it }
        for (k in listOf("morningAt", "eveningAt")) whole(raw[k])?.let { if (it in MINUTE) out[k] = it.toInt() }
        whole(raw["avatar"])?.let { if (it in -3L..30L) out["avatar"] = it.toInt() }
        (raw["avatarParts"] as? String)?.let { if (it.length <= 60 && it.all { c -> c.isDigit() || c == ',' }) out["avatarParts"] = it }
        whole(raw["avatarColor"])?.let { if (it in 0L..7L) out["avatarColor"] = it.toInt() }
        whole(raw["remindEarly"])?.let { if (it in 0L..60L) out["remindEarly"] = it.toInt() }
        val from = whole(raw["workStart"])
        val to = whole(raw["workEnd"])
        if (from != null && to != null && from in MINUTE && to in MINUTE && to > from) {
            out["workStart"] = from.toInt(); out["workEnd"] = to.toInt()
        }
        return out
    }
}
