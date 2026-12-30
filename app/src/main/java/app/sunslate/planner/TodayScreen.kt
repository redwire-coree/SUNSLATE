package app.sunslate.planner

import android.view.Gravity
import android.view.View
import android.widget.*
import app.sunslate.planner.core.*
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** One screen answers one question: what is there to do today? */
internal fun MainActivity.today() {
    val today = LocalDate.now()
    val s = store.data
    val hello = when (LocalTime.now().hour) { in 5..11 -> "Good morning"; in 12..16 -> "Good afternoon"; else -> "Good evening" }
    val name = prefs.getString("name", "")!!

    body.addView(ui.text(today.format(DateTimeFormatter.ofPattern("EEEE, d MMMM")), Type.SUPPORT, R.color.muted), ui.lp(top = 8))
    body.addView(ui.text(if (name.isEmpty()) hello else "$hello,\n$name", Type.DISPLAY), ui.lp(top = 4))

    val late = s.tasks.filter { Rules.needsAttention(it, today) }.sortedBy { it.due ?: it.day }
    val lateIds = late.mapTo(HashSet()) { it.id }
    val todays = s.tasks.filter { it.id !in lateIds && (Rules.onDate(it, today) && it.doneOn == null || it.doneOn == today) }
    val habits = s.habits.filter { it.scheduledOn(today) }
    val events = s.events.filter { it.occursOn(today) }
    val total = todays.size + habits.size
    val done = todays.count { it.doneOn != null } + habits.count { today in it.done }
    val left = total - done + late.size
    val before = lastNumbers.put("left", left)
    if (total > 0 && left == 0 && before != null && before > 0) celebrate()

    if (total > 0) {
        val percent = done * 100 / total
        val was = lastNumbers.put("ring", percent) ?: 0
        val sky = SunSky(this, was / 100f, percent / 100f)
        val hero = FrameLayout(this).apply {
            contentDescription = "$done of $total done today"
            minimumHeight = ui.dp(196)
            addView(sky, FrameLayout.LayoutParams(-1, -1))
            addView(ui.column().apply {
                setPadding(ui.dp(24), ui.dp(22), ui.dp(130), ui.dp(48))
                addView(counted("percent", percent, "%", Type.DISPLAY))
                addView(ui.text(if (done == total) "All done" else "$done of $total done", Type.SECTION))
                addView(ui.text(if (done == total) "Enjoy the rest of your day." else "${total - done} to go.", Type.SUPPORT, R.color.muted))
            })
            isClickable = true
            setOnClickListener { sky.splash() }
            Motion.pressable(this, 0.98f)
        }
        show(hero, "hero", 20)
    } else if (events.isEmpty() && late.isEmpty()) {
        show(ui.empty("A free day", "Nothing is planned. Tap + to add something.", R.drawable.art_free, "Add a task") { editTask(null) }, "hero", 16)
    }

    progress(today)
    if (s.tasks.any { it.remind && it.doneOn == null } || s.events.any { it.remind }) {
        if (!getSystemService(android.app.NotificationManager::class.java).areNotificationsEnabled())
            show(ui.item("Reminders are blocked", "Tap to allow notifications", highlight = true) { openNotificationSettings() }, "blocked", 12)
    }
    val minute = LocalTime.now().let { it.hour * 60 + it.minute }
    Digest.next(s.tasks, events, today, minute)?.let { next ->
        show(ui.card().apply {
            background = ui.shape(ui.color(R.color.accent), 28)
            addView(ui.text("Next up · ${Digest.wait(next.start - minute)}", Type.LABEL, R.color.on_accent))
            addView(ui.text(next.title, Type.TITLE, R.color.on_accent), ui.lp(top = 4))
            addView(ui.text(ui.clock(next.start), Type.STRONG, R.color.on_accent))
        }, "next", 12)
    }

    if (late.isNotEmpty()) {
        body.addView(ui.section("Left over"))
        showTasks(late, TaskFilter.LATE)
        body.addView(ui.button("Move all to today") {
            store.saveAll(late.map { it.copy(day = today) })
            notice("Moved to today.")
        }, ui.lp(top = 10))
    }

    // Events and tasks in one list, in the order the day happens.
    if (todays.isNotEmpty() || events.isNotEmpty()) {
        body.addView(ui.section("Today"))
        val rows = events.map { e -> Triple(e.start, "e" + e.id) { eventRow(e, today) } } +
            todays.filter { it.doneOn == null }.sortedByDescending { it.priority }.map { t -> Triple(t.start ?: 1440, "t" + t.id) { taskRow(t) } }
        rows.sortedBy { it.first }.take(40).forEach { show(it.third(), it.second) }
        todays.filter { it.doneOn != null }.take(20).forEach { showTask(it) }
        if (todays.any { it.doneOn == null }) body.addView(ui.text("Tip: swipe a task to the right to finish it.", Type.LABEL, R.color.muted), ui.lp(top = 10))
    }
    if (habits.isNotEmpty()) {
        body.addView(ui.section("Habits"))
        habits.forEach { h -> show(habitRow(h, "Streak ${Streaks.current(h, today)}", today), "h" + h.id) }
    }
    if (s.tasks.isNotEmpty()) body.addView(ui.tertiary("All tasks") { filter = TaskFilter.OPEN.ordinal; go("Tasks") }, ui.lp(top = 20))
}

