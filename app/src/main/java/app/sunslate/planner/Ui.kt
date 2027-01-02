package app.sunslate.planner

import android.animation.ValueAnimator
import android.app.DatePickerDialog
import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.*
import app.sunslate.planner.core.Planner
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Spacing, radius and the components every screen is built from. */
class Ui(val c: Context) {
    fun dp(v: Int) = (v * c.resources.displayMetrics.density).toInt()
    fun color(id: Int) = c.getColor(id)
    val h24 get() = android.text.format.DateFormat.is24HourFormat(c)
    fun clock(m: Int) = Planner.clock(m, h24)
    fun date(d: LocalDate): String = d.format(DateTimeFormatter.ofPattern("EEE, d MMM"))

    fun shape(fill: Int, radius: Int = 20, stroke: Int? = null) = GradientDrawable().apply {
        setColor(fill); cornerRadius = dp(radius).toFloat(); stroke?.let { setStroke(dp(1), it) }
    }
    fun ripple(bg: GradientDrawable) = RippleDrawable(ColorStateList.valueOf(color(R.color.accent_soft)), bg, bg)

    fun column() = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
    fun row() = LinearLayout(c).apply { gravity = Gravity.CENTER_VERTICAL }
    fun lp(w: Int = -1, h: Int = -2, weight: Float = 0f, top: Int = 0) =
        LinearLayout.LayoutParams(w, h, weight).apply { topMargin = dp(top) }

    fun text(s: String, type: Type = Type.BODY, color: Int = R.color.ink) = TextView(c).apply {
        text = s; type.apply(this); setTextColor(color(color))
    }
    private fun heading(v: View) { if (android.os.Build.VERSION.SDK_INT >= 28) v.isAccessibilityHeading = true }
    fun title(s: String) = text(s, Type.TITLE).apply { heading(this) }
    /** True on the first draw of a screen, so headings rise once and not on every change. */
    var fresh = true

    fun section(s: String) = row().apply {
        setPadding(dp(4), dp(30), 0, dp(4))
        val mark = LogoMark(c, auto = false)
        mark.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        if (fresh && Motion.on) mark.postDelayed({ mark.play() }, 250) else mark.rest()
        addView(mark, LinearLayout.LayoutParams(dp(30), dp(28)).apply { marginEnd = dp(6) })
        addView(text(s, Type.SECTION).apply { heading(this) })
    }

    fun button(label: String, onClick: () -> Unit) = text(label, Type.BUTTON, R.color.accent_text).apply {
        gravity = Gravity.CENTER; minHeight = dp(48); minWidth = dp(48)
        setPadding(dp(16), 0, dp(16), 0)
        background = ripple(shape(color(R.color.accent_soft), 24))
        isClickable = true; isFocusable = true
        setOnClickListener { onClick() }
        Motion.pressable(this)
    }

    fun primary(label: String, onClick: () -> Unit) = SpecularButton(c, label).apply { setOnClickListener { onClick() }; Motion.pressable(this) }

    /** A quiet action that sits under the main ones. */
    fun tertiary(label: String, onClick: () -> Unit) = button(label, onClick).apply { background = ripple(shape(0, 24)) }

    /** For actions that remove or replace data. */
    fun destructive(label: String, onClick: () -> Unit) = button(label, onClick).apply {
        setTextColor(color(R.color.warn))
        background = ripple(shape(color(R.color.card), 24, color(R.color.warn)))
    }

    fun disable(v: View) { v.isEnabled = false; v.alpha = 0.45f }

    /** Shows that an action is running and stops a second tap. */
    fun busy(button: TextView, label: String = "Working…") { button.text = label; disable(button) }

    fun error() = text("", Type.SUPPORT, R.color.warn).apply {
        visibility = View.GONE
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_ASSERTIVE
    }

    fun flow(views: List<View>) = FlowLayout(c).apply { views.forEach { addView(it, ViewGroup.LayoutParams(-2, -2)) } }

    fun art(res: Int) = ImageView(c).apply {
        setImageResource(res)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO // decoration; the text says it
    }

    fun icon(res: Int, label: String, onClick: () -> Unit) = ImageButton(c).apply {
        setImageResource(res)
        imageTintList = ColorStateList.valueOf(color(R.color.ink))
        background = ripple(shape(color(R.color.card), 24, color(R.color.line)))
        contentDescription = label
        tooltipText = label
        setOnClickListener { onClick() }
        Motion.pressable(this, 0.86f)
        layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
    }

