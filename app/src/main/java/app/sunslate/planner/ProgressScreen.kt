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

internal fun MainActivity.progress() {
    val today = LocalDate.now()
    val tasks = store.data.tasks
    header("Progress", "From what you have actually recorded.")
    if (tasks.isEmpty() && store.data.habits.isEmpty()) {
        show(ui.empty("Nothing to measure yet", "Complete a task or a habit and it will show here.", R.drawable.art_progress, "New task") { editTask(null) }, "noprogress", 16)
        return
    }
    val days = (6L downTo 0L).map { today.minusDays(it) }
    val counts = days.map { d -> tasks.count { it.doneOn == d } }
    val rates = store.data.habits.mapNotNull { Streaks.rate(it, today, 7) }
    val due = rates.sumOf { it.second }
    val minutes = tasks.filter { it.day in days && it.start != null }.sumOf { it.duration }

    fun tile(key: String, value: Int, suffix: String, label: String, onClick: () -> Unit) = ui.card().apply {
        addView(counted(key, value, suffix))
        addView(ui.text(label, Type.LABEL, R.color.muted))
        isClickable = true; isFocusable = true
        setOnClickListener { onClick() }
    }
    fun pair(a: View, b: View, key: String) {
        val row = ui.row().apply { isBaselineAligned = false }
        row.addView(a, ui.lp(0, -1, 1f).apply { marginEnd = ui.dp(5) })
        row.addView(b, ui.lp(0, -1, 1f).apply { marginStart = ui.dp(5) })
        show(row, key, 10)
    }
    pair(tile("week", counts.sum(), "", "Tasks done, 7 days") { filter = TaskFilter.COMPLETED.ordinal; go("Tasks") },
        tile("late", tasks.count { Rules.overdue(it, today) }, "", "Overdue now") { filter = TaskFilter.OVERDUE.ordinal; go("Tasks") }, "p1")
    val consistency = if (due > 0) tile("habit", rates.sumOf { it.first } * 100 / due, "%", "Habit consistency") { go("Habits") }
    else ui.card().apply {
        // No recorded habit days is not the same as 0%.
        addView(ui.text("—", Type.NUMBER))
        addView(ui.text("No habit data yet", Type.LABEL, R.color.muted))
        contentDescription = "No habit data yet"
        isClickable = true; isFocusable = true
        setOnClickListener { go("Habits") }
    }
    pair(consistency, tile("hours", minutes / 60, " h", "Planned, not measured") { go("Plan") }, "p2")

    body.addView(ui.section("Completed each day"))
    val max = maxOf(1, counts.max())
    val chart = ui.card().apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.BOTTOM }
    days.zip(counts).forEach { (d, n) ->
        val column = ui.column().apply { gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL; contentDescription = "${ui.date(d)}: $n completed" }
        column.addView(ui.text("$n", Type.LABEL).apply { gravity = Gravity.CENTER })
        val bar = View(this).apply { background = ui.shape(ui.color(if (n == 0) R.color.line else R.color.accent), 8) }
        column.addView(bar, ui.lp(ui.dp(22), ui.dp(8 + 104 * n / max), top = 4))
        column.addView(ui.text(d.format(DateTimeFormatter.ofPattern("EEE")), Type.LABEL, R.color.muted), ui.lp(-2, -2, top = 6))
        if (seen.add("bar$d") && Motion.on) {
            bar.scaleY = 0f
            bar.pivotY = ui.dp(8 + 104 * n / max).toFloat()
            bar.animate().scaleY(1f).setStartDelay(120 + days.indexOf(d) * 70L).setDuration(560).setInterpolator(Motion.spring).start()
        }
        chart.addView(column, ui.lp(0, -2, 1f))
    }
    show(chart, "chart", 4)
    val done = tasks.count { it.doneOn != null }
    show(ui.item("All time", if (tasks.isEmpty()) "No tasks yet" else "$done of ${tasks.size} tasks completed") { filter = TaskFilter.OPEN.ordinal; go("Tasks") }, "all", 12)
}
