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
    val actions = listOf<Triple<String, Int, () -> Unit>>(
        Triple("New task", R.drawable.ic_tasks) { editTask(null) },
        Triple("New event", R.drawable.ic_plan) { editEvent(null, false) },
        Triple("New time block", R.drawable.ic_today) { editEvent(null, true) },
        Triple("New habit", R.drawable.ic_habits) { editHabit(null) },
        Triple("New note", R.drawable.ic_notes) { editNote(null) },
    )
    column.addView(LogoMark(this), LinearLayout.LayoutParams(ui.dp(72), ui.dp(68)).apply { gravity = Gravity.END })
    actions.forEachIndexed { i, (label, icon, action) ->
        val v = ui.text(label, Type.SECTION).apply {
            gravity = Gravity.CENTER_VERTICAL; minHeight = ui.dp(58)
            setPadding(ui.dp(22), 0, ui.dp(26), 0)
            setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0)
            compoundDrawablePadding = ui.dp(14)
            compoundDrawableTintList = android.content.res.ColorStateList.valueOf(ui.color(R.color.accent_text))
            background = ui.ripple(ui.shape(ui.color(R.color.raised), 29))
            isClickable = true; isFocusable = true
            setOnClickListener { closeMenu(); action() }
            Motion.pressable(this)
        }
        column.addView(v, ui.lp(-2, -2, top = 12).apply { gravity = Gravity.END })
        if (Motion.on) {
            v.alpha = 0f; v.translationY = ui.dp(48).toFloat(); v.scaleX = 0.8f; v.scaleY = 0.8f
            v.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f).setStartDelay((actions.size - 1 - i) * Motion.STAGGER)
                .setDuration(Motion.EMPHASIS).setInterpolator(Motion.spring).start()
        }
    }
    val close = ImageButton(this).apply {
        setImageResource(R.drawable.ic_plus)
        imageTintList = android.content.res.ColorStateList.valueOf(ui.color(R.color.on_accent))
        background = ui.ripple(ui.shape(ui.color(R.color.accent), 32))
        contentDescription = "Close"
        setOnClickListener { closeMenu() }
        Motion.pressable(this, 0.88f)
        if (Motion.on) animate().rotation(135f).setDuration(Motion.EMPHASIS).setInterpolator(Motion.spring).start() else rotation = 45f
    }
    column.addView(close, LinearLayout.LayoutParams(ui.dp(62), ui.dp(62)).apply { gravity = Gravity.END; topMargin = ui.dp(18) })
    // Sit the close button exactly where the add button is.
    overlay.addView(column, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.END).apply {
        setMargins(ui.dp(18), ui.dp(18), ui.dp(18), ui.dp(16) + nav.height)
    })
    menu = overlay
    add.visibility = View.INVISIBLE
    shell.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    shell.descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
    root.addView(overlay)
}

internal fun MainActivity.closeMenu() {
    menu?.let { root.removeView(it) }
    if (menu != null && Motion.on) { add.rotation = 135f; add.animate().rotation(0f).setDuration(Motion.EMPHASIS).setInterpolator(Motion.spring).start() }
    menu = null
    add.visibility = View.VISIBLE
    shell.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
    shell.descendantFocusability = android.view.ViewGroup.FOCUS_AFTER_DESCENDANTS
}