    /** A single selectable pill. Selection shows as a fill and a tick, not colour alone. */
    fun chip(label: String, on: Boolean, onClick: () -> Unit) =
        text(if (on) "✓ $label" else label, Type.SUPPORT, if (on) R.color.on_accent else R.color.ink).apply {
            gravity = Gravity.CENTER; minHeight = dp(44); minWidth = dp(48)
            setPadding(dp(14), 0, dp(14), 0)
            background = ripple(shape(color(if (on) R.color.accent else R.color.card), 22, if (on) null else color(R.color.line)))
            isClickable = true; isFocusable = true; isSelected = on
            setOnClickListener { onClick() }
            Motion.pressable(this, 0.9f)
        }

    fun chips(options: List<String>, selected: Int, onPick: (Int) -> Unit = {}): Pair<View, () -> Int> {
        var value = selected
        val flow = FlowLayout(c)
        fun draw() {
            flow.removeAllViews()
            options.forEachIndexed { i, o ->
                flow.addView(chip(o, i == value) { value = i; draw(); onPick(i) }, ViewGroup.LayoutParams(-2, -2))
            }
        }
        draw()
        return flow to { value }
    }

    fun card() = column().apply {
        background = shape(color(R.color.card), 28, color(R.color.line))
        setPadding(dp(22), dp(20), dp(22), dp(20))
    }

    /** A card row: optional check circle, title, detail line. */
    fun item(title: String, detail: String, checked: Boolean? = null, onCheck: () -> Unit = {},
             highlight: Boolean = false, animateCheck: Boolean = false, locked: Boolean = false, onLater: (() -> Unit)? = null, onClick: () -> Unit) = row().apply {
        background = ripple(shape(color(R.color.card), 24, color(if (highlight) R.color.accent else R.color.line)))
        setPadding(dp(10), dp(15), dp(18), dp(15))
        minimumHeight = dp(76)
        if (checked != null) addView(CheckCircle(c, checked, animateCheck).apply {
            contentDescription = if (locked) "Locked: $title" else if (checked) "Completed: $title. Tap to undo" else "Mark complete: $title"
            if (locked) alpha = 0.3f
            setOnClickListener { Feedback.tap(this); if (!checked && !locked) Burst.from(this); onCheck() }
        }, lp(dp(48), dp(48))) else setPadding(dp(20), dp(15), dp(18), dp(15))
        addView(column().apply {
            addView(text(title, Type.STRONG, if (checked == true) R.color.muted else R.color.ink).apply {
                if (checked == true) paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
            })
            if (detail.isNotEmpty()) addView(text(detail, Type.LABEL, if (highlight) R.color.accent_text else R.color.muted))
        }, lp(0, -2, 1f).apply { leftMargin = dp(4) })
        isClickable = true; isFocusable = true
        setOnClickListener { onClick() }
        Motion.pressable(this, 0.975f)
        if (checked == false && !locked) Swipe.on(this, onLater) { Burst.from(this); onCheck() }
        layoutParams = lp(top = 12)
    }

