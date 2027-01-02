package app.sunslate.planner

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.LinearLayout
import android.widget.TextView
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.min

private fun View.px(v: Float) = v * resources.displayMetrics.density

/** A row of equal choices with one pill that slides to the chosen one. */
open class Sliding(c: Context, private var selected: Int, from: Int = selected) : LinearLayout(c) {
    private var position = from.toFloat()
    private val pill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c.getColor(R.color.accent) }
    private var anim: ValueAnimator? = null

    init { setWillNotDraw(false) }

    protected open fun onSelected(index: Int) = Unit

    fun select(index: Int) {
        selected = index
        anim?.cancel()
        if (Motion.on) anim = ValueAnimator.ofFloat(position, index.toFloat()).apply {
            duration = Motion.EMPHASIS; interpolator = Motion.spring
            addUpdateListener { position = it.animatedValue as Float; invalidate() }
            start()
        } else position = index.toFloat()
        onSelected(index)
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (position != selected.toFloat()) select(selected) else onSelected(selected)
    }
    override fun onDetachedFromWindow() { anim?.cancel(); super.onDetachedFromWindow() }

    override fun onDraw(canvas: Canvas) {
        if (childCount == 0) return
        val w = width.toFloat() / childCount
        val gap = px(3f)
        val r = min(w, height.toFloat()) / 2f
        canvas.drawRoundRect(position * w + gap, gap, (position + 1) * w - gap, height - gap, r, r, pill)
    }
}

/** One line that gets smaller rather than being cut off. */
class FitText(c: Context) : TextView(c) {
    var base = 0f
    override fun onMeasure(w: Int, h: Int) {
        val room = MeasureSpec.getSize(w) - px(10f)
        if (base > 0 && room > 0) {
            paint.textSize = base
            val need = paint.measureText(text.toString())
            paint.textSize = if (need > room) base * room / need else base
        }
        super.onMeasure(w, h)
    }
}

class Segmented(c: Context, labels: List<String>, selected: Int, from: Int = selected, onPick: (Int) -> Unit) : Sliding(c, selected, from) {
    init {
        background = android.graphics.drawable.GradientDrawable().apply { setColor(c.getColor(R.color.card)); cornerRadius = px(26f) }
        labels.forEachIndexed { i, label ->
            addView(FitText(c).apply {
                text = label; Type.BUTTON.apply(this); gravity = Gravity.CENTER; minHeight = px(52f).toInt()
                maxLines = 1; base = textSize
                isClickable = true; isFocusable = true
                setOnClickListener { Feedback.tap(this); select(i); onPick(i) }
            }, LayoutParams(0, -2, 1f))
        }
    }

    override fun onSelected(index: Int) {
        for (i in 0 until childCount) (getChildAt(i) as TextView).apply {
            isSelected = i == index
            setTextColor(context.getColor(if (i == index) R.color.on_accent else R.color.ink))
        }
    }
}

/** Seven days; the chosen one carries the pill. Swipe sideways for another week. */
class WeekStrip(c: Context, days: List<LocalDate>, chosen: Int, from: Int, private val hasItems: (LocalDate) -> Boolean,
                onPick: (LocalDate) -> Unit, private val onWeek: (Int) -> Unit) : Sliding(c, chosen, from) {
    private var downX = 0f

    init {
        days.forEachIndexed { i, d ->
            val has = hasItems(d)
            addView(TextView(c).apply {
                text = d.format(DateTimeFormatter.ofPattern("EEEEE")) + "\n" + d.dayOfMonth + "\n" + if (has) "•" else " "
                Type.BUTTON.apply(this); gravity = Gravity.CENTER
                setPadding(0, px(8f).toInt(), 0, px(6f).toInt())
                setTextColor(c.getColor(if (i == chosen) R.color.on_accent else if (d == LocalDate.now()) R.color.accent_text else R.color.ink))
                contentDescription = d.format(DateTimeFormatter.ofPattern("EEEE d MMMM")) + if (has) ", has items" else ""
                isSelected = i == chosen; isClickable = true; isFocusable = true
                setOnClickListener { Feedback.tap(this); onPick(d) }
            }, LayoutParams(0, -2, 1f))
        }
    }

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) downX = e.x
        val swiping = e.actionMasked == MotionEvent.ACTION_MOVE && abs(e.x - downX) > ViewConfiguration.get(context).scaledTouchSlop * 2
        if (swiping) parent.requestDisallowInterceptTouchEvent(true)
        return swiping
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_UP && abs(e.x - downX) > px(48f)) onWeek(if (e.x < downX) 1 else -1)
        return true
    }
}

/** Drag a row right to finish it, or left (where offered) to leave it for tomorrow. A tap still opens it, and the check circle still works. */
object Swipe {
    fun on(row: View, later: (() -> Unit)?, finish: () -> Unit) {
        val slop = ViewConfiguration.get(row.context).scaledTouchSlop
        var x = 0f
        var y = 0f
        var dragging = false
        row.setOnTouchListener { v, e ->
            val dx = e.rawX - x
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { x = e.rawX; y = e.rawY; dragging = false; false }
                MotionEvent.ACTION_MOVE -> {
                    val reach = if (later != null) abs(dx) else dx
                    if (!dragging && reach > slop && reach > abs(e.rawY - y) * 1.5f) {
                        dragging = true
                        v.parent.requestDisallowInterceptTouchEvent(true)
                        val cancel = MotionEvent.obtain(e).apply { action = MotionEvent.ACTION_CANCEL }
                        v.onTouchEvent(cancel)
                        cancel.recycle()
                    }
                    if (dragging) { v.translationX = if (later != null) dx else dx.coerceAtLeast(0f); v.alpha = 1f - (abs(v.translationX) / v.width).coerceAtMost(1f) * 0.6f }
                    dragging
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (!dragging) false else {
                        dragging = false
                        val far = e.actionMasked == MotionEvent.ACTION_UP && abs(v.translationX) > v.width * 0.35f
                        if (far) {
                            Feedback.tap(v)
                            if (v.translationX > 0) finish() else later?.invoke()
                        }
                        v.animate().translationX(0f).alpha(1f).setDuration(Motion.EMPHASIS).setInterpolator(Motion.spring).start()
                        true
                    }
                }
                else -> false
            }
        }
    }
}
