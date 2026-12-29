package app.sunslate.planner

import android.app.Dialog
import android.content.Intent
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.*
import app.sunslate.planner.core.*
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

internal fun MainActivity.plan() {
    header("Plan")
    val (mode, _) = ui.chips(listOf("Day", "Month"), if (month) 1 else 0) { month = it == 1; seen.clear(); render(0) }
    body.addView(mode, ui.lp(top = 10))
    if (month) calendar() else timeline()
}

internal fun MainActivity.stepper(label: String, previous: () -> Unit, next: () -> Unit, what: String) {
    val head = ui.row()
    head.addView(ui.icon(R.drawable.ic_back, "Previous $what") { previous(); seen.clear(); render() })
    head.addView(ui.text(label, Type.SECTION).apply {
        gravity = Gravity.CENTER; minHeight = ui.dp(48); contentDescription = "$label. Tap for today"
        setOnClickListener { day = LocalDate.now(); seen.clear(); render() }
    }, ui.lp(0, -2, 1f))
    head.addView(ui.icon(R.drawable.ic_next, "Next $what") { next(); seen.clear(); render() })
    body.addView(head, ui.lp(top = 12))
}

internal fun MainActivity.timeline() {
    stepper(ui.date(day), { day = day.minusDays(1) }, { day = day.plusDays(1) }, "day")
    val past = day.isBefore(LocalDate.now())
    val button = ui.primary("Suggest a plan") { suggest() }
    if (past) button.isEnabled = false
    show(button, "suggest", 12)
    if (past) body.addView(ui.text("Plans can be suggested for today or later.", Type.LABEL, R.color.muted), ui.lp(top = 6))
    val entries = agenda(day)
    val now = LocalTime.now().let { it.hour * 60 + it.minute }
    var marked = day != LocalDate.now()
    val first = minOf(workStart / 60, (entries.minOfOrNull { it.first } ?: workStart) / 60)
    val last = maxOf((workEnd - 1) / 60, (entries.maxOfOrNull { it.first } ?: 0) / 60)
    body.addView(ui.section("Timeline"))
    for (h in first..last) {
        val line = ui.row()
        line.addView(ui.text(ui.clock(h * 60), Type.LABEL, R.color.muted), ui.lp(ui.dp(68), -2))
        line.addView(View(this).apply { setBackgroundColor(ui.color(R.color.line)) }, ui.lp(0, ui.dp(1), 1f))
        body.addView(line, ui.lp(top = 16))
        entries.filter { it.first / 60 == h }.forEach { show(it.third, it.second) }
        if (!marked && now / 60 == h) { body.addView(ui.text("● Now ${ui.clock(now)}", Type.LABEL, R.color.warn), ui.lp(top = 4)); marked = true }
    }
    body.addView(ui.section("Unscheduled"))
    val loose = store.data.tasks.filter { it.start == null && it.doneOn == null && (it.day == null || !it.day.isAfter(day)) }
    if (loose.isEmpty()) show(ui.empty("Everything has a time", "New tasks without a time will wait here.", R.drawable.art_plan), "noloose")
    else showTasks(loose, TaskFilter.UNSCHEDULED)
}

internal fun MainActivity.suggest() {
    val today = LocalDate.now()
    if (day.isBefore(today)) return
    val earliest = if (day == today) LocalTime.now().let { it.hour * 60 + it.minute } + 5 else 0
    val p = Planner.suggest(day, store.data.tasks, store.data.events, workStart, workEnd, earliest, today = today)
    if (p.placed.isEmpty() && p.unfit.isEmpty()) return notice("There are no unscheduled tasks to place.")
    ui.sheet("Suggested plan") { sheet, d ->
        p.placed.forEach {
            sheet.addView(ui.item(it.task.title, "${ui.clock(it.start)} · ${it.task.duration} min · ${it.reason}") {}, ui.lp(top = 8))
        }
        if (p.unfit.isNotEmpty()) sheet.addView(ui.text("Does not fit: " + p.unfit.joinToString { it.title }, Type.SUPPORT, R.color.warn), ui.lp(top = 12))
        sheet.addView(ui.text("Existing commitments are not moved. This is a suggestion, not the only good order.", Type.SUPPORT, R.color.muted), ui.lp(top = 12))
        if (p.placed.isNotEmpty()) sheet.addView(ui.primary("Apply plan") {
            store.saveAll(p.placed.map { it.task.copy(day = day, start = it.start) })
            d.dismiss()
        }, ui.lp(top = 16))
        sheet.addView(ui.tertiary("Cancel") { d.dismiss() }, ui.lp(top = 8))
    }
}

internal fun MainActivity.calendar() {
    stepper(day.format(DateTimeFormatter.ofPattern("MMMM yyyy")), { day = day.minusMonths(1) }, { day = day.plusMonths(1) }, "month")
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
            if (inMonth) setOnClickListener { day = d; render() } else importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, ui.lp(0, ui.dp(52), 1f))
        if (i % 7 == 6) { grid.addView(week); week = ui.row() }
    }
    show(grid, "grid", 10)
    body.addView(ui.section(ui.date(day)))
    val entries = agenda(day)
    entries.forEach { show(it.third, it.second) }
    // Timed tasks planned for this day are already in the list above.
    val dated = store.data.tasks.filter { Rules.onDate(it, day) && !(it.day == day && it.start != null) }
    showTasks(dated, TaskFilter.OPEN)
    if (entries.isEmpty() && dated.isEmpty()) show(ui.empty("A free day", "Nothing is planned.", R.drawable.art_free, "Add an event") { editEvent(null, false) }, "free")
}