    /** Empty state: a picture, what goes here, and the one action that fills it. */
    fun empty(title: String, hint: String, art: Int? = null, action: String? = null, onAction: () -> Unit = {}) = card().apply {
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dp(22), dp(30), dp(22), dp(30))
        if (art != null) addView(art(art).also { Motion.float(it) }, LinearLayout.LayoutParams(dp(176), dp(124)).apply { bottomMargin = dp(18) })
        addView(text(title, Type.SECTION).apply { gravity = Gravity.CENTER })
        addView(text(hint, Type.SUPPORT, R.color.muted).apply { gravity = Gravity.CENTER }, lp(top = 4))
        if (action != null) addView(button(action, onAction), lp(-2, -2, top = 12))
        layoutParams = lp(top = 8)
    }

    /** A themed yes/no sheet. [onYes] gets the button so it can show progress, and the sheet to close. */
    fun confirm(title: String, message: String, yes: String, onYes: (TextView, Dialog) -> Unit) = sheet(title) { sheet, d ->
        sheet.addView(text(message, Type.BODY, R.color.muted), lp(top = 10))
        lateinit var action: TextView
        action = destructive(yes) { onYes(action, d) }
        sheet.addView(action, lp(top = 18))
        sheet.addView(button("Cancel") { d.dismiss() }, lp(top = 8))
    }

    /** A number that counts from its previous value. It does nothing when the value is unchanged. */
    fun count(from: Int, to: Int, suffix: String = "", type: Type = Type.NUMBER) = text("$to$suffix", type).apply {
        contentDescription = "$to$suffix"
        if (from != to && Motion.on) {
            val label = this
            text = "$from$suffix"
            val a = ValueAnimator.ofInt(from, to).apply {
                duration = 600; interpolator = Motion.enter
                addUpdateListener { label.text = "${it.animatedValue}$suffix" }
            }
            addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) = a.start()
                override fun onViewDetachedFromWindow(v: View) = a.cancel()
            })
        }
    }

    fun input(hint: String, value: String = "", lines: Int = 1) = EditText(c).apply {
        this.hint = hint; setText(value)
        Type.BODY.apply(this)
        setTextColor(color(R.color.ink)); setHintTextColor(color(R.color.muted))
        background = shape(color(R.color.card), 16, color(R.color.line))
        setPadding(dp(16), dp(14), dp(16), dp(14))
        inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
            if (lines > 1) android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE else 0
        if (lines > 1) { minLines = lines; gravity = Gravity.TOP }
    }

    fun toggle(label: String, on: Boolean) = Switch(c).apply { text = label; Type.BODY.apply(this); isChecked = on; minHeight = dp(48) }

    /** Picker buttons; long-press clears an optional value. */
    fun dateField(label: String, start: LocalDate?, optional: Boolean, fromToday: Boolean = false): Pair<View, () -> LocalDate?> {
        var value = start
        lateinit var b: TextView
        fun show() { b.text = "$label: ${value?.let { date(it) } ?: "none"}" }
        b = button("") {
            val d = value ?: LocalDate.now()
            DatePickerDialog(c, { _, y, m, day -> value = LocalDate.of(y, m + 1, day); show() }, d.year, d.monthValue - 1, d.dayOfMonth)
                .apply { if (fromToday) datePicker.minDate = System.currentTimeMillis() - 1000 }.show()
        }
        if (optional) b.setOnLongClickListener { value = null; show(); true }
        show()
        return b to { value }
    }

    fun timeField(label: String, start: Int?, optional: Boolean, onChange: (Int?) -> Unit = {}): Pair<View, () -> Int?> {
        var value = start
        val pick = button("") {}
        val clear = tertiary("Remove time") {}
        fun show() {
            pick.text = value?.let { "$label  ${clock(it)}" } ?: "Add ${label.lowercase()}"
            clear.visibility = if (optional && value != null) View.VISIBLE else View.GONE
        }
        pick.setOnClickListener { pickTime(label, value ?: 9 * 60) { value = it; show(); onChange(it) } }
        clear.setOnClickListener { value = null; show(); onChange(null) }
        show()
        return column().apply { addView(pick, lp()); addView(clear, lp()) } to { value }
    }

    /** Bottom sheet used by every editor and chooser. */
    private val open = LinkedHashMap<String, Dialog>()

    /** Remembers a dialog under [key], and says whether one is already on screen. */
    fun showing(key: String) = open[key]?.takeIf { it.isShowing }
    fun track(key: String, d: Dialog) { open[key] = d }
    fun dismissAll() { open.values.toList().forEach { runCatching { it.dismiss() } }; open.clear() }

    fun sheet(title: String, fill: (LinearLayout, Dialog) -> Unit): Dialog {
        showing(title)?.let { return it } // a quick double tap must not stack two
        val d = Dialog(c, R.style.Sheet)
        val content = column().apply { setPadding(dp(20), dp(10), dp(20), dp(20)) }
        content.addView(View(c).apply { background = shape(color(R.color.line), 3) },
            LinearLayout.LayoutParams(dp(40), dp(5)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        content.addView(row().apply {
            addView(LogoMark(c), LinearLayout.LayoutParams(dp(40), dp(38)).apply { marginEnd = dp(12) })
            addView(text(title, Type.TITLE).apply { heading(this) }, lp(0, -2, 1f))
        }, lp(top = 16))
        val foot = column().apply { tag = "footer"; setPadding(dp(20), dp(8), dp(20), dp(14)); visibility = View.GONE }
        val scroller = ScrollView(c).apply { addView(content); isVerticalScrollBarEnabled = false }
        d.setContentView(column().apply {
            background = GradientDrawable().apply {
                setColor(color(R.color.bg))
                val r = dp(30).toFloat()
                cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            }
            addView(scroller, LinearLayout.LayoutParams(-1, -2).apply { weight = 1f })
            addView(foot, LinearLayout.LayoutParams(-1, -2))
        }, ViewGroup.LayoutParams(-1, -2))
        fill(content, d)
        track(title, d)
        d.show()
        for (i in 1 until content.childCount) Motion.rise(content.getChildAt(i), i - 1)
        d.window?.apply {
            setGravity(Gravity.BOTTOM)
            decorView.setPadding(0, 0, 0, 0)
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        return d
    }
}
