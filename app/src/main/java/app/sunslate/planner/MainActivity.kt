package app.sunslate.planner

import kotlin.concurrent.thread
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.*
import app.sunslate.planner.core.*
import java.io.ByteArrayOutputStream
import java.time.LocalDate

internal val REPEATS = listOf("Never", "Daily", "Weekly")
internal val TABS = listOf("Today", "Plan", "Habits")

class MainActivity : Activity() {
    internal lateinit var ui: Ui
    internal lateinit var store: Store
    internal lateinit var root: FrameLayout
    internal lateinit var shell: LinearLayout
    internal lateinit var content: FrameLayout
    internal lateinit var body: LinearLayout
    internal lateinit var scroll: ScrollView
    companion object {
        const val ADD = "app.sunslate.planner.ADD"
        const val ADD_HABIT = "app.sunslate.planner.ADD_HABIT"
    }
    internal lateinit var nav: GooNav
    internal lateinit var add: View
    internal var onboarding: Onboarding? = null
    internal var onboardStep = 0
    internal var tab = "Today"
    internal var day: LocalDate = LocalDate.now()
    internal var month = false
    internal var filter = 0
    internal var query = ""
    internal var justChecked: String? = null
    internal val scrolls = HashMap<String, Int>()
    internal val seen = HashSet<String>()           // rows that have already made their entrance
    internal val lastNumbers = HashMap<String, Int>() // so numbers only move when they change
    internal var order = 0
    internal var searching = false
    private val busyByDay = HashMap<LocalDate, List<Slot>>()
    private var signature: Signature? = null
    private lateinit var halo: Halo
    private lateinit var topMark: LogoMark
    internal var saveOpenNote: (() -> Unit)? = null
    internal val prefs by lazy { getSharedPreferences("settings", MODE_PRIVATE) }
    internal val workStart get() = prefs.getInt("workStart", 9 * 60)
    internal val workEnd get() = prefs.getInt("workEnd", 18 * 60)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        ui = Ui(this)
        Feedback.load(this)
        Reminders.channels(this)
        store = Store.get(this)
        state?.let {
            tab = it.getString("tab", "Today"); day = LocalDate.ofEpochDay(it.getLong("day"))
            month = it.getBoolean("month"); filter = it.getInt("filter"); query = it.getString("query", "")
            onboardStep = it.getInt("step")
        }
        body = ui.column().apply { setPadding(ui.dp(20), ui.dp(10), ui.dp(20), ui.dp(120)); clipChildren = false; clipToPadding = false }
        scroll = ScrollView(this).apply { addView(body); isVerticalScrollBarEnabled = false }
        add = ImageButton(this).apply {
            setImageResource(R.drawable.ic_plus)
            imageTintList = android.content.res.ColorStateList.valueOf(ui.color(R.color.on_accent))
            background = ui.ripple(ui.shape(ui.color(R.color.accent), 32))
            elevation = ui.dp(6).toFloat()
            contentDescription = "Add"
            setOnClickListener { animate().rotationBy(180f).setDuration(420).setInterpolator(Motion.spring).start(); addNew() }
            Motion.pressable(this, 0.85f)
        }
        content = FrameLayout(this).apply {
            addView(scroll)
            halo = Halo(this@MainActivity)
            addView(halo, FrameLayout.LayoutParams(ui.dp(98), ui.dp(98), Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, 0, -ui.dp(2)) })
            addView(add, FrameLayout.LayoutParams(ui.dp(62), ui.dp(62), Gravity.BOTTOM or Gravity.END).apply {
                setMargins(0, 0, ui.dp(18), ui.dp(16))
            })
        }
        nav = GooNav(this, listOf("Today" to R.drawable.ic_today, "Plan" to R.drawable.ic_plan,
            "Habits" to R.drawable.ic_habits)) { i ->
            if (tab == TABS[i]) scroll.smoothScrollTo(0, 0) else go(TABS[i])
        }
        val bar = topBar()
        // The add button steps aside while reading down the page and comes back on the way up.
        var tucked = false
        scroll.setOnScrollChangeListener { _, _, y, _, was ->
            signature?.appear(); bar.elevation = if (y > ui.dp(4)) ui.dp(6).toFloat() else 0f
            val hide = when { y < ui.dp(24) || y < was - ui.dp(2) -> false; y > was + ui.dp(2) -> true; else -> tucked }
            if (hide != tucked) {
                tucked = hide
                for (v in listOf(add, halo)) v.animate().translationY(if (hide) ui.dp(110).toFloat() else 0f)
                    .alpha(if (hide) 0f else 1f).setDuration(if (Motion.on) 260 else 0).start()
                add.isEnabled = !hide
            }
        }
        shell = ui.column()
        shell.addView(bar)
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
        if (state == null) root.post { arrive(intent) }
        if (!prefs.getBoolean("onboarded", false)) showOnboarding()
        if (state == null && Motion.on) {
            val intro = Intro(this)
            root.addView(intro)
            if (Build.VERSION.SDK_INT >= 31) splashScreen.setOnExitAnimationListener { splash -> splash.remove(); intro.start() }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        arrive(intent)
    }

    /** A launcher shortcut, the widget's + or text shared from another app opens the add sheet. Nothing is saved until Save. */
    private fun arrive(i: Intent) {
        if (!prefs.getBoolean("onboarded", false) || i.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        val shared = if (i.action == Intent.ACTION_SEND) i.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.trim() else null
        if (i.action != ADD && i.action != ADD_HABIT && shared.isNullOrEmpty()) return
        ui.dismissAll()
        if (tab != "Today") go("Today")
        if (i.action == ADD_HABIT) editHabit(null) else addTask(shared.orEmpty())
    }

    /** The logo lives at the top of every screen; tap it to see the sun rise again. */
    private fun topBar(): View {
        val mark = LogoMark(this)
        topMark = mark
        val word = Wordmark(this, 250)
        val brand = ui.row().apply {
            minimumHeight = ui.dp(48)
            addView(mark, LinearLayout.LayoutParams(ui.dp(42), ui.dp(40)))
            addView(word, ui.lp(0, ui.dp(30), 1f).apply { leftMargin = ui.dp(8); rightMargin = ui.dp(8) })
            contentDescription = "Sunslate home"
            setOnClickListener { mark.play(); word.play(); if (tab != "Today") go("Today") else scroll.smoothScrollTo(0, 0) }
            Motion.pressable(this)
        }
        return ui.row().apply {
            setBackgroundColor(ui.color(R.color.bg))
            setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(10))
            addView(brand, ui.lp(0, -2, 1f))
            addView(ui.icon(R.drawable.ic_settings, "Settings") { if (tab != "Settings") go("Settings") })
        }
    }

    internal fun showOnboarding() {
        val o = Onboarding(ui, onboardStep, prefs.getString("name", "")!!, prefs.getBoolean("mondayFirst", true), { onboardStep = it }) { name, monday ->
            prefs.edit().putString("name", name).putBoolean("mondayFirst", monday).putBoolean("onboarded", true).apply()
            onboarding?.let { root.removeView(it.view) }
            onboarding = null
            shell.visibility = View.VISIBLE
            seen.clear()
            render()
            store.write() // starts the morning and evening summaries
            askOnce()
        }
        onboarding = o
        shell.visibility = View.INVISIBLE
        root.addView(o.view)
    }

    override fun onStart() {
        super.onStart()
        store.onChange = { render() }
        store.onError = { notice(it) }
        render()
        store.write()
        if (prefs.getBoolean("onboarded", false)) askOnce()
    }

    private fun askOnce() {
        if (prefs.getBoolean("askedNotifications", false)) return
        prefs.edit().putBoolean("askedNotifications", true).apply()
        askForNotifications()
    }

    // Sheets and full screens are closed with the activity, so none is left behind pointing at it.
    override fun onDestroy() { ui.dismissAll(); super.onDestroy() }

    override fun onStop() { store.onChange = null; store.onError = null; super.onStop() }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putString("tab", tab); out.putLong("day", day.toEpochDay()); out.putBoolean("month", month)
        out.putInt("filter", filter); out.putString("query", query); out.putInt("step", onboardStep)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            onboarding == null && tab != "Today" -> go("Today")
            else -> @Suppress("DEPRECATION") super.onBackPressed()
        }
    }

    /** Switches at once; each screen keeps its own scroll position. */
    internal fun go(next: String) {
        scrolls[tab] = scroll.scrollY
        // Pages move the way you travelled: right for later tabs and sub-screens, left on the way back.
        val from = TABS.indexOf(tab).let { if (it < 0) TABS.size else it }
        val to = TABS.indexOf(next).let { if (it < 0) TABS.size else it }
        tab = next
        seen.clear()
        searching = false
        render(scrolls[next] ?: 0)
        topMark.play()
        halo.pulse()
        if (Motion.on) {
            body.animate().cancel()
            body.translationX = ui.dp(if (to >= from) 56 else -56).toFloat()
            body.alpha = 0.2f
            body.animate().translationX(0f).alpha(1f).setDuration(Motion.EMPHASIS).setInterpolator(Motion.enter).withLayer().start()
        }
    }

    internal fun render(position: Int = scroll.scrollY) {
        val began = System.nanoTime()
        body.removeAllViews()
        busyByDay.clear()
        order = 0
        signature = null
        ui.fresh = seen.isEmpty()
        if (!store.loaded) loading() else when (tab) {
            "Plan" -> plan(); "Habits" -> habits()
            "Tasks" -> tasks(); "Notes" -> notes(); "Settings" -> settings(); "Gallery" -> gallery()
            else -> today()
        }
        if (store.loaded && tab in TABS) {
            val line = when (tab) { "Plan" -> "One day at a time."; "Habits" -> "Small steps, every sunrise."; else -> "Make your day feel lighter." }
            val sign = Signature(this, line)
            signature = sign
            body.addView(sign, ui.lp(top = 28))
            if (!ui.fresh) sign.appear(true) else sign.postDelayed({ sign.appear() }, 500)
        }
        nav.select(TABS.indexOf(tab), true)
        justChecked = null
        scroll.post { scroll.scrollTo(0, position) }
        Log.d("Sunslate", "render $tab ${(System.nanoTime() - began) / 1_000_000} ms")
    }

    /** Adds a view; it animates in only the first time its key appears on this visit. */
    internal fun show(v: View, key: String, top: Int = -1) {
        if (top >= 0) body.addView(v, ui.lp(top = top)) else body.addView(v)
        if (seen.add(key)) Motion.rise(v, order++)
    }

    internal fun loading() {
        body.addView(LogoMark(this, looping = true), ui.lp(-1, ui.dp(96), top = 24))
        for (i in 0..3) body.addView(View(this).apply {
            background = ui.shape(ui.color(R.color.line), 20); alpha = 0.5f
            contentDescription = "Loading"
        }, ui.lp(-1, ui.dp(if (i == 0) 120 else 64), top = 12))
    }

    internal fun counted(key: String, value: Int, suffix: String = "", type: Type = Type.NUMBER): View {
        val from = lastNumbers.put(key, value) ?: 0
        return ui.count(from, value, suffix, type)
    }

    /** Busy time per day, worked out once per redraw. */
    private fun busy(d: LocalDate) = busyByDay.getOrPut(d) { Planner.busy(d, store.data.tasks, store.data.events) }

    /** [viewing] is the day on screen; a past day is history, a future one has not happened yet. */
    internal fun taskRow(t: Task, viewing: LocalDate = LocalDate.now()): View {
        val today = LocalDate.now()
        val label = Rules.label(t, today)
        val start = t.start
        val on = t.day
        val clash = t.doneOn == null && start != null && on != null && Rules.clashes(Slot(start, start + t.duration), busy(on))
        val past = viewing.isBefore(today)
        val future = t.doneOn == null && !Rules.canComplete(t, today)
        val detail = listOfNotNull(
            label,
            start?.let { ui.clock(it) },
            on?.takeIf { it != viewing }?.let { ui.date(it) },
            t.due?.let { "due " + ui.date(it) },
            "Important".takeIf { t.priority >= 3 },
            REPEATS[t.repeat.ordinal].takeIf { t.repeat != Repeat.NONE },
            "Overlaps".takeIf { clash },
        ).joinToString(" · ")
        val check = {
            when {
                past -> notice("That day has passed. Finish it from Today.", "Today") { go("Today") }
                future -> notice("Planned for ${ui.date(on!!)}.", "Do today") { store.save(t.copy(day = today)) }
                else -> toggle(t)
            }
        }
        return ui.item(t.title, detail, t.doneOn != null, check, label != null || clash, justChecked == t.id,
            locked = past || future,
            onLater = if (t.doneOn == null && !past && !future) {
                { moveTo(listOf(t), today.plusDays(1), "Moved to tomorrow") }
            } else null) { editTask(t) }
    }

    internal fun eventRow(e: Event, d: LocalDate): View {
        val clash = Rules.clashes(Slot(e.start, e.end), busy(d))
        return ui.item(e.title, "${ui.clock(e.start)} – ${ui.clock(e.end)}" + if (clash) " · Overlaps" else "",
            highlight = clash) { editEvent(e, e.block) }
    }

    internal fun showTask(t: Task, viewing: LocalDate = LocalDate.now()) = show(taskRow(t, viewing), "t" + t.id)

    /** Long lists stop early and point at the full list, so a screen never builds thousands of rows. */
    internal fun showTasks(list: List<Task>, filter: TaskFilter, viewing: LocalDate = LocalDate.now(), limit: Int = 40) {
        list.take(limit).forEach { showTask(it, viewing) }
        if (list.size > limit) body.addView(ui.button("See all ${list.size}") {
            this.filter = filter.ordinal; query = ""; go("Tasks")
        }, ui.lp(top = 8))
    }

    /** Replans tasks, with one tap to put every one of them back exactly as it was. */
    internal fun moveTo(list: List<Task>, date: LocalDate, message: String) {
        store.saveAll(list.map { Rules.moved(it, date) })
        notice(message, "Undo") { store.saveAll(list) }
    }

    /** Unfinished work from earlier days, shown the same way on Today and Plan. */
    internal fun leftOver(late: List<Task>, shownAbove: String? = null) {
        if (late.isEmpty()) return
        // A task already on the card above is not listed twice, but the button still moves it.
        val rest = late.filter { it.id != shownAbove }
        if (rest.isNotEmpty()) {
            body.addView(ui.section("Left over"))
            showTasks(rest, TaskFilter.LATE)
        }
        body.addView(ui.button(if (late.size == 1) "Move it to today" else "Move all ${late.size} to today") {
            moveTo(late, LocalDate.now(), "Moved to today")
        }, ui.lp(top = 10))
    }

    private fun toggle(t: Task) {
        val done = t.doneOn == null
        if (done) { justChecked = t.id; Feedback.completed(this) }
        store.setDone(t.id, done) { if (done) notice("Task completed", "Undo") { store.setDone(t.id, false) } }
    }

    internal fun habitRow(h: Habit, detail: String, today: LocalDate): View =
        ui.item(h.name, detail, if (h.scheduledOn(today)) today in h.done else null, {
            if (today !in h.done) { justChecked = h.id; Feedback.completed(this) }
            store.toggleHabit(h.id, today)
        }, animateCheck = justChecked == h.id) { editHabit(h) }

    /** A full-screen moment when the last thing for today is finished. */
    internal fun celebrate() {
        Feedback.allDone(this)
        val layer = ui.column().apply {
            gravity = Gravity.CENTER
            setBackgroundColor(ui.color(R.color.bg))
            val mark = LogoMark(this@MainActivity)
            addView(mark, LinearLayout.LayoutParams(ui.dp(220), ui.dp(210)))
            addView(ui.text("All done!", Type.DISPLAY).apply { gravity = Gravity.CENTER }, ui.lp(top = 12))
            addView(ui.text("Today is yours now.", Type.BODY, R.color.muted).apply { gravity = Gravity.CENTER }, ui.lp(top = 6))
            isClickable = true
            setOnClickListener { root.removeView(this) }
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            alpha = 0f
        }
        root.addView(layer)
        layer.animate().alpha(1f).setDuration(Motion.BASE).withEndAction { Burst.from(layer.getChildAt(0)) }.start()
        if (!Motion.on) layer.alpha = 1f
        layer.postDelayed({ layer.animate().alpha(0f).setDuration(Motion.EMPHASIS).withEndAction { root.removeView(layer) }.start() }, 2200)
    }

    /** The one message bar. A new message replaces the last, so messages never queue or go stale. */
    internal fun notice(message: String, action: String? = null, onAction: () -> Unit = {}) {
        content.findViewWithTag<View>("notice")?.let { content.removeView(it) }
        val bar = ui.row().apply {
            tag = "notice"
            background = ui.shape(ui.color(R.color.raised), 26, ui.color(R.color.line))
            setPadding(ui.dp(10), ui.dp(4), ui.dp(if (action == null) 18 else 4), ui.dp(4))
            minimumHeight = ui.dp(52)
            elevation = ui.dp(8).toFloat()
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        bar.addView(LogoMark(this).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(ui.dp(34), ui.dp(34)).apply { marginEnd = ui.dp(8) })
        bar.addView(ui.text(message, Type.STRONG), ui.lp(0, -2, 1f))
        if (action != null) bar.addView(ui.button(action) { content.removeView(bar); onAction() }, ui.lp(-2, -2))
        content.addView(bar, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply {
            setMargins(ui.dp(16), 0, ui.dp(90), ui.dp(20))
        })
        Motion.rise(bar)
        bar.postDelayed({ content.removeView(bar) }, if (action == null) 4000L else 7000L)
    }

    internal fun header(title: String, subtitle: String? = null, back: Boolean = false) {
        val row = ui.row()
        if (back) row.addView(ui.icon(R.drawable.ic_back, "Back to Today") { go("Today") }.apply {
            (layoutParams as LinearLayout.LayoutParams).marginEnd = ui.dp(12)
        })
        row.addView(ui.title(title), ui.lp(0, -2, 1f))
        body.addView(row)
        if (subtitle != null) body.addView(ui.text(subtitle, Type.SUPPORT, R.color.muted))
    }

    /** The date a new item starts with: the day being planned, but never one already past. */
    internal fun newDate(): LocalDate {
        val today = LocalDate.now()
        return if (tab == "Plan" && day.isAfter(today)) day else today
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        val uri = data?.data ?: return
        if (result != RESULT_OK) return
        if (request == 3) {
            // Decoding a large picture can take a moment, so it happens off the main thread.
            thread {
                val ok = Profile.savePhoto(this, uri)
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    if (ok) { render(); openProfile() } else notice("That picture could not be opened.")
                }
            }
            return
        }
        if (request == 1) {
            notice("Saving backup…")
            store.export { json ->
                val ok = json != null && runCatching { contentResolver.openOutputStream(uri, "wt")!!.use { it.write(json.toByteArray()) } }.isSuccess
                notice(if (ok) "Backup saved." else "The backup could not be saved.")
            }
        } else restoreFrom(uri)
    }

    private fun restoreFrom(uri: Uri) {
        // Read no more than one byte past the limit, whatever the file claims to be.
        val bytes = runCatching {
            contentResolver.openInputStream(uri)!!.use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(64 * 1024)
                while (out.size() <= Backup.MAX_BYTES) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                }
                out.toByteArray()
            }
        }.getOrNull() ?: return notice("That file could not be read.")
        if (bytes.size > Backup.MAX_BYTES) return notice("The backup is too large.")
        val (backup, problem) = store.parse(bytes.decodeToString())
        if (backup == null) return notice(problem!!)
        val count = { k: String -> backup.tables.getValue(k).size }
        ui.confirm("Replace all data?",
            "The backup has ${count("tasks")} tasks, ${count("events")} events, ${count("habits")} habits and ${count("notes")} notes. " +
                "Current data will be replaced" + if (backup.settings.isEmpty()) "." else ", and its settings applied.",
            "Replace") { button, d ->
            ui.busy(button, "Restoring…")
            store.restore(backup) { ok ->
                d.dismiss()
                if (ok) Feedback.load(this)
                notice(if (ok) "Restored." else "The file is damaged. Nothing changed.")
            }
        }
    }

    override fun onRequestPermissionsResult(request: Int, permissions: Array<out String>, results: IntArray) {
        if (results.firstOrNull() == PackageManager.PERMISSION_DENIED)
            notice("Reminders stay off until notifications are allowed.")
    }

    override fun onPause() { saveOpenNote?.invoke(); super.onPause() }
}
