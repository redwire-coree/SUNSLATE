package app.sunslate.planner

import android.app.Dialog
import android.content.Context
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import app.sunslate.planner.core.Task
import java.time.LocalDate

/** The one running focus session, kept in preferences so it survives leaving the app. */
class Focus(c: Context) {
    private val app = c.applicationContext
    private val p = app.getSharedPreferences("focus", Context.MODE_PRIVATE)
    val task: String? get() = p.getString("task", null)
    val length: Long get() = p.getLong("length", 25 * 60_000L)
    val running: Boolean get() = p.getLong("end", 0) > 0
    val left: Long get() = if (running) (p.getLong("end", 0) - System.currentTimeMillis()).coerceAtLeast(0) else p.getLong("left", length)

    fun start(id: String, title: String, millis: Long, total: Long) {
        val end = System.currentTimeMillis() + millis
        p.edit().putString("task", id).putLong("end", end).putLong("length", total).apply()
        Reminders.focusAlarm(app, end, title)
    }

    fun pause() {
        val rest = left
        p.edit().putLong("left", rest).remove("end").apply()
        Reminders.focusAlarm(app, null)
    }

    /** Ends the session and adds the time spent to today's total. */
    fun finish() {
        if (task == null) return
        val minutes = ((length - left) / 60_000L).toInt()
        p.edit().remove("task").remove("end").remove("left")
            .putInt(key(), today() + minutes).apply()
        Reminders.focusAlarm(app, null)
    }

    private fun key() = "day_" + LocalDate.now().toEpochDay()
    fun today() = p.getInt(key(), 0)
}

/** A quiet full screen with one task and one countdown. */
internal fun MainActivity.openFocus(t: Task) {
    if (ui.showing("focus") != null) return
    val focus = Focus(this)
    if (focus.task != null && focus.task != t.id) focus.finish()
    val d = Dialog(this, R.style.App)
    var choice = 25 * 60_000L
    val page = ui.column().apply {
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(ui.dp(28), ui.dp(48), ui.dp(28), ui.dp(32))
    }
    page.addView(LogoMark(this, looping = true), LinearLayout.LayoutParams(ui.dp(88), ui.dp(82)))
    page.addView(ui.text("Focus on one thing", Type.LABEL, R.color.muted).apply { gravity = Gravity.CENTER }, ui.lp(top = 8))
    page.addView(ui.text(t.title, Type.TITLE).apply { gravity = Gravity.CENTER }, ui.lp(top = 6))
    val ring = SunRing(this, 0f, "25:00", animate = false).apply { textSize = 40f }
    page.addView(ring, LinearLayout.LayoutParams(ui.dp(250), ui.dp(250)).apply { topMargin = ui.dp(24) })

    val controls = ui.column()
    page.addView(controls, ui.lp(top = 20))
    lateinit var tick: Runnable
    fun paint() {
        val active = focus.task == t.id
        val left = if (active) focus.left else choice
        val total = if (active) focus.length else choice
        val seconds = (left + 999) / 1000
        ring.update(1f - left.toFloat() / total, "%d:%02d".format(seconds / 60, seconds % 60))
    }
    fun draw() {
        controls.removeAllViews()
        val active = focus.task == t.id
        if (active && focus.running) d.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else d.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (!active) {
            val lengths = listOf(15, 25, 50)
            controls.addView(Segmented(this, lengths.map { "$it min" }, lengths.indexOf((choice / 60_000L).toInt())) {
                choice = lengths[it] * 60_000L; paint()
            })
        }
        controls.addView(ui.primary(if (!active) "Start" else if (focus.running) "Pause" else "Resume") {
            if (!active) { askForNotifications(); focus.start(t.id, t.title, choice, choice) }
            else if (focus.running) focus.pause() else focus.start(t.id, t.title, focus.left, focus.length)
            draw()
        }, ui.lp(top = 12))
        controls.addView(ui.button("I finished it") {
            if (focus.task == t.id) focus.finish()
            d.dismiss()
            store.setDone(t.id, true) { celebrateFocus() }
        }, ui.lp(top = 10))
        if (active) controls.addView(ui.tertiary("Stop timer") { focus.finish(); draw() }, ui.lp(top = 6))
        controls.addView(ui.tertiary("Close") { d.dismiss() }, ui.lp(top = 2))
        paint()
    }
    tick = Runnable {
        if (focus.task == t.id && focus.running) {
            if (focus.left == 0L) {
                focus.finish()
                Feedback.allDone(this)
                Burst.from(ring)
                draw()
                notice("Focus time is up. Well done.")
            } else paint()
        }
        ring.postDelayed(tick, 500)
    }
    d.setContentView(ScrollView(this).apply {
        setBackgroundColor(ui.color(R.color.bg)); isFillViewport = true
        addView(page)
    }, ViewGroup.LayoutParams(-1, -1))
    draw()
    d.setOnDismissListener { ring.removeCallbacks(tick); render() }
    ui.track("focus", d)
    d.show()
    d.window?.setLayout(-1, -1)
    ring.post(tick)
}

internal fun MainActivity.celebrateFocus() {
    Feedback.completed(this)
    notice("Done. ${Focus(this).today()} min focused today.")
}
