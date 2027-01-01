package app.sunslate.planner

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import kotlin.math.cos
import kotlin.math.sin

private fun View.px(v: Float) = v * resources.displayMetrics.density

/** A ring that sweeps round to its value, a small sun riding its tip, a figure in the middle. */
class SunRing(c: Context, private var value: Float, private var label: String, private val onAccent: Boolean = false,
              private val animate: Boolean = true) : View(c) {
    private var at = if (animate && Motion.on) 0f else value
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; textAlign = Paint.Align.CENTER }
    private val anim = ValueAnimator.ofFloat(0f, value).apply {
        duration = 1000; startDelay = 180; interpolator = Motion.enter
        addUpdateListener { at = it.animatedValue as Float; invalidate() }
    }
    var textSize = 13f
    init { contentDescription = label }
    fun update(v: Float, l: String) { anim.cancel(); value = v; at = v; label = l; contentDescription = l; invalidate() }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); if (at != value) anim.start() }
    override fun onDetachedFromWindow() { anim.cancel(); super.onDetachedFromWindow() }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = minOf(cx, cy) - px(7f)
        paint.style = Paint.Style.STROKE; paint.strokeWidth = px(5f)
        paint.color = context.getColor(if (onAccent) R.color.on_accent else R.color.line)
        paint.alpha = if (onAccent) 50 else 255
        canvas.drawCircle(cx, cy, r, paint)
        paint.alpha = 255
        paint.color = context.getColor(if (onAccent) R.color.on_accent else R.color.accent)
        val sweep = 360f * at.coerceIn(0f, 1f)
        canvas.drawArc(cx - r, cy - r, cx + r, cy + r, -90f, sweep, false, paint)
        paint.style = Paint.Style.FILL
        val a = Math.toRadians(sweep - 90.0)
        canvas.drawCircle(cx + cos(a).toFloat() * r, cy + sin(a).toFloat() * r, px(6f), paint)
        paint.color = context.getColor(if (onAccent) R.color.on_accent else R.color.ink)
        paint.textSize = px(textSize); paint.typeface = Type.face(context, R.font.ui_semibold)
        canvas.drawText(label, cx, cy - (paint.ascent() + paint.descent()) / 2, paint)
    }
}

/** Two soft rings that ripple out from the add button, then rest. */
class Halo(c: Context) : View(c) {
    private var t = 1f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1500; repeatCount = 2; startDelay = 500
        addUpdateListener { t = it.animatedValue as Float; invalidate() }
    }
    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
    fun pulse() { if (Motion.on) { anim.cancel(); anim.start() } }
    override fun onDetachedFromWindow() { anim.cancel(); super.onDetachedFromWindow() }
    override fun onDraw(canvas: Canvas) {
        if (t >= 1f) return
        paint.color = context.getColor(R.color.accent)
        for (k in 0..1) {
            val p = (t + k * 0.35f) % 1f
            paint.alpha = (80 * (1 - p)).toInt()
            canvas.drawCircle(width / 2f, height / 2f, px(30f) + px(18f) * p, paint)
        }
    }
}

/** The signature at the end of a screen. It draws itself the first time it is scrolled into view. */
class Signature(c: Context, line: String) : LinearLayout(c) {
    private val mark = LogoMark(c, auto = false)
    private val word = Wordmark(c, 250, centered = true, auto = false)
    private var played = false

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        addView(mark, LayoutParams(px(52f).toInt(), px(48f).toInt()))
        addView(word, LayoutParams(px(104f).toInt(), px(24f).toInt()))
        addView(android.widget.TextView(c).apply {
            text = line; Type.LABEL.apply(this); gravity = Gravity.CENTER; setTextColor(c.getColor(R.color.muted))
        }, LayoutParams(-1, -2).apply { topMargin = px(8f).toInt() })
        isClickable = true
        contentDescription = line
        setOnClickListener { mark.play(); word.play() }
        Motion.pressable(this)
    }

    fun appear(already: Boolean = false) {
        if (played) return
        if (already || !Motion.on) { played = true; mark.rest(); word.rest(); return }
        if (getGlobalVisibleRect(Rect())) { played = true; mark.play(); word.play() }
    }
}

/** Seven bars that grow up from the ground; today's is the bright one. */
class WeekBars(c: android.content.Context, private val counts: List<Int>, private val names: List<String>) : android.view.View(c) {
    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textAlign = android.graphics.Paint.Align.CENTER }
    private var grown = if (Motion.on) 0f else 1f
    private val anim = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 700; startDelay = 150; interpolator = Motion.spring
        addUpdateListener { grown = it.animatedValue as Float; invalidate() }
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); if (Motion.on) anim.start() }
    override fun onDetachedFromWindow() { anim.cancel(); super.onDetachedFromWindow() }

    override fun onDraw(canvas: android.graphics.Canvas) {
        val d = resources.displayMetrics.density
        val slot = width / counts.size.toFloat()
        val floor = height - 20 * d
        val most = maxOf(1, counts.maxOrNull() ?: 1)
        paint.typeface = resources.getFont(R.font.ui_medium)
        paint.textSize = 12 * resources.displayMetrics.scaledDensity
        counts.forEachIndexed { i, n ->
            val x = slot * (i + 0.5f)
            val tall = if (n == 0) 6 * d else (14 * d + (floor - 30 * d) * n / most) * grown
            paint.color = context.getColor(if (n == 0) R.color.line else if (i == counts.lastIndex) R.color.accent else R.color.ray_waiting)
            canvas.drawRoundRect(x - 10 * d, floor - tall, x + 10 * d, floor, 8 * d, 8 * d, paint)
            paint.color = context.getColor(R.color.muted)
            canvas.drawText(names[i], x, height - 3 * d, paint)
            if (n > 0) { paint.color = context.getColor(R.color.ink); canvas.drawText("$n", x, floor - tall - 4 * d, paint) }
        }
    }
}
