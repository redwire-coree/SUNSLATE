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

internal fun MainActivity.habits() {
    val today = LocalDate.now()
    header("Habits", "Rest days never break a streak.")
    if (store.data.habits.isEmpty()) show(ui.empty("Start with one habit", "Something small you want to repeat.", R.drawable.art_habits, "New habit") { editHabit(null) }, "nohabits", 16)
    store.data.habits.forEach { h ->
        val rate = Streaks.rate(h, today)
        val card = ui.card().apply { setPadding(ui.dp(8), ui.dp(4), ui.dp(8), ui.dp(12)) }
        val head = habitRow(h, "Best ${Streaks.best(h, today)} · Total ${h.done.size}" +
            (rate?.let { " · ${it.first * 100 / it.second}% of 30 days" } ?: "") +
            if (h.scheduledOn(today)) "" else " · Rest day today", today)
        head.background = null
        card.addView(head)
        val week = ui.row()
        (6L downTo 0L).forEach { back ->
            val d = today.minusDays(back)
            val state = if (d in h.done) "done" else if (h.scheduledOn(d)) "not done" else "rest"
            week.addView(ui.text(if (d in h.done) "✓" else d.format(DateTimeFormatter.ofPattern("EEEEE")), Type.LABEL,
                if (d in h.done) R.color.on_accent else R.color.muted).apply {
                gravity = Gravity.CENTER
                background = ui.shape(ui.color(if (d in h.done) R.color.accent else if (state == "rest") R.color.bg else R.color.line), 15)
                contentDescription = "${ui.date(d)}: $state"
            }, ui.lp(0, ui.dp(30), 1f).apply { marginEnd = ui.dp(4); marginStart = ui.dp(4) })
        }
        card.addView(week, ui.lp(top = 6))
        val streak = ui.row()
        streak.addView(counted("streak" + h.id, Streaks.current(h, today)))
        streak.addView(ui.text("  day streak", Type.SUPPORT, R.color.muted), ui.lp(0, -2, 1f))
        rate?.let {
            val share = it.first.toFloat() / it.second
            streak.addView(SunRing(this, share, "${(share * 100).toInt()}%", animate = ui.fresh), LinearLayout.LayoutParams(ui.dp(60), ui.dp(60)))
        }
        card.addView(streak.apply { setPadding(ui.dp(12), 0, 0, 0) }, ui.lp(top = 8))
        show(card, "h" + h.id, 14)
    }
    week(today)
}

/** The only statistics kept: what got finished in the last seven days. */
private fun MainActivity.week(today: LocalDate) {
    val days = (6L downTo 0L).map { today.minusDays(it) }
    val counts = days.map { d -> store.data.tasks.count { it.doneOn == d } }
    if (counts.sum() == 0) return
    body.addView(ui.section("This week"))
    val max = maxOf(1, counts.max())
    val chart = ui.card().apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.BOTTOM }
    days.zip(counts).forEach { (d, n) ->
        val column = ui.column().apply { gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL; contentDescription = "${ui.date(d)}: $n completed" }
        column.addView(ui.text("$n", Type.LABEL).apply { gravity = Gravity.CENTER })
        val height = ui.dp(8 + 90 * n / max)
        val bar = View(this).apply { background = ui.shape(ui.color(if (n == 0) R.color.line else R.color.accent), 8) }
        column.addView(bar, ui.lp(ui.dp(22), height, top = 4))
        column.addView(ui.text(d.format(DateTimeFormatter.ofPattern("EEEEE")), Type.LABEL, R.color.muted), ui.lp(-2, -2, top = 6))
        if (seen.add("bar$d") && Motion.on) {
            bar.scaleY = 0f
            bar.pivotY = height.toFloat()
            bar.animate().scaleY(1f).setStartDelay(120 + days.indexOf(d) * 70L).setDuration(560).setInterpolator(Motion.spring).start()
        }
        chart.addView(column, ui.lp(0, -2, 1f))
    }
    show(chart, "chart", 4)
}
