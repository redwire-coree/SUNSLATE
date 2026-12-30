package app.sunslate.planner

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import kotlin.math.*

/** A round clock you drag: hours first, then minutes. The hand swings to each choice. */
class ClockDial(c: Context, start: Int, private val onChange: (Int) -> Unit, private val onHourDone: () -> Unit) : View(c) {
    var minutes = start
        private set
    var pickingMinutes = false
        private set
    private var angle = target()
    private var anim: ValueAnimator? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; textAlign = Paint.Align.CENTER }
    private val sun = c.getDrawable(R.drawable.ic_symbol)!!

    init { isFocusable = true; describe() }

    private fun px(v: Float) = v * resources.displayMetrics.density
    private fun target() = if (pickingMinutes) (minutes % 60) * 6f else (minutes / 60 % 12) * 30f
    private fun describe() {
        contentDescription = (if (pickingMinutes) "Minutes dial" else "Hours dial") + ", " + app.sunslate.planner.core.Planner.clock(minutes, false)
    }

    fun show(value: Int, minuteRing: Boolean) {
        minutes = value
        pickingMinutes = minuteRing
        describe()
        val from = angle
        // Turn the short way round.
        val to = from + ((target() - from) % 360 + 540) % 360 - 180
        anim?.cancel()
        if (Motion.on) anim = ValueAnimator.ofFloat(from, to).apply {
            duration = Motion.EMPHASIS; interpolator = Motion.spring
            addUpdateListener { angle = it.animatedValue as Float; invalidate() }
            start()
        } else angle = to
        invalidate()
    }

    override fun onDetachedFromWindow() { anim?.cancel(); super.onDetachedFromWindow() }

    override fun onMeasure(w: Int, h: Int) {
        val size = min(MeasureSpec.getSize(w), px(300f).toInt())
        setMeasuredDimension(MeasureSpec.getSize(w), size)
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = min(cx, cy) - px(2f)
        paint.style = Paint.Style.FILL
        paint.color = context.getColor(R.color.card)
        canvas.drawCircle(cx, cy, r, paint)
        val ring = r - px(30f)
        val a = Math.toRadians(angle - 90.0)
        val hx = cx + cos(a).toFloat() * ring
        val hy = cy + sin(a).toFloat() * ring
        paint.color = context.getColor(R.color.accent)
        paint.strokeWidth = px(4f)
        canvas.drawLine(cx, cy, hx, hy, paint)
        canvas.drawCircle(hx, hy, px(23f), paint)
        paint.textSize = px(17f)
        paint.typeface = resources.getFont(R.font.ui_medium)
        val chosen = if (pickingMinutes) minutes % 60 else (minutes / 60 % 12).let { if (it == 0) 12 else it }
        for (i in 0 until 12) {
            val value = if (pickingMinutes) i * 5 else if (i == 0) 12 else i
            val at = Math.toRadians(i * 30 - 90.0)
            paint.color = context.getColor(if (value == chosen) R.color.on_accent else R.color.ink)
            canvas.drawText(if (pickingMinutes) "%02d".format(value) else "$value", cx + cos(at).toFloat() * ring,
                cy + sin(at).toFloat() * ring - (paint.ascent() + paint.descent()) / 2, paint)
        }
        paint.color = context.getColor(R.color.card)
        canvas.drawCircle(cx, cy, px(27f), paint)
        sun.setBounds((cx - px(30f)).toInt(), (cy - px(30f)).toInt(), (cx + px(30f)).toInt(), (cy + px(30f)).toInt())
        sun.draw(canvas)
    }

    private fun set(value: Int) {
        if (value == minutes) return
        Feedback.tap(this)
        show(value, pickingMinutes)
        onChange(value)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) parent.requestDisallowInterceptTouchEvent(true)
        val degrees = (Math.toDegrees(atan2(e.y - height / 2f, e.x - width / 2f).toDouble()) + 450) % 360
        val pm = minutes / 60 >= 12
        set(if (pickingMinutes) minutes / 60 * 60 + (degrees / 6).roundToInt() % 60
            else ((degrees / 30).roundToInt() % 12 + if (pm) 12 else 0) * 60 + minutes % 60)
        if (e.actionMasked == MotionEvent.ACTION_UP && !pickingMinutes) onHourDone()
        return true
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
    }

    override fun performAccessibilityAction(action: Int, args: Bundle?): Boolean {
        val step = if (pickingMinutes) 5 else 60
        val by = when (action) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> step
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> -step
            else -> return super.performAccessibilityAction(action, args)
        }
        set((minutes + by + 1440) % 1440)
        return true
    }
}

fun Ui.pickTime(title: String, start: Int, onPick: (Int) -> Unit) {
    sheet(title) { sheet, d ->
        val time = text("", Type.DISPLAY).apply { gravity = Gravity.CENTER }
        lateinit var dial: ClockDial
        lateinit var mode: Segmented
        fun show() { time.text = clock(dial.minutes) }
        dial = ClockDial(c, start, { show() }) { dial.postDelayed({ mode.select(1); dial.show(dial.minutes, true) }, 180) }
        mode = Segmented(c, listOf("Hour", "Minute"), 0) { dial.show(dial.minutes, it == 1) }
        val half = Segmented(c, listOf("AM", "PM"), if (start >= 720) 1 else 0) {
            dial.show(dial.minutes % 720 + it * 720, dial.pickingMinutes); show()
        }
        show()
        sheet.addView(time, lp(top = 8))
        sheet.addView(mode, lp(top = 8))
        sheet.addView(dial, lp(top = 14))
        sheet.addView(half, lp(top = 14))
        sheet.addView(primary("Set time") { onPick(dial.minutes); d.dismiss() }, lp(top = 16))
    }
}
