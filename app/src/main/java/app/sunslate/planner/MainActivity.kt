package app.sunslate.planner

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.app.UiModeManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.*
import app.sunslate.planner.core.*
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val PRIORITIES = listOf("None", "Low", "Medium", "High", "Urgent")
private val REPEATS = listOf("Never", "Daily", "Weekly")
private val DURATIONS = listOf(15, 30, 45, 60, 90, 120, 180, 240)
private val TABS = listOf("Today", "Plan", "Habits", "Progress")
private val FILTERS = listOf("Open", "Today", "Upcoming", "Overdue", "Unscheduled", "High priority", "Completed")

class MainActivity : Activity() {
    private lateinit var ui: Ui
    private lateinit var store: Store
    private lateinit var root: FrameLayout
    private lateinit var shell: LinearLayout
    private lateinit var content: FrameLayout
    private lateinit var body: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var nav: GooNav
    private lateinit var add: View
    private var menu: View? = null
    private var onboarding: Onboarding? = null
    private var onboardStep = 0
    private var tab = "Today"
    private var day: LocalDate = LocalDate.now()
    private var month = false
    private var filter = 0
    private var query = ""
    private var justChecked: String? = null
    private val scrolls = HashMap<String, Int>()
    private val seen = HashSet<String>()           // rows that have already made their entrance
    private val lastNumbers = HashMap<String, Int>() // so numbers only move when they change
    private var order = 0
    private val prefs by lazy { getSharedPreferences("settings", MODE_PRIVATE) }
    private val workStart get() = prefs.getInt("workStart", 9 * 60)
    private val workEnd get() = prefs.getInt("workEnd", 18 * 60)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        ui = Ui(this)
        store = Store.get(this)
        state?.let {
            tab = it.getString("tab", "Today"); day = LocalDate.ofEpochDay(it.getLong("day"))
            month = it.getBoolean("month"); filter = it.getInt("filter"); query = it.getString("query", "")
            onboardStep = it.getInt("step")
        }
        body = ui.column().apply { setPadding(ui.dp(18), ui.dp(18), ui.dp(18), ui.dp(104)) }
        scroll = ScrollView(this).apply { addView(body); isVerticalScrollBarEnabled = false }
        add = ImageButton(this).apply {
            setImageResource(R.drawable.ic_plus)
            imageTintList = android.content.res.ColorStateList.valueOf(ui.color(R.color.on_accent))
            background = ui.ripple(ui.shape(ui.color(R.color.accent), 32))
            elevation = ui.dp(6).toFloat()
            contentDescription = "Add"
            setOnClickListener { openMenu() }
        }
        content = FrameLayout(this).apply {
            addView(scroll)
            addView(add, FrameLayout.LayoutParams(ui.dp(62), ui.dp(62), Gravity.BOTTOM or Gravity.END).apply {
                setMargins(0, 0, ui.dp(18), ui.dp(16))
            })
        }
        nav = GooNav(this, listOf("Today" to R.drawable.ic_today, "Plan" to R.drawable.ic_plan,
            "Habits" to R.drawable.ic_habits, "Progress" to R.drawable.ic_progress)) { i ->
            if (tab == TABS[i]) scroll.smoothScrollTo(0, 0) else go(TABS[i])
        }
        shell = ui.column()
        shell.addView(content, ui.lp(-1, 0, 1f))
        shell.addView(nav)
        root = FrameLayout(this).apply { setBackgroundColor(ui.color(R.color.bg)); addView(shell) }
        root.setOnApplyWindowInsetsListener { v, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
                v.setPadding(i.left, i.top, i.right, i.bottom)
            } else @Suppress("DEPRECATION") {
                v.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            }
            insets
        }
        setContentView(root)
        if (!prefs.getBoolean("onboarded", false)) showOnboarding()
    }

    private fun showOnboarding() {
        val o = Onboarding(ui, onboardStep, prefs.getString("name", "")!!, prefs.getBoolean("mondayFirst", true), { onboardStep = it }) { name, monday ->
            prefs.edit().putString("name", name).putBoolean("mondayFirst", monday).putBoolean("onboarded", true).apply()
            onboarding?.let { root.removeView(it.view) }
            onboarding = null
            shell.visibility = View.VISIBLE
            seen.clear()
            render()
        }
        onboarding = o
        shell.visibility = View.INVISIBLE
        root.addView(o.view)
    }

    override fun onStart() {
        super.onStart()
        store.onChange = { render() }
        store.onError = { toast(it) }
        render()
        store.write()
    }

    override fun onStop() { store.onChange = null; store.onError = null; super.onStop() }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putString("tab", tab); out.putLong("day", day.toEpochDay()); out.putBoolean("month", month)
        out.putInt("filter", filter); out.putString("query", query); out.putInt("step", onboardStep)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            menu != null -> closeMenu()
            onboarding == null && tab != "Today" -> go("Today")
            else -> @Suppress("DEPRECATION") super.onBackPressed()
        }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    /** Switches at once; each screen keeps its own scroll position. */
    private fun go(next: String) {
        scrolls[tab] = scroll.scrollY
        tab = next
        seen.clear()
        render(scrolls[next] ?: 0)
    }

    private fun render(position: Int = scroll.scrollY) {
        body.removeAllViews()
        order = 0
        if (!store.loaded) loading() else when (tab) {
            "Today" -> today(); "Plan" -> plan(); "Habits" -> habits(); "Progress" -> progress()
            "Tasks" -> tasks(); "Notes" -> notes(); "Settings" -> settings()
        }
        nav.select(TABS.indexOf(tab), true)
        justChecked = null
        scroll.post { scroll.scrollTo(0, position) }
    }

    /** Adds a view; it animates in only the first time its key appears on this visit. */
    private fun show(v: View, key: String, top: Int = -1) {
        if (top >= 0) body.addView(v, ui.lp(top = top)) else body.addView(v)
        if (seen.add(key)) Motion.rise(v, order++)
    }

    private fun loading() {
        for (i in 0..3) body.addView(View(this).apply {
            background = ui.shape(ui.color(R.color.line), 20); alpha = 0.5f
            contentDescription = "Loading"
        }, ui.lp(-1, ui.dp(if (i == 0) 120 else 64), top = 12))
    }

    private fun counted(key: String, value: Int, suffix: String = "", type: Type = Type.NUMBER): View {
        val from = lastNumbers.put(key, value) ?: 0
        return ui.count(from, value, suffix, type)
    }

    private fun taskRow(t: Task): View {
        val today = LocalDate.now()
        val late = t.doneOn == null && t.due?.isBefore(today) == true
        val detail = listOfNotNull(
            if (late) "Overdue" else null,
            t.start?.let { ui.clock(it) },
            t.day?.takeIf { it != today }?.let { ui.date(it) },
            t.due?.let { "due " + ui.date(it) },
            PRIORITIES[t.priority].takeIf { t.priority > 0 }?.let { "$it priority" },
            REPEATS[t.repeat.ordinal].takeIf { t.repeat != Repeat.NONE },
        ).joinToString(" · ")
        return ui.item(t.title, detail, t.doneOn != null, { toggle(t) }, late, justChecked == t.id) { editTask(t) }
    }

    private fun showTask(t: Task) = show(taskRow(t), "t" + t.id)

    private fun toggle(t: Task) {
        val done = t.doneOn == null
        if (done) justChecked = t.id
        store.setDone(t.id, done) { if (done) undoBar("Task completed") { store.setDone(t.id, false) } }
    }

    private fun habitRow(h: Habit, detail: String, today: LocalDate): View =
        ui.item(h.name, detail, if (h.scheduledOn(today)) today in h.done else null, {
            if (today !in h.done) justChecked = h.id
            store.toggleHabit(h.id, today)
        }, animateCheck = justChecked == h.id) { editHabit(h) }

    /** A short-lived bar offering to reverse the last action. */
    private fun undoBar(message: String, undo: () -> Unit) {
        content.findViewWithTag<View>("undo")?.let { content.removeView(it) }
        val bar = ui.row().apply {
            tag = "undo"
            background = ui.shape(ui.color(R.color.raised), 26, ui.color(R.color.line))
            setPadding(ui.dp(18), ui.dp(2), ui.dp(4), ui.dp(2))
            elevation = ui.dp(8).toFloat()
        }
        bar.addView(ui.text(message, Type.STRONG), ui.lp(0, -2, 1f))
        bar.addView(ui.button("Undo") { content.removeView(bar); undo() }, ui.lp(-2, -2))
        content.addView(bar, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply {
            setMargins(ui.dp(16), 0, ui.dp(90), ui.dp(20))
        })
        Motion.rise(bar)
        bar.postDelayed({ content.removeView(bar) }, 6000)
    }

    private fun header(title: String, subtitle: String? = null, back: Boolean = false) {
        val row = ui.row()
        if (back) row.addView(ui.icon(R.drawable.ic_back, "Back to Today") { go("Today") }.apply {
            (layoutParams as LinearLayout.LayoutParams).marginEnd = ui.dp(12)
        })
        row.addView(ui.title(title), ui.lp(0, -2, 1f))
        body.addView(row)
        if (subtitle != null) body.addView(ui.text(subtitle, Type.SUPPORT, R.color.muted))
    }

    private fun agenda(d: LocalDate): List<Triple<Int, String, View>> {
        val events = store.data.events.filter { it.occursOn(d) }.map { e ->
            val kind = if (e.block) "Time block" else "Event"
            val clash = Planner.conflicts(Slot(e.start, e.end), Planner.busy(d, store.data.tasks, store.data.events)) > 1
            Triple(e.start, "e" + e.id, ui.item(e.title, "${ui.clock(e.start)} – ${ui.clock(e.end)} · $kind" + if (clash) " · Overlaps" else "",
                highlight = clash) { editEvent(e, e.block) } as View)
        }
        val timed = store.data.tasks.filter { it.day == d && it.start != null }.map { Triple(it.start!!, "t" + it.id, taskRow(it)) }
        return (events + timed).sortedBy { it.first }
    }

    private fun today() {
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

        val todays = s.tasks.filter { (it.day == today || it.due == today) && it.doneOn == null || it.doneOn == today }
        val habits = s.habits.filter { it.scheduledOn(today) }
        val total = todays.size + habits.size
        val done = todays.count { it.doneOn != null } + habits.count { today in it.done }
        val percent = if (total == 0) 0 else done * 100 / total
        val before = lastNumbers["ring"] ?: 0
        lastNumbers["ring"] = percent
        val hero = ui.card().apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val dial = FrameLayout(this).apply {
            contentDescription = "$done of $total done today"
            addView(Ring(this@MainActivity, before / 100f, percent / 100f))
            addView(counted("percent", percent, "%", Type.SECTION).apply { (this as TextView).gravity = Gravity.CENTER },
                FrameLayout.LayoutParams(-1, -1))
        }
        hero.addView(dial, ui.lp(ui.dp(96), ui.dp(96)))
        hero.addView(ui.column().apply {
            addView(ui.text(when { total == 0 -> "A clear day"; done == total -> "All done"; else -> "$done of $total done" }, Type.SECTION))
            addView(ui.text(when {
                total == 0 -> "Tap + to plan something."
                done == total -> "Enjoy the rest of your day."
                else -> "${total - done} to go. One at a time."
            }, Type.SUPPORT, R.color.muted))
        }, ui.lp(0, -2, 1f).apply { leftMargin = ui.dp(18) })
        show(hero, "hero", 16)

        val now = LocalTime.now().let { it.hour * 60 + it.minute }
        val next = (s.events.filter { it.occursOn(today) && it.start >= now }.map { it.start to it.title } +
            s.tasks.filter { it.day == today && it.doneOn == null && (it.start ?: -1) >= now }.map { it.start!! to it.title })
            .minByOrNull { it.first }
        if (next != null) {
            body.addView(ui.section("Up next"))
            show(ui.item(next.second, "Starts at " + ui.clock(next.first)) { go("Plan") }, "next")
        }

        val open = s.tasks.filter { it.doneOn == null }
        val late = open.filter { it.due?.isBefore(today) == true || it.day?.isBefore(today) == true }
        if (late.isNotEmpty()) { body.addView(ui.section("Needs attention")); late.forEach(::showTask) }

        body.addView(ui.section("Tasks"))
        val list = todays.filter { it !in late }.sortedWith(compareBy<Task> { it.doneOn != null }.thenByDescending { it.priority }.thenBy { it.start ?: 1440 })
        if (list.isEmpty()) show(ui.empty("No tasks for today", "Add one thing you would like to finish.", "New task") { editTask(null) }, "notasks")
        else list.forEach(::showTask)

        val events = s.events.filter { it.occursOn(today) }
        if (events.isNotEmpty()) {
            body.addView(ui.section("Schedule"))
            events.forEach { e -> show(ui.item(e.title, "${ui.clock(e.start)} – ${ui.clock(e.end)}") { editEvent(e, e.block) }, "e" + e.id) }
        }
        if (habits.isNotEmpty()) {
            body.addView(ui.section("Habits"))
            habits.forEach { h -> show(habitRow(h, "Streak ${Streaks.current(h, today)}", today), "h" + h.id) }
        }
        val soon = open.filter { it.due != null && it.due.isAfter(today) && it.due.isBefore(today.plusDays(8)) }.sortedBy { it.due }
        if (soon.isNotEmpty()) { body.addView(ui.section("Deadlines this week")); soon.forEach(::showTask) }
    }

    private fun plan() {
        header("Plan")
        val (mode, _) = ui.chips(listOf("Day", "Month"), if (month) 1 else 0) { month = it == 1; seen.clear(); render(0) }
        body.addView(mode, ui.lp(top = 10))
        if (month) calendar() else timeline()
    }

    private fun stepper(label: String, previous: () -> Unit, next: () -> Unit, what: String) {
        val head = ui.row()
        head.addView(ui.icon(R.drawable.ic_back, "Previous $what") { previous(); seen.clear(); render() })
        head.addView(ui.text(label, Type.SECTION).apply {
            gravity = Gravity.CENTER; minHeight = ui.dp(48); contentDescription = "$label. Tap for today"
            setOnClickListener { day = LocalDate.now(); seen.clear(); render() }
        }, ui.lp(0, -2, 1f))
        head.addView(ui.icon(R.drawable.ic_next, "Next $what") { next(); seen.clear(); render() })
        body.addView(head, ui.lp(top = 12))
    }

    private fun timeline() {
        stepper(ui.date(day), { day = day.minusDays(1) }, { day = day.plusDays(1) }, "day")
        show(ui.primary("Suggest a plan") { suggest() }, "suggest", 12)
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
        if (loose.isEmpty()) show(ui.empty("Everything has a time", "New tasks without a time will wait here."), "noloose")
        else loose.forEach(::showTask)
    }

    private fun suggest() {
        val today = LocalDate.now()
        if (day.isBefore(today)) return toast("Pick today or a later day.")
        val earliest = if (day == today) LocalTime.now().let { it.hour * 60 + it.minute } + 5 else 0
        val p = Planner.suggest(day, store.data.tasks, store.data.events, workStart, workEnd, earliest)
        if (p.placed.isEmpty() && p.unfit.isEmpty()) return toast("There are no unscheduled tasks to place.")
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
            sheet.addView(ui.button("Cancel") { d.dismiss() }, ui.lp(top = 8))
        }
    }

    private fun calendar() {
        stepper(day.format(DateTimeFormatter.ofPattern("MMMM yyyy")), { day = day.minusMonths(1) }, { day = day.plusMonths(1) }, "month")
        val mondayFirst = prefs.getBoolean("mondayFirst", true)
        val names = listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su").let { if (mondayFirst) it else listOf("Su") + it.dropLast(1) }
        val grid = ui.card().apply { setPadding(ui.dp(6), ui.dp(12), ui.dp(6), ui.dp(8)) }
        grid.addView(ui.row().apply { names.forEach { addView(ui.text(it, Type.LABEL, R.color.muted).apply { gravity = Gravity.CENTER }, ui.lp(0, -2, 1f)) } })
        val first = day.withDayOfMonth(1)
        val lead = if (mondayFirst) first.dayOfWeek.value - 1 else first.dayOfWeek.value % 7
        val cells = (lead + day.lengthOfMonth() + 6) / 7 * 7
        val busy = store.data.tasks.filter { it.doneOn == null }.flatMap { listOfNotNull(it.day, it.due) }.toSet()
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
        val dated = store.data.tasks.filter { it.start == null && (it.day == day || it.due == day) }
        dated.forEach(::showTask)
        if (entries.isEmpty() && dated.isEmpty()) show(ui.empty("A free day", "Nothing is planned.", "Add an event") { editEvent(null, false) }, "free")
    }

    private fun habits() {
        val today = LocalDate.now()
        header("Habits", "Rest days never break a streak.")
        if (store.data.habits.isEmpty()) show(ui.empty("Start with one habit", "Something small you want to repeat.", "New habit") { editHabit(null) }, "nohabits", 16)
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
            streak.addView(ui.text("  day streak", Type.SUPPORT, R.color.muted))
            card.addView(streak, ui.lp(top = 4))
            show(card, "h" + h.id, 14)
        }
    }

    private fun progress() {
        val today = LocalDate.now()
        val tasks = store.data.tasks
        header("Progress", "From what you have actually recorded.")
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
        pair(tile("week", counts.sum(), "", "Tasks done, 7 days") { filter = 6; go("Tasks") },
            tile("late", tasks.count { it.doneOn == null && it.due?.isBefore(today) == true }, "", "Overdue now") { filter = 3; go("Tasks") }, "p1")
        pair(tile("habit", if (due == 0) 0 else rates.sumOf { it.first } * 100 / due, "%", if (due == 0) "No habit data yet" else "Habit consistency") { go("Habits") },
            tile("hours", minutes / 60, " h", "Planned, not measured") { go("Plan") }, "p2")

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
                bar.animate().scaleY(1f).setDuration(Motion.EMPHASIS).setInterpolator(Motion.enter).start()
            }
            chart.addView(column, ui.lp(0, -2, 1f))
        }
        show(chart, "chart", 4)
        val done = tasks.count { it.doneOn != null }
        show(ui.item("All time", if (tasks.isEmpty()) "No tasks yet" else "$done of ${tasks.size} tasks completed") { filter = 0; go("Tasks") }, "all", 12)
    }

    private fun tasks() {
        header("Tasks", back = true)
        val search = ui.input("Search titles and notes", query)
        body.addView(search, ui.lp(top = 12))
        val list = ui.column()
        fun fill() {
            list.removeAllViews()
            val today = LocalDate.now()
            val shown = store.data.tasks.filter { t ->
                val open = t.doneOn == null
                when (filter) {
                    1 -> open && (t.day == today || t.due == today)
                    2 -> open && (t.day?.isAfter(today) == true || t.due?.isAfter(today) == true)
                    3 -> open && t.due?.isBefore(today) == true
                    4 -> open && t.start == null
                    5 -> open && t.priority >= 3
                    6 -> !open
                    else -> open
                } && (query.isEmpty() || t.title.contains(query, true) || t.notes.contains(query, true))
            }
            if (shown.isEmpty()) list.addView(ui.empty("No tasks here", "Try another filter or search."))
            shown.take(200).forEach { list.addView(taskRow(it)) }
            if (shown.size > 200) list.addView(ui.text("Showing 200 of ${shown.size}. Search to narrow the list.", Type.SUPPORT, R.color.muted))
        }
        val (chips, _) = ui.chips(FILTERS, filter) { filter = it; fill() }
        body.addView(chips, ui.lp(top = 10))
        body.addView(list)
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { query = s.toString(); fill() }
            override fun afterTextChanged(s: android.text.Editable?) = Unit
        })
        fill()
    }

    private fun notes() {
        header("Notes", back = true)
        if (store.data.notes.isEmpty()) show(ui.empty("No notes yet", "Capture a thought in a few seconds.", "New note") { editNote(null) }, "nonotes", 16)
        else body.addView(ui.button("New note") { editNote(null) }, ui.lp(top = 12))
        store.data.notes.forEach { n ->
            show(ui.item(n.body.lineSequence().first().take(60), n.body.lineSequence().drop(1).joinToString(" ").take(80)) { editNote(n) }, "n" + n.id)
        }
    }

    private fun settings() {
        header("Settings", back = true)
        body.addView(ui.section("You"))
        body.addView(ui.item("Name", prefs.getString("name", "")!!.ifEmpty { "Not set" }) {
            ui.sheet("Your name") { sheet, d ->
                val name = ui.input("Preferred name", prefs.getString("name", "")!!)
                sheet.addView(name, ui.lp(top = 14))
                sheet.addView(ui.primary("Save") { prefs.edit().putString("name", name.text.toString().trim()).apply(); d.dismiss(); render() }, ui.lp(top = 16))
            }
        })
        body.addView(ui.section("Planning"))
        body.addView(ui.item("Working hours", "${ui.clock(workStart)} – ${ui.clock(workEnd)}") {
            ui.sheet("Working hours") { sheet, d ->
                val (from, getFrom) = ui.timeField("From", workStart, false)
                val (to, getTo) = ui.timeField("To", workEnd, false)
                sheet.addView(from, ui.lp(top = 14))
                sheet.addView(to, ui.lp(top = 8))
                sheet.addView(ui.primary("Save") {
                    if (getTo()!! <= getFrom()!!) toast("The end must be after the start.")
                    else { prefs.edit().putInt("workStart", getFrom()!!).putInt("workEnd", getTo()!!).apply(); d.dismiss(); render() }
                }, ui.lp(top = 16))
            }
        })
        val monday = prefs.getBoolean("mondayFirst", true)
        body.addView(ui.item("Week starts on", if (monday) "Monday" else "Sunday") { prefs.edit().putBoolean("mondayFirst", !monday).apply(); render() })
        if (Build.VERSION.SDK_INT >= 31) {
            body.addView(ui.section("Appearance"))
            body.addView(ui.item("Theme", "System, light or dark") {
                ui.sheet("Theme") { sheet, d ->
                    listOf("System", "Light", "Dark").forEachIndexed { i, label ->
                        sheet.addView(ui.item(label, "") {
                            d.dismiss()
                            getSystemService(UiModeManager::class.java).setApplicationNightMode(i)
                        })
                    }
                }
            })
        }
        body.addView(ui.section("Your data"))
        body.addView(ui.item("Export backup", "Save everything as a JSON file") { pickFile(Intent.ACTION_CREATE_DOCUMENT, 1) })
        body.addView(ui.item("Restore backup", "Replace current data with a JSON backup") { pickFile(Intent.ACTION_OPEN_DOCUMENT, 2) })
        body.addView(ui.section("About"))
        body.addView(ui.item("Font licences", "Cabinet Grotesk and Switzer by Indian Type Foundry") {
            ui.sheet("Font licences") { sheet, _ ->
                listOf("cabinet-grotesk", "switzer").forEach { name ->
                    val text = runCatching { assets.open("licenses/$name.txt").use { it.readBytes().decodeToString() } }.getOrDefault("Licence file missing.")
                    sheet.addView(ui.text(text, Type.SUPPORT, R.color.muted), ui.lp(top = 14))
                }
            }
        })
        body.addView(ui.text("Sunslate 0.2.0 · No account, no tracking, no network access.", Type.SUPPORT, R.color.muted), ui.lp(top = 14))
    }

    private fun pickFile(action: String, request: Int) {
        val i = Intent(action).addCategory(Intent.CATEGORY_OPENABLE).setType(if (request == 1) "application/json" else "*/*")
            .putExtra(Intent.EXTRA_TITLE, "sunslate-backup-${LocalDate.now()}.json")
        @Suppress("DEPRECATION") startActivityForResult(i, request)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        val uri = data?.data ?: return
        if (result != RESULT_OK) return
        if (request == 1) store.export { json ->
            val ok = json != null && runCatching { contentResolver.openOutputStream(uri, "wt")!!.use { it.write(json.toByteArray()) } }.isSuccess
            toast(if (ok) "Backup saved." else "The backup could not be saved.")
        } else {
            val root = runCatching {
                JSONObject(contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() })
                    .also { require(it.getString("app") == "sunslate" && it.getInt("version") == 1) }
            }.getOrNull() ?: return toast("That is not a Sunslate backup.")
            val count = { k: String -> root.optJSONArray(k)?.length() ?: 0 }
            AlertDialog.Builder(this).setTitle("Replace all data?")
                .setMessage("The backup has ${count("tasks")} tasks, ${count("events")} events, ${count("habits")} habits and ${count("notes")} notes. Current data will be replaced.")
                .setPositiveButton("Replace") { _, _ -> store.restore(root) { toast(if (it) "Restored." else "The file is damaged. Nothing changed.") } }
                .setNegativeButton("Cancel", null).show()
        }
    }

    /** Staggered quick actions above a dimmed screen. */
    private fun openMenu() {
        if (menu != null) return
        val overlay = FrameLayout(this)
        overlay.addView(View(this).apply {
            setBackgroundColor(ui.color(R.color.scrim))
            contentDescription = "Close menu"
            setOnClickListener { closeMenu() }
            if (Motion.on) { alpha = 0f; animate().alpha(1f).setDuration(Motion.QUICK).start() }
        })
        val column = ui.column().apply { gravity = Gravity.END }
        val actions = listOf<Pair<String, () -> Unit>>(
            "New task" to { editTask(null) }, "New event" to { editEvent(null, false) },
            "New time block" to { editEvent(null, true) }, "New habit" to { editHabit(null) }, "New note" to { editNote(null) },
        )
        fun entry(label: String, index: Int, action: () -> Unit) {
            val v = ui.text(label, Type.SECTION).apply {
                gravity = Gravity.CENTER; minHeight = ui.dp(52)
                setPadding(ui.dp(22), 0, ui.dp(22), 0)
                background = ui.ripple(ui.shape(ui.color(R.color.raised), 26))
                isClickable = true; isFocusable = true
                setOnClickListener { closeMenu(); action() }
            }
            column.addView(v, ui.lp(-2, -2, top = 10).apply { gravity = Gravity.END })
            if (Motion.on) {
                v.alpha = 0f; v.translationX = ui.dp(36).toFloat()
                v.animate().alpha(1f).translationX(0f).setStartDelay(index * Motion.STAGGER).setDuration(Motion.BASE)
                    .setInterpolator(Motion.enter).start()
            }
        }
        actions.forEachIndexed { i, (label, action) -> entry(label, actions.size - i, action) }
        entry("Close", 0) {}
        overlay.addView(column, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.END).apply {
            setMargins(ui.dp(18), ui.dp(18), ui.dp(18), ui.dp(96))
        })
        menu = overlay
        add.visibility = View.INVISIBLE
        shell.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        shell.descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
        root.addView(overlay)
    }

    private fun closeMenu() {
        menu?.let { root.removeView(it) }
        menu = null
        add.visibility = View.VISIBLE
        shell.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        shell.descendantFocusability = android.view.ViewGroup.FOCUS_AFTER_DESCENDANTS
    }

    /** Save and, for existing items, Delete. The sheet stays open on invalid input. */
    private fun actions(sheet: LinearLayout, d: Dialog, onDelete: (() -> Unit)?, onSave: () -> String?) {
        sheet.addView(ui.primary("Save") { val error = onSave(); if (error == null) d.dismiss() else toast(error) }, ui.lp(top = 18))
        val row = ui.row()
        if (onDelete != null) row.addView(ui.button("Delete") {
            AlertDialog.Builder(this).setMessage("Delete this permanently?")
                .setPositiveButton("Delete") { _, _ -> onDelete(); d.dismiss() }.setNegativeButton("Keep", null).show()
        }, ui.lp(0, -2, 1f).apply { marginEnd = ui.dp(8) })
        row.addView(ui.button("Cancel") { d.dismiss() }, ui.lp(0, -2, 1f))
        sheet.addView(row, ui.lp(top = 8))
        d.setCanceledOnTouchOutside(false)
    }

    private fun askForNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
    }

    private fun label(sheet: LinearLayout, text: String) = sheet.addView(ui.text(text, Type.LABEL, R.color.muted), ui.lp(top = 14))

    private fun editTask(t: Task?) {
        ui.sheet(if (t == null) "New task" else "Edit task") { sheet, d ->
            val name = ui.input("What needs doing?", t?.title ?: "")
            sheet.addView(name, ui.lp(top = 14))

            val today = LocalDate.now()
            var on: LocalDate? = if (t != null) t.day else if (tab == "Plan") day else today
            val dates = ui.column()
            fun drawDates() {
                dates.removeAllViews()
                val row = ui.row()
                fun chip(text: String, selected: Boolean, pick: () -> Unit) =
                    row.addView(ui.chip(text, selected, pick), ui.lp(-2, -2).apply { marginEnd = ui.dp(8) })
                chip("Today", on == today) { on = today; drawDates() }
                chip("Tomorrow", on == today.plusDays(1)) { on = today.plusDays(1); drawDates() }
                val other = on?.takeIf { it != today && it != today.plusDays(1) }
                chip(other?.let { ui.date(it) } ?: "Pick date", other != null) {
                    val from = on ?: today
                    android.app.DatePickerDialog(this, { _, y, m, dd -> on = LocalDate.of(y, m + 1, dd); drawDates() }, from.year, from.monthValue - 1, from.dayOfMonth).show()
                }
                chip("Someday", on == null) { on = null; drawDates() }
                dates.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(row) })
            }
            drawDates()
            label(sheet, "When")
            sheet.addView(dates, ui.lp(top = 6))
            val (timeView, time) = ui.timeField("Start time", t?.start, true)
            sheet.addView(timeView, ui.lp(top = 8))

            val more = ui.column()
            val advanced = t != null && (t.priority > 0 || t.due != null || t.notes.isNotEmpty() || t.repeat != Repeat.NONE || t.remind || t.duration != 30)
            more.visibility = if (advanced) View.VISIBLE else View.GONE
            lateinit var moreButton: TextView
            fun moreText() { moreButton.text = if (more.visibility == View.VISIBLE) "Fewer options" else "More options" }
            moreButton = ui.button("") { more.visibility = if (more.visibility == View.VISIBLE) View.GONE else View.VISIBLE; moreText() }
            moreText()
            sheet.addView(moreButton, ui.lp(top = 8))

            val durations = (DURATIONS + (t?.duration ?: 30)).distinct().sorted()
            label(more, "How long")
            val (durationView, duration) = ui.chips(durations.map { "$it min" }, durations.indexOf(t?.duration ?: 30))
            more.addView(durationView, ui.lp(top = 6))
            label(more, "Priority")
            val (priorityView, priority) = ui.chips(PRIORITIES, t?.priority ?: 0)
            more.addView(priorityView, ui.lp(top = 6))
            label(more, "Repeat")
            val (repeatView, repeat) = ui.chips(REPEATS, t?.repeat?.ordinal ?: 0)
            more.addView(repeatView, ui.lp(top = 6))
            val (dueView, due) = ui.dateField("Deadline", t?.due, true)
            more.addView(dueView, ui.lp(top = 14))
            val notes = ui.input("Notes", t?.notes ?: "", 2)
            more.addView(notes, ui.lp(top = 8))
            val remind = ui.toggle("Remind me at the start time", t?.remind ?: false)
            more.addView(remind, ui.lp(top = 8))
            more.addView(ui.text("Long-press a time or deadline to clear it.", Type.LABEL, R.color.muted))
            sheet.addView(more)

            actions(sheet, d, t?.let { { store.delete("tasks", it.id) } }) {
                val title = name.text.toString().trim()
                val start = time()
                val planned = on ?: if (start != null) today else null
                if (title.isEmpty()) return@actions "Give the task a title."
                if (remind.isChecked && start == null) return@actions "A reminder needs a start time."
                val minutes = durations[duration()]
                val task = Task(t?.id ?: Store.newId(), title, notes.text.toString(), priority(), due(), planned, start, minutes,
                    Repeat.entries[repeat()], remind.isChecked, t?.doneOn, t?.created ?: today, t?.spawnedId)
                if (remind.isChecked) askForNotifications()
                val others = Planner.busy(planned ?: today, store.data.tasks.filter { it.id != task.id }, store.data.events)
                if (start != null && task.doneOn == null && Planner.conflicts(Slot(start, start + minutes), others) > 0) toast("Saved. It overlaps another commitment.")
                store.save(task)
                null
            }
            if (t == null) {
                name.requestFocus()
                d.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
            }
        }
    }

    private fun editEvent(e: Event?, block: Boolean) {
        ui.sheet((if (e == null) "New " else "Edit ") + if (block) "time block" else "event") { sheet, d ->
            val name = ui.input(if (block) "What is this time for?" else "Event title", e?.title ?: "")
            sheet.addView(name, ui.lp(top = 14))
            val (dayView, date) = ui.dateField("Date", e?.day ?: day, false)
            val (startView, start) = ui.timeField("Starts", e?.start ?: 9 * 60, false)
            val (endView, end) = ui.timeField("Ends", e?.end ?: 10 * 60, false)
            sheet.addView(dayView, ui.lp(top = 10))
            sheet.addView(startView, ui.lp(top = 8))
            sheet.addView(endView, ui.lp(top = 8))
            label(sheet, "Repeat")
            val (repeatView, repeat) = ui.chips(REPEATS, e?.repeat?.ordinal ?: 0)
            sheet.addView(repeatView, ui.lp(top = 6))
            val remind = ui.toggle("Remind me", e?.remind ?: false)
            sheet.addView(remind, ui.lp(top = 8))
            if (e != null && e.repeat != Repeat.NONE) label(sheet, "Changes and deletion apply to the whole series.")
            actions(sheet, d, e?.let { { store.delete("events", it.id) } }) {
                val title = name.text.toString().trim()
                if (title.isEmpty()) return@actions "Give it a title."
                if (end()!! <= start()!!) return@actions "The end must be after the start."
                val event = Event(e?.id ?: Store.newId(), title, date()!!, start()!!, end()!!, Repeat.entries[repeat()], block, remind.isChecked)
                if (remind.isChecked) askForNotifications()
                val others = Planner.busy(event.day, store.data.tasks, store.data.events.filter { it.id != event.id })
                if (Planner.conflicts(Slot(event.start, event.end), others) > 0) toast("Saved. It overlaps another commitment.")
                store.save(event)
                null
            }
        }
    }

    private fun editHabit(h: Habit?) {
        ui.sheet(if (h == null) "New habit" else "Edit habit") { sheet, d ->
            val name = ui.input("Habit name", h?.name ?: "")
            sheet.addView(name, ui.lp(top = 14))
            var mask = h?.maskOn(LocalDate.now()) ?: 127
            label(sheet, "Days")
            val days = ui.column()
            fun draw() {
                days.removeAllViews()
                val row = ui.row()
                listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun").forEachIndexed { i, text ->
                    row.addView(ui.chip(text, mask and (1 shl i) != 0) { mask = mask xor (1 shl i); draw() },
                        ui.lp(-2, -2).apply { marginEnd = ui.dp(8) })
                }
                days.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(row) })
            }
            draw()
            sheet.addView(days, ui.lp(top = 6))
            actions(sheet, d, h?.let { { store.delete("habits", it.id) } }) {
                val title = name.text.toString().trim()
                if (title.isEmpty()) return@actions "Give the habit a name."
                if (mask == 0) return@actions "Choose at least one day."
                store.saveHabit(h?.id ?: Store.newId(), title, mask, h?.created ?: LocalDate.now())
                null
            }
        }
    }

    /** Notes save automatically when the sheet closes or the app is backgrounded. */
    private var saveOpenNote: (() -> Unit)? = null
    private fun editNote(n: Note?) {
        val id = n?.id ?: Store.newId()
        var deleted = false
        val dialog = ui.sheet("Note") { sheet, d ->
            val text = ui.input("Write here", n?.body ?: "", 6)
            sheet.addView(text, ui.lp(top = 14))
            saveOpenNote = { if (!deleted && (n != null || text.text.isNotBlank())) store.saveNote(id, text.text.toString()) }
            sheet.addView(ui.primary("Done") { d.dismiss() }, ui.lp(top = 16))
            if (n != null) sheet.addView(ui.button("Delete note") {
                deleted = true
                store.delete("notes", id)
                d.dismiss()
                undoBar("Note deleted") { store.saveNote(id, n.body) }
            }, ui.lp(top = 8))
        }
        dialog.setOnDismissListener { saveOpenNote?.invoke(); saveOpenNote = null }
    }

    override fun onPause() { saveOpenNote?.invoke(); super.onPause() }
}
