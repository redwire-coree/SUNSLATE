package app.sunslate.planner

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.UiModeManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.*
import app.sunslate.planner.core.*
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val PRIORITIES = listOf("No priority", "Low", "Medium", "High", "Urgent")
private val REPEATS = listOf("Does not repeat", "Every day", "Every week")
private val DURATIONS = listOf(15, 30, 45, 60, 90, 120, 180, 240)
private val TABS = listOf("Home", "Plan", "Calendar", "Habits", "Insights")
private val FILTERS = listOf("Open", "Today", "Upcoming", "Overdue", "Unscheduled", "High priority", "Completed")

class MainActivity : Activity() {
    private lateinit var ui: Ui
    private lateinit var store: Store
    private lateinit var body: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var nav: LinearLayout
    private var tab = "Home"
    private var day: LocalDate = LocalDate.now()
    private var filter = 0
    private var query = ""
    private val prefs by lazy { getSharedPreferences("settings", MODE_PRIVATE) }
    private val workStart get() = prefs.getInt("workStart", 9 * 60)
    private val workEnd get() = prefs.getInt("workEnd", 18 * 60)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        ui = Ui(this)
        store = Store.get(this)
        state?.let {
            tab = it.getString("tab", "Home"); day = LocalDate.ofEpochDay(it.getLong("day"))
            filter = it.getInt("filter"); query = it.getString("query", "")
        }
        val root = ui.column()
        root.setBackgroundColor(ui.color(R.color.bg))
        body = ui.column().apply { setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(96)) }
        scroll = ScrollView(this).apply { addView(body) }
        nav = ui.row().apply { setBackgroundColor(ui.color(R.color.card)) }
        val frame = FrameLayout(this).apply {
            addView(scroll)
            addView(ui.button("+ Add", true) { quickAdd() }, FrameLayout.LayoutParams(-2, ui.dp(52), Gravity.BOTTOM or Gravity.END).apply {
                setMargins(0, 0, ui.dp(16), ui.dp(16))
            })
        }
        root.addView(frame, ui.lp(-1, 0, 1f))
        root.addView(nav)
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
        out.putString("tab", tab); out.putLong("day", day.toEpochDay()); out.putInt("filter", filter); out.putString("query", query)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (tab != "Home") go("Home") else @Suppress("DEPRECATION") super.onBackPressed()
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private fun go(next: String) {
        tab = next
        render()
        scroll.scrollTo(0, 0)
        body.alpha = 0f
        body.animate().alpha(1f).setDuration(160).start()
    }

    /** Rebuilds only the visible screen; the scroll position is kept. */
    private fun render() {
        val y = scroll.scrollY
        body.removeAllViews()
        when (tab) {
            "Home" -> home(); "Plan" -> plan(); "Calendar" -> calendar(); "Habits" -> habits()
            "Insights" -> insights(); "Tasks" -> tasks(); "Notes" -> notes(); "Settings" -> settings()
        }
        nav.removeAllViews()
        TABS.forEach { name ->
            val on = name == tab
            nav.addView(ui.text(name, 12f, if (on) R.color.accent_text else R.color.muted, on).apply {
                gravity = Gravity.CENTER; isSelected = on
                setOnClickListener { go(name) }
            }, ui.lp(0, ui.dp(56), 1f))
        }
        scroll.post { scroll.scrollTo(0, y) }
    }

    private fun add(v: View) = body.addView(v)
    private fun addSpaced(v: View) = body.addView(v, ui.lp(top = 8))

    private fun taskRow(t: Task): View {
        val today = LocalDate.now()
        val late = t.doneOn == null && t.due?.isBefore(today) == true
        val detail = listOfNotNull(
            if (late) "Overdue" else null,
            t.start?.let { ui.clock(it) },
            t.day?.takeIf { it != today }?.let { ui.date(it) },
            t.due?.let { "due " + ui.date(it) },
            PRIORITIES[t.priority].takeIf { t.priority > 0 },
            REPEATS[t.repeat.ordinal].takeIf { t.repeat != Repeat.NONE },
        ).joinToString(" · ")
        return ui.item(t.title, detail, t.doneOn != null, { toggle(t) }, late) { editTask(t) }
    }

    private fun toggle(t: Task) {
        val done = t.doneOn == null
        store.setDone(t.id, done) { if (done) undoBar("Completed") { store.setDone(t.id, false) } }
    }

    /** A short-lived bar offering to reverse the last action. */
    private fun undoBar(message: String, undo: () -> Unit) {
        val frame = scroll.parent as FrameLayout
        frame.findViewWithTag<View>("undo")?.let { frame.removeView(it) }
        val bar = ui.row().apply {
            tag = "undo"
            background = ui.shape(ui.color(R.color.card), 14, ui.color(R.color.accent))
            setPadding(ui.dp(16), ui.dp(4), ui.dp(4), ui.dp(4))
            elevation = ui.dp(6).toFloat()
        }
        bar.addView(ui.text(message), ui.lp(0, -2, 1f))
        bar.addView(ui.button("Undo") { frame.removeView(bar); undo() }, ui.lp(-2, -2))
        frame.addView(bar, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply {
            setMargins(ui.dp(16), 0, ui.dp(16), ui.dp(76))
        })
        bar.postDelayed({ frame.removeView(bar) }, 6000)
    }

    private fun agenda(d: LocalDate): List<Pair<Int, View>> {
        val events = store.data.events.filter { it.occursOn(d) }.map { e ->
            val kind = if (e.block) "Time block" else "Event"
            val clash = Planner.conflicts(Slot(e.start, e.end), Planner.busy(d, store.data.tasks, store.data.events)) > 1
            e.start to ui.item(e.title, "${ui.clock(e.start)} – ${ui.clock(e.end)} · $kind" + if (clash) " · Overlaps" else "",
                highlight = clash) { editEvent(e, e.block) }
        }
        val timed = store.data.tasks.filter { it.day == d && it.start != null }.map { it.start!! to taskRow(it) }
        return (events + timed).sortedBy { it.first }
    }

    private fun home() {
        val today = LocalDate.now()
        val s = store.data
        val hello = when (LocalTime.now().hour) { in 5..11 -> "Good morning"; in 12..16 -> "Good afternoon"; else -> "Good evening" }
        val name = prefs.getString("name", "")!!
        add(ui.title(if (name.isEmpty()) hello else "$hello, $name"))
        add(ui.text(today.format(DateTimeFormatter.ofPattern("EEEE, d MMMM")), 14f, R.color.muted))
        val links = ui.row()
        listOf("Tasks", "Notes", "Settings").forEach { n ->
            links.addView(ui.button(n) { go(n) }, ui.lp(0, -2, 1f).apply { marginEnd = ui.dp(6) })
        }
        addSpaced(links)

        val todays = s.tasks.filter { (it.day == today || it.due == today) && it.doneOn == null || it.doneOn == today }
        val habits = s.habits.filter { it.scheduledOn(today) }
        val total = todays.size + habits.size
        val done = todays.count { it.doneOn != null } + habits.count { today in it.done }
        addSpaced(ui.row().apply {
            addView(Ring(this@MainActivity, done, total, ui.color(R.color.line), ui.color(R.color.accent)), ui.lp(ui.dp(88), ui.dp(88)))
            addView(ui.text(if (total == 0) "Nothing planned yet. Tap + Add." else "$done of $total done today", 17f, bold = true),
                ui.lp(0, -2, 1f).apply { leftMargin = ui.dp(16) })
        })

        val now = LocalTime.now().let { it.hour * 60 + it.minute }
        val next = (s.events.filter { it.occursOn(today) && it.start >= now }.map { it.start to it.title } +
            s.tasks.filter { it.day == today && it.doneOn == null && (it.start ?: -1) >= now }.map { it.start!! to it.title })
            .minByOrNull { it.first }
        add(ui.section("NEXT"))
        add(next?.let { ui.item(it.second, ui.clock(it.first)) { go("Plan") } } ?: ui.empty("Nothing else is scheduled today."))

        val open = s.tasks.filter { it.doneOn == null }
        val late = open.filter { it.due?.isBefore(today) == true || it.day?.isBefore(today) == true }
        if (late.isNotEmpty()) { add(ui.section("NEEDS ATTENTION")); late.forEach { add(taskRow(it)) } }

        add(ui.section("TODAY'S TASKS"))
        val list = todays.filter { it !in late }.sortedWith(compareBy<Task> { it.doneOn != null }.thenByDescending { it.priority }.thenBy { it.start ?: 1440 })
        if (list.isEmpty()) add(ui.empty("No tasks for today.")) else list.forEach { add(taskRow(it)) }

        val events = s.events.filter { it.occursOn(today) }
        if (events.isNotEmpty()) {
            add(ui.section("TODAY'S SCHEDULE"))
            events.forEach { e -> add(ui.item(e.title, "${ui.clock(e.start)} – ${ui.clock(e.end)}") { editEvent(e, e.block) }) }
        }
        if (habits.isNotEmpty()) {
            add(ui.section("HABITS"))
            habits.forEach { h -> add(ui.item(h.name, "Streak ${Streaks.current(h, today)}", today in h.done, { store.toggleHabit(h.id, today) }) { editHabit(h) }) }
        }
        val soon = open.filter { it.due != null && it.due.isAfter(today) && it.due.isBefore(today.plusDays(8)) }.sortedBy { it.due }
        if (soon.isNotEmpty()) { add(ui.section("DEADLINES THIS WEEK")); soon.forEach { add(taskRow(it)) } }
    }

    private fun dayHeader() {
        val head = ui.row()
        head.addView(ui.button("‹") { day = day.minusDays(1); render() }.apply { contentDescription = "Previous day" })
        head.addView(ui.text(ui.date(day), 18f, bold = true).apply { gravity = Gravity.CENTER; setOnClickListener { day = LocalDate.now(); render() } }, ui.lp(0, -2, 1f))
        head.addView(ui.button("›") { day = day.plusDays(1); render() }.apply { contentDescription = "Next day" })
        addSpaced(head)
    }

    private fun plan() {
        add(ui.title("Daily plan"))
        dayHeader()
        addSpaced(ui.button("Suggest a plan", true) { suggest() })
        add(ui.section("TIMELINE"))
        val entries = agenda(day)
        val now = LocalTime.now().let { it.hour * 60 + it.minute }
        var marked = day != LocalDate.now()
        val first = minOf(workStart / 60, (entries.minOfOrNull { it.first } ?: workStart) / 60)
        val last = maxOf((workEnd - 1) / 60, (entries.maxOfOrNull { it.first } ?: 0) / 60)
        for (h in first..last) {
            add(ui.text(ui.clock(h * 60), 12f, R.color.muted).apply { setPadding(ui.dp(4), ui.dp(12), 0, 0) })
            entries.filter { it.first / 60 == h }.forEach { add(it.second) }
            if (!marked && now / 60 == h) { add(ui.text("● Now ${ui.clock(now)}", 12f, R.color.warn, true)); marked = true }
        }
        add(ui.section("UNSCHEDULED"))
        val loose = store.data.tasks.filter { it.start == null && it.doneOn == null && (it.day == null || !it.day.isAfter(day)) }
        if (loose.isEmpty()) add(ui.empty("Everything has a time.")) else loose.forEach { add(taskRow(it)) }
    }

    private fun suggest() {
        val today = LocalDate.now()
        if (day.isBefore(today)) return toast("Pick today or a later day.")
        val earliest = if (day == today) LocalTime.now().let { it.hour * 60 + it.minute } + 5 else 0
        val p = Planner.suggest(day, store.data.tasks, store.data.events, workStart, workEnd, earliest)
        if (p.placed.isEmpty() && p.unfit.isEmpty()) return toast("There are no unscheduled tasks to place.")
        val lines = p.placed.joinToString("\n") { "${ui.clock(it.start)}  ${it.task.title} (${it.task.duration} min, ${it.reason})" } +
            if (p.unfit.isEmpty()) "" else "\n\nDoes not fit:\n" + p.unfit.joinToString("\n") { "• " + it.title }
        val b = AlertDialog.Builder(this).setTitle("Suggested plan")
            .setMessage(lines + "\n\nExisting commitments are not moved. This is a suggestion, not the only good order.")
            .setNegativeButton("Cancel", null)
        if (p.placed.isNotEmpty()) b.setPositiveButton("Apply") { _, _ ->
            store.saveAll(p.placed.map { it.task.copy(day = day, start = it.start) })
        }
        b.show()
    }

    private fun calendar() {
        add(ui.title(day.format(DateTimeFormatter.ofPattern("MMMM yyyy"))))
        val head = ui.row()
        head.addView(ui.button("‹ Month") { day = day.minusMonths(1); render() }, ui.lp(0, -2, 1f))
        head.addView(ui.button("Today") { day = LocalDate.now(); render() }, ui.lp(0, -2, 1f))
        head.addView(ui.button("Month ›") { day = day.plusMonths(1); render() }, ui.lp(0, -2, 1f))
        addSpaced(head)
        val mondayFirst = prefs.getBoolean("mondayFirst", true)
        val names = listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su").let { if (mondayFirst) it else listOf("Su") + it.dropLast(1) }
        addSpaced(ui.row().apply { names.forEach { addView(ui.text(it, 12f, R.color.muted).apply { gravity = Gravity.CENTER }, ui.lp(0, -2, 1f)) } })
        val first = day.withDayOfMonth(1)
        val lead = if (mondayFirst) first.dayOfWeek.value - 1 else first.dayOfWeek.value % 7
        val cells = (lead + day.lengthOfMonth() + 6) / 7 * 7
        val busy = store.data.tasks.filter { it.doneOn == null }.flatMap { listOfNotNull(it.day, it.due) }.toSet()
        var week = ui.row()
        for (i in 0 until cells) {
            val d = first.plusDays((i - lead).toLong())
            val inMonth = d.month == day.month
            val has = d in busy || store.data.events.any { it.occursOn(d) }
            week.addView(ui.text(if (inMonth) "${d.dayOfMonth}${if (has) "\n•" else "\n "}" else "", 14f,
                if (d == day) R.color.on_accent else if (d == LocalDate.now()) R.color.accent_text else R.color.ink, d == LocalDate.now()).apply {
                gravity = Gravity.CENTER
                if (d == day) background = ui.shape(ui.color(R.color.accent), 14)
                contentDescription = ui.date(d) + if (has) ", has items" else ""
                if (inMonth) setOnClickListener { day = d; render() }
            }, ui.lp(0, ui.dp(50), 1f))
            if (i % 7 == 6) { add(week); week = ui.row() }
        }
        add(ui.section(ui.date(day).uppercase()))
        val entries = agenda(day)
        entries.forEach { add(it.second) }
        val dated = store.data.tasks.filter { it.start == null && (it.day == day || it.due == day) }
        dated.forEach { add(taskRow(it)) }
        if (entries.isEmpty() && dated.isEmpty()) add(ui.empty("A free day."))
    }

    private fun habits() {
        val today = LocalDate.now()
        add(ui.title("Habits"))
        if (store.data.habits.isEmpty()) add(ui.empty("Add a habit with + Add. Rest days never break a streak."))
        store.data.habits.forEach { h ->
            val rate = Streaks.rate(h, today)
            val detail = "Streak ${Streaks.current(h, today)} · Best ${Streaks.best(h, today)} · Total ${h.done.size}" +
                (rate?.let { " · ${it.first * 100 / it.second}% of 30 days" } ?: "") +
                if (h.scheduledOn(today)) "" else " · Rest day"
            add(ui.item(h.name, detail, if (h.scheduledOn(today)) today in h.done else null, { store.toggleHabit(h.id, today) }) { editHabit(h) })
        }
    }

    private fun insights() {
        val today = LocalDate.now()
        val tasks = store.data.tasks
        add(ui.title("Insights"))
        add(ui.section("LAST 7 DAYS: TASKS COMPLETED"))
        val days = (6L downTo 0L).map { today.minusDays(it) }
        val counts = days.map { d -> tasks.count { it.doneOn == d } }
        val max = maxOf(1, counts.max())
        days.zip(counts).forEach { (d, n) ->
            addSpaced(ui.row().apply {
                contentDescription = "${ui.date(d)}: $n completed"
                addView(ui.text(d.format(DateTimeFormatter.ofPattern("EEE")), 13f, R.color.muted), ui.lp(ui.dp(44), -2))
                addView(LinearLayout(this@MainActivity).apply {
                    addView(View(this@MainActivity).apply { background = ui.shape(ui.color(R.color.accent), 6) }, ui.lp(0, ui.dp(16), n.toFloat()))
                    addView(View(this@MainActivity), ui.lp(0, ui.dp(16), (max - n).toFloat()))
                }, ui.lp(0, -2, 1f))
                addView(ui.text(" $n", 13f), ui.lp(ui.dp(36), -2))
            })
        }
        add(ui.section("OVERVIEW"))
        val done = tasks.count { it.doneOn != null }
        add(ui.item("$done of ${tasks.size} tasks completed", if (tasks.isEmpty()) "No tasks yet" else "${done * 100 / tasks.size}% completion rate") { go("Tasks") })
        add(ui.item("${tasks.count { it.doneOn == null && it.due?.isBefore(today) == true }} overdue", "Open tasks past their deadline") { filter = 3; go("Tasks") })
        val minutes = tasks.filter { it.day in days && it.start != null }.sumOf { it.duration }
        add(ui.item("${minutes / 60} h ${minutes % 60} min scheduled", "Planned task time in the last 7 days, not measured time") { go("Plan") })
        val rates = store.data.habits.mapNotNull { Streaks.rate(it, today, 7) }
        val due = rates.sumOf { it.second }
        add(ui.item(if (due == 0) "No habit data yet" else "${rates.sumOf { it.first } * 100 / due}% habit consistency", "Scheduled habit days, last 7 days") { go("Habits") })
    }

    private fun tasks() {
        add(ui.title("Tasks"))
        val search = ui.input("Search titles and notes", query)
        addSpaced(search)
        val pick = ui.spinner(FILTERS, filter)
        addSpaced(pick)
        val list = ui.column()
        add(list)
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
            if (shown.isEmpty()) list.addView(ui.empty("No tasks match."))
            shown.take(200).forEach { list.addView(taskRow(it)) }
            if (shown.size > 200) list.addView(ui.empty("Showing 200 of ${shown.size}. Search to narrow the list."))
        }
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { query = s.toString(); fill() }
            override fun afterTextChanged(s: android.text.Editable?) = Unit
        })
        pick.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, position: Int, id: Long) { filter = position; fill() }
            override fun onNothingSelected(p: AdapterView<*>?) = Unit
        }
        fill()
    }

    private fun notes() {
        add(ui.title("Notes"))
        addSpaced(ui.button("New note", true) { editNote(null) })
        if (store.data.notes.isEmpty()) add(ui.empty("Capture a thought in a few seconds."))
        store.data.notes.forEach { n ->
            add(ui.item(n.body.lineSequence().first().take(60), n.body.lineSequence().drop(1).joinToString(" ").take(80)) { editNote(n) })
        }
    }

    private fun settings() {
        add(ui.title("Settings"))
        add(ui.section("YOU"))
        add(ui.item("Name", prefs.getString("name", "")!!.ifEmpty { "Not set" }) {
            val name = ui.input("Preferred name", prefs.getString("name", "")!!)
            AlertDialog.Builder(this).setTitle("Name").setView(ui.form(name))
                .setPositiveButton("Save") { _, _ -> prefs.edit().putString("name", name.text.toString().trim()).apply(); render() }
                .setNegativeButton("Cancel", null).show()
        })
        add(ui.section("PLANNING"))
        add(ui.item("Working hours", "${ui.clock(workStart)} – ${ui.clock(workEnd)}") {
            val (from, getFrom) = ui.timeField("From", workStart, false)
            val (to, getTo) = ui.timeField("To", workEnd, false)
            AlertDialog.Builder(this).setTitle("Working hours").setView(ui.form(from, to))
                .setPositiveButton("Save") { _, _ ->
                    if (getTo()!! <= getFrom()!!) toast("The end must be after the start.")
                    else { prefs.edit().putInt("workStart", getFrom()!!).putInt("workEnd", getTo()!!).apply(); render() }
                }.setNegativeButton("Cancel", null).show()
        })
        val monday = prefs.getBoolean("mondayFirst", true)
        add(ui.item("Week starts on", if (monday) "Monday" else "Sunday") { prefs.edit().putBoolean("mondayFirst", !monday).apply(); render() })
        if (Build.VERSION.SDK_INT >= 31) {
            add(ui.section("APPEARANCE"))
            add(ui.item("Theme", "System, light or dark") {
                AlertDialog.Builder(this).setTitle("Theme").setItems(arrayOf("System", "Light", "Dark")) { _, i ->
                    getSystemService(UiModeManager::class.java).setApplicationNightMode(i)
                }.show()
            })
        }
        add(ui.section("YOUR DATA (stored only on this phone)"))
        add(ui.item("Export backup", "Save everything as a JSON file") {
            pickFile(Intent.ACTION_CREATE_DOCUMENT, 1)
        })
        add(ui.item("Restore backup", "Replace current data with a JSON backup") { pickFile(Intent.ACTION_OPEN_DOCUMENT, 2) })
        add(ui.section("ABOUT"))
        add(ui.empty("Sunslate 0.1.0 · No account, no tracking, no network access."))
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

    private fun quickAdd() {
        AlertDialog.Builder(this).setTitle("Add").setItems(arrayOf("Task", "Event", "Time block", "Habit", "Note")) { _, i ->
            when (i) { 0 -> editTask(null); 1 -> editEvent(null, false); 2 -> editEvent(null, true); 3 -> editHabit(null); else -> editNote(null) }
        }.show()
    }

    private fun editor(title: String, view: View, onDelete: (() -> Unit)?, onSave: () -> String?) {
        val b = AlertDialog.Builder(this).setTitle(title).setView(view).setPositiveButton("Save", null).setNegativeButton("Cancel", null)
        if (onDelete != null) b.setNeutralButton("Delete") { _, _ ->
            AlertDialog.Builder(this).setMessage("Delete this permanently?")
                .setPositiveButton("Delete") { _, _ -> onDelete() }.setNegativeButton("Keep", null).show()
        }
        val d = b.create()
        d.setCanceledOnTouchOutside(false)
        d.show()
        // Stays open on invalid input so nothing typed is lost.
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { val error = onSave(); if (error == null) d.dismiss() else toast(error) }
    }

    private fun askForNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
    }

    private fun editTask(t: Task?) {
        val name = ui.input("What needs doing?", t?.title ?: "")
        val notes = ui.input("Notes", t?.notes ?: "", 2)
        val priority = ui.spinner(PRIORITIES, t?.priority ?: 0)
        val (dueView, due) = ui.dateField("Deadline", t?.due, true)
        val (dayView, plannedDay) = ui.dateField("Do on", if (t != null) t.day else if (tab == "Plan" || tab == "Calendar") day else LocalDate.now(), true)
        val (timeView, time) = ui.timeField("Start time", t?.start, true)
        val durations = (DURATIONS + (t?.duration ?: 30)).distinct().sorted()
        val duration = ui.spinner(durations.map { "$it minutes" }, durations.indexOf(t?.duration ?: 30))
        val repeat = ui.spinner(REPEATS, t?.repeat?.ordinal ?: 0)
        val remind = ui.check("Remind me at the start time", t?.remind ?: false)
        val hint = ui.text("Long-press a date or time to clear it.", 12f, R.color.muted)
        editor(if (t == null) "New task" else "Edit task", ui.form(name, notes, priority, dueView, dayView, timeView, hint, duration, repeat, remind),
            t?.let { { store.delete("tasks", it.id) } }) {
            val title = name.text.toString().trim()
            val start = time()
            val on = plannedDay() ?: if (start != null) LocalDate.now() else null
            if (title.isEmpty()) return@editor "Give the task a title."
            if (remind.isChecked && start == null) return@editor "A reminder needs a start time."
            val minutes = durations[duration.selectedItemPosition]
            val task = Task(t?.id ?: Store.newId(), title, notes.text.toString(), priority.selectedItemPosition, due(), on, start, minutes,
                Repeat.entries[repeat.selectedItemPosition], remind.isChecked, t?.doneOn, t?.created ?: LocalDate.now(), t?.spawnedId)
            if (remind.isChecked) askForNotifications()
            val others = Planner.busy(on ?: LocalDate.now(), store.data.tasks.filter { it.id != task.id }, store.data.events)
            if (start != null && task.doneOn == null && Planner.conflicts(Slot(start, start + minutes), others) > 0) toast("Saved. It overlaps another commitment.")
            store.save(task)
            null
        }
    }

    private fun editEvent(e: Event?, block: Boolean) {
        val name = ui.input(if (block) "What is this time for?" else "Event title", e?.title ?: "")
        val (dayView, date) = ui.dateField("Date", e?.day ?: day, false)
        val (startView, start) = ui.timeField("Starts", e?.start ?: 9 * 60, false)
        val (endView, end) = ui.timeField("Ends", e?.end ?: 10 * 60, false)
        val repeat = ui.spinner(REPEATS, e?.repeat?.ordinal ?: 0)
        val remind = ui.check("Remind me", e?.remind ?: false)
        val note = ui.text(if (e != null && e.repeat != Repeat.NONE) "Changes and deletion apply to the whole series." else "", 12f, R.color.muted)
        editor((if (e == null) "New " else "Edit ") + if (block) "time block" else "event", ui.form(name, dayView, startView, endView, repeat, remind, note),
            e?.let { { store.delete("events", it.id) } }) {
            val title = name.text.toString().trim()
            if (title.isEmpty()) return@editor "Give it a title."
            if (end()!! <= start()!!) return@editor "The end must be after the start."
            val event = Event(e?.id ?: Store.newId(), title, date()!!, start()!!, end()!!, Repeat.entries[repeat.selectedItemPosition], block, remind.isChecked)
            if (remind.isChecked) askForNotifications()
            val others = Planner.busy(event.day, store.data.tasks, store.data.events.filter { it.id != event.id })
            if (Planner.conflicts(Slot(event.start, event.end), others) > 0) toast("Saved. It overlaps another commitment.")
            store.save(event)
            null
        }
    }

    private fun editHabit(h: Habit?) {
        val name = ui.input("Habit name", h?.name ?: "")
        val mask = h?.maskOn(LocalDate.now()) ?: 127
        val boxes = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
            .mapIndexed { i, d -> ui.check(d, mask and (1 shl i) != 0) }
        editor(if (h == null) "New habit" else "Edit habit", ui.form(name, *boxes.toTypedArray()), h?.let { { store.delete("habits", it.id) } }) {
            val title = name.text.toString().trim()
            val newMask = boxes.foldIndexed(0) { i, m, b -> if (b.isChecked) m or (1 shl i) else m }
            if (title.isEmpty()) return@editor "Give the habit a name."
            if (newMask == 0) return@editor "Choose at least one day."
            store.saveHabit(h?.id ?: Store.newId(), title, newMask, h?.created ?: LocalDate.now())
            null
        }
    }

    /** Notes save automatically when the editor closes or the app is backgrounded. */
    private var saveOpenNote: (() -> Unit)? = null
    private fun editNote(n: Note?) {
        val id = n?.id ?: Store.newId()
        val text = ui.input("Write here", n?.body ?: "", 6)
        var deleted = false
        saveOpenNote = { if (!deleted && (n != null || text.text.isNotBlank())) store.saveNote(id, text.text.toString()) }
        val b = AlertDialog.Builder(this).setTitle("Note").setView(ui.form(text)).setPositiveButton("Done", null)
        if (n != null) b.setNeutralButton("Delete") { _, _ ->
            deleted = true
            store.delete("notes", id)
            undoBar("Note deleted") { store.saveNote(id, n.body) }
        }
        b.setOnDismissListener { saveOpenNote?.invoke(); saveOpenNote = null }.show()
    }

    override fun onPause() { saveOpenNote?.invoke(); super.onPause() }
}
