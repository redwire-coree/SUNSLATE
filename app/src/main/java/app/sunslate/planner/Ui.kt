package app.sunslate.planner

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import app.sunslate.planner.core.Planner
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Design tokens and the few components every screen is built from. */
class Ui(val c: Context) {
    fun dp(v: Int) = (v * c.resources.displayMetrics.density).toInt()
    fun color(id: Int) = c.getColor(id)
    val h24 get() = android.text.format.DateFormat.is24HourFormat(c)
    fun clock(m: Int) = Planner.clock(m, h24)
    fun date(d: LocalDate): String = d.format(DateTimeFormatter.ofPattern("EEE, d MMM"))

    fun shape(fill: Int, radius: Int = 18, stroke: Int? = null) = GradientDrawable().apply {
        setColor(fill); cornerRadius = dp(radius).toFloat(); stroke?.let { setStroke(dp(1), it) }
    }
    private fun ripple(bg: GradientDrawable) =
        RippleDrawable(ColorStateList.valueOf(color(R.color.line)), bg, bg)

    fun column() = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
    fun row() = LinearLayout(c).apply { gravity = Gravity.CENTER_VERTICAL }
    fun lp(w: Int = -1, h: Int = -2, weight: Float = 0f, top: Int = 0) =
        LinearLayout.LayoutParams(w, h, weight).apply { topMargin = dp(top) }

    fun text(s: String, size: Float = 15f, color: Int = R.color.ink, bold: Boolean = false) = TextView(c).apply {
        text = s; textSize = size; setTextColor(color(color))
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private fun heading(v: View) { if (android.os.Build.VERSION.SDK_INT >= 28) v.isAccessibilityHeading = true }
    fun title(s: String) = text(s, 26f, bold = true).apply { heading(this) }
    fun section(s: String) = text(s, 13f, R.color.muted, true).apply {
        setPadding(dp(4), dp(20), 0, dp(4)); heading(this)
    }
    fun empty(s: String) = text(s, 14f, R.color.muted).apply { setPadding(dp(4), dp(8), dp(4), dp(8)) }

    fun button(label: String, primary: Boolean = false, onClick: () -> Unit) =
        text(label, 14f, if (primary) R.color.on_accent else R.color.accent_text, true).apply {
            gravity = Gravity.CENTER; minHeight = dp(48); minWidth = dp(48)
            setPadding(dp(14), 0, dp(14), 0)
            background = ripple(shape(color(if (primary) R.color.accent else R.color.card), 14,
                if (primary) null else color(R.color.line)))
            isClickable = true; isFocusable = true
            setOnClickListener { onClick() }
        }

    /** A card row: optional check circle, title, detail line. */
    fun item(title: String, detail: String, checked: Boolean? = null, onCheck: () -> Unit = {},
             highlight: Boolean = false, onClick: () -> Unit) = row().apply {
        background = ripple(shape(color(R.color.card), 16, color(if (highlight) R.color.accent else R.color.line)))
        setPadding(dp(8), dp(8), dp(14), dp(8))
        minimumHeight = dp(60)
        if (checked != null) addView(text(if (checked) "●" else "○", 26f, R.color.accent_text).apply {
            gravity = Gravity.CENTER
            contentDescription = if (checked) "Completed: $title. Undo" else "Mark complete: $title"
            setOnClickListener { performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY); onCheck() }
        }, lp(dp(48), dp(48))) else setPadding(dp(16), dp(8), dp(14), dp(8))
        addView(column().apply {
            addView(text(title, 16f, if (checked == true) R.color.muted else R.color.ink).apply {
                if (checked == true) paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
            })
            if (detail.isNotEmpty()) addView(text(detail, 12f, R.color.muted))
        }, lp(0, -2, 1f).apply { leftMargin = dp(4) })
        isClickable = true; isFocusable = true
        setOnClickListener { onClick() }
        layoutParams = lp(top = 8)
    }

    fun input(hint: String, value: String = "", lines: Int = 1) = EditText(c).apply {
        this.hint = hint; setText(value)
        inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
            if (lines > 1) android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE else 0
        if (lines > 1) { minLines = lines; gravity = Gravity.TOP }
    }

    fun spinner(options: List<String>, selected: Int) = Spinner(c).apply {
        adapter = ArrayAdapter(c, android.R.layout.simple_spinner_dropdown_item, options)
        setSelection(selected); minimumHeight = dp(48)
    }

    fun check(label: String, on: Boolean) = CheckBox(c).apply { text = label; isChecked = on; minHeight = dp(48) }

    /** Picker buttons; long-press clears an optional value. */
    fun dateField(label: String, start: LocalDate?, optional: Boolean): Pair<View, () -> LocalDate?> {
        var value = start
        lateinit var b: TextView
        fun show() { b.text = "$label: ${value?.let { date(it) } ?: "none"}" }
        b = button("") {
            val d = value ?: LocalDate.now()
            DatePickerDialog(c, { _, y, m, day -> value = LocalDate.of(y, m + 1, day); show() }, d.year, d.monthValue - 1, d.dayOfMonth).show()
        }
        if (optional) b.setOnLongClickListener { value = null; show(); true }
        show()
        return b to { value }
    }

    fun timeField(label: String, start: Int?, optional: Boolean): Pair<View, () -> Int?> {
        var value = start
        lateinit var b: TextView
        fun show() { b.text = "$label: ${value?.let { clock(it) } ?: "none"}" }
        b = button("") {
            val m = value ?: 9 * 60
            TimePickerDialog(c, { _, h, min -> value = h * 60 + min; show() }, m / 60, m % 60, h24).show()
        }
        if (optional) b.setOnLongClickListener { value = null; show(); true }
        show()
        return b to { value }
    }

    fun form(vararg views: View): ScrollView = ScrollView(c).apply {
        addView(column().apply {
            setPadding(dp(20), dp(8), dp(20), dp(8))
            views.forEach { addView(it, lp(top = 8)) }
        }, ViewGroup.LayoutParams(-1, -2))
    }
}

/** Day progress ring; animation honours the system animator scale. */
class Ring(context: Context, private val done: Int, private val total: Int, private val track: Int, private val fill: Int) : View(context) {
    private var shown = 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val anim = android.animation.ValueAnimator.ofFloat(0f, if (total == 0) 0f else done / total.toFloat()).apply {
        duration = 450; addUpdateListener { shown = it.animatedValue as Float; invalidate() }
    }
    init { contentDescription = "$done of $total done today" }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); anim.start() }
    override fun onDetachedFromWindow() { anim.cancel(); super.onDetachedFromWindow() }
    override fun onDraw(canvas: Canvas) {
        val w = resources.displayMetrics.density * 9
        paint.strokeWidth = w
        paint.color = track
        canvas.drawArc(w, w, width - w, height - w, 0f, 360f, false, paint)
        paint.color = fill
        if (shown > 0) canvas.drawArc(w, w, width - w, height - w, -90f, 360f * shown, false, paint)
    }
}
