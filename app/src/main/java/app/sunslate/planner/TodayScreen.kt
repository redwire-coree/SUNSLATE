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

internal fun MainActivity.today() {
    val today = LocalDate.now()
    val s = store.data
    val hello = when (LocalTime.now().hour) { in 5..11 -> "Good morning"; in 12..16 -> "Good afternoon"; else -> "Good evening" }
    val name = prefs.getString("name", "")!!

    val top = ui.row()
    top.addView(ui.text(today.format(DateTimeFormatter.ofPattern("EEEE, d MMMM")), Type.SUPPORT, R.color.muted), ui.lp(0, -2, 1f))
    listOf(Triple("Tasks", R.drawable.ic_tasks, "All tasks"), Triple("Notes", R.drawable.ic_notes, "Notes"),
        Triple("Settings", R.drawable.ic_settings, "Settings")).forEach { (screen, icon, label) ->
        top.addView(ui.icon(icon, label) { go(screen) }.apply { (layoutParams as LinearLayout.LayoutParams).marginStart = ui.dp(8) })
    }
    body.addView(top)
    body.addView(ui.text(if (name.isEmpty()) hello else "$hello,\n$name", Type.DISPLAY), ui.lp(top = 10))

    val todays = s.tasks.filter { Rules.onDate(it, today) && it.doneOn == null || it.doneOn == today }
    val habits = s.habits.filter { it.scheduledOn(today) }
    val total = todays.size + habits.size
    val done = todays.count { it.doneOn != null } + habits.count { today in it.done }
    if (total == 0) {
        // A free day gets its own picture, not a 0% ring.
        show(ui.empty("A free day", "Nothing is planned for today.", R.drawable.art_free, "New task") { editTask(null) }, "hero", 16)
    } else {
        val percent = done * 100 / total
        val before = lastNumbers["ring"] ?: 0
        lastNumbers["ring"] = percent
        val hero = ui.card().apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val dial = FrameLayout(this).apply {
            contentDescription = "$done of $total done today"
            addView(Ring(this@today, before / 100f, percent / 100f))
            addView(counted("percent", percent, "%", Type.SECTION).apply { (this as TextView).gravity = Gravity.CENTER },
                FrameLayout.LayoutParams(-1, -1))
        }
        hero.addView(dial, ui.lp(ui.dp(96), ui.dp(96)))
        hero.addView(ui.column().apply {
            addView(ui.text(if (done == total) "All done" else "$done of $total done", Type.SECTION))
            addView(ui.text(if (done == total) "Enjoy the rest of your day." else "${total - done} to go. One at a time.",
                Type.SUPPORT, R.color.muted))
        }, ui.lp(0, -2, 1f).apply { leftMargin = ui.dp(18) })
        show(hero, "hero", 16)
    }

    val now = LocalTime.now().let { it.hour * 60 + it.minute }
    val next = (s.events.filter { it.occursOn(today) && it.start >= now }.map { it.start to it.title } +
        s.tasks.filter { it.day == today && it.doneOn == null && (it.start ?: -1) >= now }.map { it.start!! to it.title })
        .minByOrNull { it.first }
    if (next != null) {
        body.addView(ui.section("Up next"))
        show(ui.item(next.second, "Starts at " + ui.clock(next.first)) { go("Plan") }, "next")
    }

    val open = s.tasks.filter { it.doneOn == null }
    val late = open.filter { Rules.needsAttention(it, today) }
    if (late.isNotEmpty()) { body.addView(ui.section("Needs attention")); showTasks(late.sortedBy { it.due ?: it.day }, TaskFilter.OPEN) }

    val lateIds = late.mapTo(HashSet()) { it.id }
    val list = todays.filter { it.id !in lateIds }.sortedWith(compareBy<Task> { it.doneOn != null }.thenByDescending { it.priority }.thenBy { it.start ?: 1440 })
    if (total > 0) {
        body.addView(ui.section("Tasks"))
        if (list.isEmpty()) show(ui.empty("No tasks for today", "Add one thing you would like to finish.", R.drawable.art_tasks, "New task") { editTask(null) }, "notasks")
        else showTasks(list, TaskFilter.TODAY)
    }

    val events = s.events.filter { it.occursOn(today) }
    if (events.isNotEmpty()) {
        body.addView(ui.section("Schedule"))
        events.forEach { e -> show(eventRow(e, today), "e" + e.id) }
    }
    if (habits.isNotEmpty()) {
        body.addView(ui.section("Habits"))
        habits.forEach { h -> show(habitRow(h, "Streak ${Streaks.current(h, today)}", today), "h" + h.id) }
    }
    val soon = open.filter { it.due != null && it.due.isAfter(today) && it.due.isBefore(today.plusDays(8)) }.sortedBy { it.due }
    if (soon.isNotEmpty()) { body.addView(ui.section("Deadlines this week")); showTasks(soon, TaskFilter.UPCOMING) }
}
