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
    val hello = greeting()
    val name = prefs.getString("name", "")!!

    body.addView(ui.text(today.format(DateTimeFormatter.ofPattern("EEEE, d MMMM")), Type.SUPPORT, R.color.muted), ui.lp(top = 8))
    // One sunray shines around the face for each thing finished today.
    val mine = store.data.tasks.filter { Rules.onDate(it, today) && it.doneOn == null || it.doneOn == today }
    val routine = store.data.habits.filter { it.scheduledOn(today) }
    val shining = mine.count { it.doneOn != null } + routine.count { today in it.done }
    if (name.isNotEmpty()) body.addView(ui.text("$hello,", Type.DISPLAY), ui.lp(top = 4))
    body.addView(ui.row().apply {
        val who = ui.text(name.ifEmpty { hello }, Type.DISPLAY)
        who.maxWidth = resources.displayMetrics.widthPixels - ui.dp(130)
        addView(who, LinearLayout.LayoutParams(-2, -2))
        addView(avatarBadge(shining, mine.size + routine.size), LinearLayout.LayoutParams(ui.dp(72), ui.dp(72)).apply { marginStart = ui.dp(6) })
    }, ui.lp().apply { if (name.isNotEmpty()) { topMargin = -ui.dp(12); bottomMargin = -ui.dp(10) } })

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
            minimumHeight = ui.dp(164)
            addView(sky, FrameLayout.LayoutParams(-1, -1))
            addView(ui.column().apply {
                setPadding(ui.dp(22), ui.dp(16), ui.dp(130), ui.dp(34))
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

    if (s.tasks.any { it.remind && it.doneOn == null } || s.events.any { it.remind }) {
        if (!getSystemService(android.app.NotificationManager::class.java).areNotificationsEnabled())
            show(ui.item("Reminders are blocked", "Tap to allow notifications", highlight = true) { openNotificationSettings() }, "blocked", 12)
    }
    val minute = LocalTime.now().let { it.hour * 60 + it.minute }
    val focus = Focus(this)
    val focusing = s.tasks.find { it.id == focus.task && it.doneOn == null }
    val picked = focusing?.let { it to "focusing now" } ?: Digest.pick(s.tasks, today, minute)
    picked?.let { (task, why) ->
        show(ui.card().apply {
            background = ui.shape(ui.color(R.color.accent), 28)
            val words = ui.column().apply {
                addView(ui.text("Do this now · $why", Type.LABEL, R.color.on_accent))
                addView(ui.text(task.title, Type.SECTION, R.color.on_accent).apply { textSize = 18f; maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END }, ui.lp(top = 4))
                task.start?.let { addView(ui.text(ui.clock(it), Type.STRONG, R.color.on_accent)) }
            }
            val spent = focus.today()
            addView(ui.row().apply {
                addView(words, ui.lp(0, -2, 1f))
                // Fills with focused minutes, towards two hours a day; left out until there are some.
                if (spent > 0) addView(SunRing(context, (spent / 120f).coerceAtMost(1f), "${spent}m", true, ui.fresh).apply {
                    contentDescription = "$spent minutes focused today"
                }, LinearLayout.LayoutParams(ui.dp(58), ui.dp(58)).apply { marginStart = ui.dp(10) })
            })
            addView(ui.row().apply {
                addView(ui.button(if (focusing != null) "Open timer" else "Start focus") { openFocus(task) }, ui.lp(0, -2, 1.4f))
                addView(ui.button("Done") {
                    if (focus.task == task.id) focus.finish()
                    store.setDone(task.id, true) { celebrateFocus() }
                }, ui.lp(0, -2, 1f).apply { marginStart = ui.dp(8) })
            }, ui.lp(top = 10))
            setPadding(ui.dp(20), ui.dp(16), ui.dp(20), ui.dp(14))
            isClickable = true
            contentDescription = "Do this now: ${task.title}"
            setOnClickListener { editTask(task) }
            Motion.pressable(this, 0.98f)
        }, "next", 12)
    }
    Digest.next(s.tasks.filter { it.id != picked?.first?.id }, events, today, minute)?.takeIf { it.start - minute <= 120 }?.let {
        show(ui.item(it.title, "Next · ${Digest.wait(it.start - minute)} · ${ui.clock(it.start)}", highlight = true) { }, "soon", 10)
    }

    if (late.isNotEmpty()) {
        body.addView(ui.section("Left over"))
        showTasks(late, TaskFilter.LATE)
        body.addView(ui.button("Move all to today") {
            store.saveAll(late.map { it.copy(day = today) })
            notice("Moved to today.")
        }, ui.lp(top = 10))
    }

    // Events and tasks in one list, in the order the day happens. The task on the card above is not repeated.
    val open = todays.filter { it.doneOn == null && it.id != picked?.first?.id }
    val finishedToday = todays.filter { it.doneOn != null }
    if (open.isNotEmpty() || events.isNotEmpty() || finishedToday.isNotEmpty()) {
        body.addView(ui.section(if (picked != null && open.isNotEmpty()) "Then" else "Today"))
        val rows = events.map { e -> Triple(e.start, "e" + e.id) { eventRow(e, today) } } +
            open.sortedByDescending { it.priority }.map { t -> Triple(t.start ?: 1440, "t" + t.id) { taskRow(t) } }
        rows.sortedBy { it.first }.take(40).forEach { show(it.third(), it.second) }
        finishedToday.take(20).forEach { showTask(it) }
        if (open.isNotEmpty()) body.addView(ui.text("Tip: swipe a task to the right to finish it.", Type.LABEL, R.color.muted), ui.lp(top = 10))
    }
    if (habits.isNotEmpty()) {
        body.addView(ui.section("Habits"))
        habits.forEach { h -> show(habitRow(h, "Streak ${Streaks.current(h, today)}", today), "h" + h.id) }
    }
    val finished = s.tasks.mapNotNull { it.doneOn } + s.habits.flatMap { it.done }
    if (finished.isNotEmpty()) show(streakStrip(finished, today), "week", 20)
    if (s.tasks.isNotEmpty()) body.addView(ui.tertiary("All tasks") { filter = TaskFilter.OPEN.ordinal; go("Tasks") }, ui.lp(top = 20))
}

/** One line of seven days, ticked where something got done. The full chart lives on Habits. */
private fun MainActivity.streakStrip(finished: List<LocalDate>, today: LocalDate): View = ui.card().apply {
    setPadding(ui.dp(18), ui.dp(14), ui.dp(18), ui.dp(14))
    val run = Week.run(finished, today)
    val counts = Week.counts(finished, today)
    addView(ui.text(if (run > 1) "$run days in a row" else if (run == 1) "Day one. Keep it going." else "Start a new run today", Type.STRONG))
    val days = ui.row()
    counts.forEachIndexed { i, n ->
        val date = today.minusDays(6L - i)
        days.addView(ui.text(if (n > 0) "✓" else date.dayOfWeek.getDisplayName(java.time.format.TextStyle.NARROW, java.util.Locale.getDefault()),
            Type.LABEL, if (n > 0) R.color.on_accent else R.color.muted).apply {
            gravity = Gravity.CENTER
            background = ui.shape(ui.color(if (n > 0) R.color.accent else R.color.bg), 17, if (i == counts.lastIndex) ui.color(R.color.accent) else null)
        }, ui.lp(0, ui.dp(34), 1f).apply { marginStart = ui.dp(3); marginEnd = ui.dp(3) })
    }
    addView(days, ui.lp(top = 10))
    contentDescription = "Your week: " + counts.count { it > 0 } + " of 7 days with something done"
    isClickable = true
    setOnClickListener { go("Habits") }
    Motion.pressable(this, 0.98f)
}