/** Proof that the days add up: streak, this week against last, and a bar for each day. */
private fun MainActivity.progress(today: LocalDate) {
    val s = store.data
    val counts = (13L downTo 0L).map { Digest.doneOn(s.tasks, s.habits, today.minusDays(it)) }
    if (counts.sum() == 0) return
    val week = counts.takeLast(7)
    val change = week.sum() - counts.take(7).sum()
    val card = ui.card()
    val numbers = ui.row()
    fun stat(key: String, value: Int, label: String) = numbers.addView(ui.column().apply {
        addView(counted(key, value))
        addView(ui.text(label, Type.LABEL, R.color.muted))
    }, ui.lp(0, -2, 1f))
    stat("streak", Digest.streak(s.tasks, s.habits, today), "day streak")
    stat("doneToday", week.last(), "done today")
    stat("doneWeek", week.sum(), "in 7 days")
    card.addView(numbers)
    val bars = ui.row().apply { gravity = Gravity.BOTTOM }
    val max = maxOf(1, week.max())
    week.forEachIndexed { i, n ->
        val d = today.minusDays(6L - i)
        val column = ui.column().apply { gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL; contentDescription = "${ui.date(d)}: $n completed" }
        val height = ui.dp(6 + 46 * n / max)
        val bar = View(this).apply { background = ui.shape(ui.color(if (n == 0) R.color.line else if (i == 6) R.color.accent else R.color.accent_soft), 6) }
        column.addView(bar, ui.lp(ui.dp(14), height))
        column.addView(ui.text(d.format(DateTimeFormatter.ofPattern("EEEEE")), Type.LABEL, R.color.muted), ui.lp(-2, -2, top = 6))
        if (seen.add("today-bar$i") && Motion.on) {
            bar.scaleY = 0f; bar.pivotY = height.toFloat()
            bar.animate().scaleY(1f).setStartDelay(150 + i * 60L).setDuration(520).setInterpolator(Motion.spring).start()
        }
        bars.addView(column, ui.lp(0, -2, 1f))
    }
    card.addView(bars, ui.lp(top = 14))
    val words = when {
        change > 0 -> "$change more than the week before. You are moving."
        week.last() == 0 -> "Finish one thing to keep your streak."
        else -> "Every finished task counts."
    }
    card.addView(ui.text(words, Type.SUPPORT, R.color.accent_text), ui.lp(top = 12))
    show(card, "progress", 12)
}
