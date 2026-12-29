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

/** Staggered quick actions above a dimmed screen. */
internal fun MainActivity.openMenu() {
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

internal fun MainActivity.closeMenu() {
    menu?.let { root.removeView(it) }
    menu = null
    add.visibility = View.VISIBLE
    shell.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
    shell.descendantFocusability = android.view.ViewGroup.FOCUS_AFTER_DESCENDANTS
}
