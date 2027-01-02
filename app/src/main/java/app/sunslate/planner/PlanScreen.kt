package app.sunslate.planner

import android.view.Gravity
import android.view.View
import android.widget.*
import app.sunslate.planner.core.*
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

internal fun MainActivity.plan() {
    val today = LocalDate.now()
    val head = ui.row()
    val title = ui.title(day.format(DateTimeFormatter.ofPattern(if (day.year == today.year) "MMM" else "MMM yy"))).apply {
        maxLines = 1
        gravity = android.view.Gravity.CENTER_VERTICAL
        contentDescription = day.format(DateTimeFormatter.ofPattern("MMMM yyyy"))
        setAutoSizeTextTypeUniformWithConfiguration(14, 28, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
    }
    head.addView(title, ui.lp(0, ui.dp(52), 1f).apply { marginEnd = ui.dp(6) })
    run {
        val unit = if (month) "month" else "week"
        head.addView(ui.icon(R.drawable.ic_back, "Previous $unit") { pick(if (month) day.minusMonths(1) else day.minusWeeks(1)) })
        head.addView(ui.icon(R.drawable.ic_next, "Next $unit") { pick(if (month) day.plusMonths(1) else day.plusWeeks(1)) }.apply { (layoutParams as LinearLayout.LayoutParams).marginStart = ui.dp(8); (layoutParams as LinearLayout.LayoutParams).marginEnd = ui.dp(8) })
    }
    head.addView(ui.button(if (month) "Week" else "Month") { month = !month; seen.clear(); render(0) }, ui.lp(-2, -2))
    body.addView(head, ui.lp(top = 8))
    if (month) monthGrid() else weekStrip()

    val past = day.isBefore(today)
    val late = if (day == today) store.data.tasks.filter { Rules.needsAttention(it, today) }.sortedBy { it.due ?: it.day } else emptyList()
    leftOver(late)
    body.addView(ui.section(if (day == today) "Today" else if (day == today.plusDays(1)) "Tomorrow" else ui.date(day)))
    val events = store.data.events.filter { it.occursOn(day) }
    val tasks = store.data.tasks.filter { Rules.onDate(it, day) && it !in late }
    val rows = events.map { e -> Triple(e.start, "e" + e.id) { eventRow(e, day) } } +
        tasks.map { t -> Triple(if (t.day == day) t.start ?: 1440 else 1441, "t" + t.id) { taskRow(t, day) } }
    rows.sortedBy { it.first }.take(60).forEach { show(it.third(), "$day" + it.second) }
    if (rows.isEmpty() && late.isEmpty()) show(
        if (past) ui.empty("Nothing here", "This day has passed.", R.drawable.art_free)
        else ui.empty("A free day", "Nothing is planned.", R.drawable.art_free, "Add a task") { editTask(null) }, "free$day")
    if (past) return

    val waiting = store.data.tasks.filter { it.doneOn == null && it.start == null && (it.day == null || !it.day.isAfter(day)) }
    if (waiting.isNotEmpty()) show(ui.primary("Plan my day") { suggest() }, "suggest", 18)
    val undated = waiting.filter { it.day == null && it.due != day }
    if (undated.isNotEmpty()) {
        body.addView(ui.section("No date yet"))
        showTasks(undated, TaskFilter.OPEN)
    }
}

private fun MainActivity.hasItems(d: LocalDate) =
    store.data.tasks.any { Rules.onDate(it, d) } || store.data.events.any { it.occursOn(d) }

private fun MainActivity.pick(d: LocalDate) { day = d; render() }

private fun MainActivity.weekStrip() {
    val monday = prefs.getBoolean("mondayFirst", true)
    val index = if (monday) day.dayOfWeek.value - 1 else day.dayOfWeek.value % 7
    val start = day.minusDays(index.toLong())
    val days = (0L..6L).map { start.plusDays(it) }
    val from = lastNumbers.put("weekday", index) ?: index
    val strip = WeekStrip(this, days, index, from, { hasItems(it) }, { pick(it) }) { pick(day.plusWeeks(it.toLong())) }
    show(strip, "week", 10)
    if (day != LocalDate.now()) body.addView(ui.tertiary("Back to today") { pick(LocalDate.now()) }, ui.lp(top = 4))
}

private fun MainActivity.monthGrid() {
    val mondayFirst = prefs.getBoolean("mondayFirst", true)
    val names = listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su").let { if (mondayFirst) it else listOf("Su") + it.dropLast(1) }
    val grid = ui.card().apply { setPadding(ui.dp(6), ui.dp(12), ui.dp(6), ui.dp(8)) }
    grid.addView(ui.row().apply { names.forEach { addView(ui.text(it, Type.LABEL, R.color.muted).apply { gravity = Gravity.CENTER }, ui.lp(0, -2, 1f)) } })
    val first = day.withDayOfMonth(1)
    val lead = if (mondayFirst) first.dayOfWeek.value - 1 else first.dayOfWeek.value % 7
    val cells = (lead + day.lengthOfMonth() + 6) / 7 * 7
    val busy = store.data.tasks.flatMap { listOfNotNull(it.day, it.due) }.toSet()
    var week = ui.row()
    for (i in 0 until cells) {
        val d = first.plusDays((i - lead).toLong())
        val inMonth = d.month == day.month
        val has = d in busy || store.data.events.any { it.occursOn(d) }
        val color = if (d == day) R.color.on_accent else if (d == LocalDate.now()) R.color.accent_text else R.color.ink
        week.addView(ui.text(if (inMonth) "${d.dayOfMonth}${if (has) "\n•" else "\n "}" else "", Type.SUPPORT, color).apply {
            gravity = Gravity.CENTER
            if (d == day) background = ui.shape(ui.color(R.color.accent), 16)
            contentDescription = ui.date(d) + if (has) ", has items" else ""
            if (inMonth) { setOnClickListener { pick(d) }; Motion.pressable(this, 0.85f) }
            else importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, ui.lp(0, ui.dp(52), 1f))
        if (i % 7 == 6) { grid.addView(week); week = ui.row() }
    }
    show(grid, "grid", 10)
}

internal fun MainActivity.suggest() {
    val today = LocalDate.now()
    if (day.isBefore(today)) return
    val earliest = if (day == today) LocalTime.now().let { it.hour * 60 + it.minute } + 5 else 0
    val p = Planner.suggest(day, store.data.tasks, store.data.events, workStart, workEnd, earliest, today = today)
    if (p.placed.isEmpty() && p.unfit.isEmpty()) return notice("There are no tasks waiting for a time.")
    ui.sheet("Plan my day") { sheet, d ->
        p.placed.forEach {
            sheet.addView(ui.item(it.task.title, "${ui.clock(it.start)} · ${it.task.duration} min") {}, ui.lp(top = 8))
        }
        if (p.unfit.isNotEmpty()) sheet.addView(ui.text("No room for: " + p.unfit.joinToString { it.title }, Type.SUPPORT, R.color.warn), ui.lp(top = 12))
        sheet.addView(ui.text("Nothing already at a set time is moved.", Type.SUPPORT, R.color.muted), ui.lp(top = 12))
        if (p.placed.isNotEmpty()) sheet.addView(ui.primary("Use these times") {
            store.saveAll(p.placed.map { it.task.copy(day = day, start = it.start) })
            d.dismiss()
        }, ui.lp(top = 16))
        sheet.addView(ui.tertiary("Cancel") { d.dismiss() }, ui.lp(top = 8))
    }
}
