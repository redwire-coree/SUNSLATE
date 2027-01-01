package app.sunslate.planner

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import kotlin.math.*

private fun View.px(v: Float) = v * resources.displayMetrics.density

/**
 * The living symbol. The sun rises from behind the horizon, the slate lines draw out and three rays
 * flash. It then breathes a few times and rests, so nothing runs forever unless [looping].
 */
class LogoMark(c: Context, private val looping: Boolean = false, private val onAccent: Boolean = false,
               private val auto: Boolean = true) : View(c) {
    private var rise = if (auto || !Motion.on) 1f else 0f
    private var breath = 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val intro = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 900; interpolator = DecelerateInterpolator(1.4f)
        addUpdateListener { rise = it.animatedValue as Float; invalidate() }
    }
    private val idle = ValueAnimator.ofFloat(0f, (Math.PI * 2).toFloat()).apply {
        duration = if (looping) 1100 else 2200
        repeatCount = if (looping) ValueAnimator.INFINITE else 2
        addUpdateListener { breath = it.animatedValue as Float; invalidate() }
    }

    fun rest() { rise = 1f; invalidate() }

    fun play() {
        if (!Motion.on) return
        intro.cancel(); idle.cancel()
        if (looping) idle.start() else { intro.start(); idle.startDelay = 900; idle.start() }
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); if (auto) play() }
    override fun onDetachedFromWindow() { intro.cancel(); idle.cancel(); super.onDetachedFromWindow() }

    override fun onDraw(canvas: Canvas) {
        // The drawn part of the 108 grid: x 26..82, y 24..78.
        val s = min(width / 56f, height / 54f)
        canvas.translate(width / 2f - 54f * s, height / 2f - 51f * s)
        canvas.scale(s, s)
        val sun = context.getColor(if (onAccent) R.color.bg else R.color.accent)
        val slate = context.getColor(if (onAccent) R.color.bg else R.color.ink)
        val up = min(1f, rise * 1.25f)
        val lift = sin(breath) * 1.4f
        paint.style = Paint.Style.FILL
        paint.color = sun
        canvas.save()
        canvas.clipRect(0f, 0f, 108f, 56f)
        canvas.drawCircle(54f, 54f + 22f * (1 - up) - abs(lift), 19f, paint)
        canvas.restore()

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 6f
        paint.color = slate
        val first = ((rise - 0.15f) / 0.55f).coerceIn(0f, 1f)
        val second = ((rise - 0.4f) / 0.55f).coerceIn(0f, 1f)
        if (first > 0) canvas.drawLine(54f - 23f * first, 63f, 54f + 23f * first, 63f, paint)
        if (second > 0) canvas.drawLine(54f - 14f * second, 74f, 54f + 14f * second, 74f, paint)

        // Rays: a flash during the rise, then a soft pulse while breathing.
        val flash = if (rise < 1f) sin((((rise - 0.55f) / 0.45f).coerceIn(0f, 1f)) * Math.PI).toFloat()
            else max(0f, sin(breath)) * 0.8f
        if (flash > 0.02f) {
            paint.color = sun
            paint.strokeWidth = 4f
            paint.alpha = (255 * min(1f, flash)).toInt()
            for (deg in intArrayOf(-90, -135, -45)) {
                val a = Math.toRadians(deg.toDouble())
                val from = 24f
                val to = from + 2f + 4f * flash
                canvas.drawLine(54f + cos(a).toFloat() * from, 54f + sin(a).toFloat() * from,
                    54f + cos(a).toFloat() * to, 54f + sin(a).toFloat() * to, paint)
            }
            paint.alpha = 255
        }
    }
}

/** The "sunslate" lettering, written on stroke by stroke. */
class Wordmark(c: Context, private val delay: Long = 0, private val centered: Boolean = false,
               private val auto: Boolean = true) : View(c) {
    private var progress = if (auto || !Motion.on) 1f else 0f
    private val letters = LogoPaths.letters()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 7f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1100; startDelay = delay
        addUpdateListener { progress = it.animatedValue as Float; invalidate() }
    }
    init { contentDescription = "Sunslate" }

    fun rest() { progress = 1f; invalidate() }
    fun play() { if (Motion.on) { progress = 0f; invalidate(); anim.cancel(); anim.start() } }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); if (auto) play() }
    override fun onDetachedFromWindow() { anim.cancel(); super.onDetachedFromWindow() }

    override fun onDraw(canvas: Canvas) {
        val s = min(width / (LogoPaths.WIDTH + 4f), height / 72f)
        if (centered) canvas.translate((width - LogoPaths.WIDTH * s) / 2f, 0f)
        canvas.translate(0f, height / 2f - 43f * s)
        canvas.scale(s, s)
        paint.color = context.getColor(R.color.ink)
        letters.forEachIndexed { i, (x, path) ->
            val part = ((progress - i * 0.085f) / 0.4f).coerceIn(0f, 1f)
            if (part == 0f) return@forEachIndexed
            canvas.save()
            canvas.translate(x, 0f)
            if (part == 1f) canvas.drawPath(path, paint) else {
                val measure = PathMeasure(path, false)
                val piece = Path()
                do { measure.getSegment(0f, measure.length * part, piece, true) } while (measure.nextContour())
                canvas.drawPath(piece, paint)
            }
            canvas.restore()
        }
    }
}

/** A short brand moment over the first screen. A tap skips it. */
class Intro(c: Context) : LinearLayout(c) {
    private val mark = LogoMark(c, auto = false)
    private val word = Wordmark(c, 450, centered = true, auto = false)
    private var started = false
    private var leaving = false

    init {
        orientation = VERTICAL
        gravity = android.view.Gravity.CENTER
        setBackgroundColor(c.getColor(R.color.bg))
        addView(mark, LayoutParams(px(168f).toInt(), px(160f).toInt()))
        addView(word, LayoutParams(px(230f).toInt(), px(60f).toInt()))
        isClickable = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        setOnClickListener { leave() }
    }

    /** Called once the system splash is out of the way, so the sunrise is actually seen. */
    fun start() {
        if (started) return
        started = true
        mark.play(); word.play()
        postDelayed({ leave() }, 1800)
    }

    private fun leave() {
        if (leaving) return
        leaving = true
        animate().alpha(0f).scaleX(1.08f).scaleY(1.08f).setDuration(320).withLayer()
            .withEndAction { (parent as? FrameLayout)?.removeView(this) }.start()
    }

    // If no splash exit is reported (older Android, or a launch without one), begin anyway.
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        postDelayed({ start() }, if (android.os.Build.VERSION.SDK_INT >= 31) 1200L else 50L)
    }
}

/** The day as a sunrise: the sun climbs as things get done, over two slow waves. */
class SunSky(c: Context, private val from: Float, private val to: Float) : View(c) {
    private var level = from
    private var phase = 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val path = Path()
    private val clip = Path()
    private val climb = ValueAnimator.ofFloat(from, to).apply {
        duration = 1100; interpolator = OvershootInterpolator(0.9f)
        addUpdateListener { level = it.animatedValue as Float; invalidate() }
    }
    private val drift = ValueAnimator.ofFloat(0f, (Math.PI * 2).toFloat()).apply {
        duration = 5000; interpolator = android.view.animation.LinearInterpolator(); repeatCount = ValueAnimator.INFINITE
        addUpdateListener { phase = it.animatedValue as Float; invalidate() }
    }
    fun splash() { if (Motion.on) { climb.cancel(); climb.start() } }
    private var travel = 0.2f
    private val wind = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 22000; interpolator = android.view.animation.LinearInterpolator(); repeatCount = ValueAnimator.INFINITE
        addUpdateListener { travel = it.animatedValue as Float }
    }
    private val night = java.time.LocalTime.now().hour.let { it >= 18 || it < 6 }

    private fun air(canvas: Canvas, w: Float, h: Float) {
        paint.style = Paint.Style.FILL
        if (night) {
            paint.color = context.getColor(R.color.accent)
            for (i in 0 until 9) {
                val x = w * (0.42f + (i * 0.137f) % 0.55f)
                val y = h * (0.08f + (i * 0.219f) % 0.45f)
                val glow = 0.5f + 0.5f * sin(phase * 2 + i * 1.7f)
                paint.alpha = (60 + 170 * glow).toInt()
                val r = px(1.5f) + px(1.8f) * glow
                path.reset() // a four-point sparkle
                path.moveTo(x, y - r * 2); path.quadTo(x, y, x + r * 2, y); path.quadTo(x, y, x, y + r * 2)
                path.quadTo(x, y, x - r * 2, y); path.quadTo(x, y, x, y - r * 2)
                canvas.drawPath(path, paint)
            }
        }
        paint.color = context.getColor(R.color.card)
        for (k in 0..1) {
            val span = w + px(120f)
            val x = w * 0.5f + ((travel + k * 0.55f) % 1f) * (w * 0.5f + px(60f))
            val y = h * (0.16f + k * 0.34f)
            paint.alpha = if (night) 90 else 190
            canvas.drawRoundRect(x - px(26f), y, x + px(26f), y + px(13f), px(7f), px(7f), paint)
            canvas.drawCircle(x - px(7f), y + px(2f), px(9f), paint)
            canvas.drawCircle(x + px(9f), y + px(3f), px(7f), paint)
        }
        if (!night) {
            paint.color = context.getColor(R.color.accent_text)
            paint.style = Paint.Style.STROKE; paint.strokeWidth = px(1.6f); paint.alpha = 110
            for (k in 0..2) {
                val x = w * 0.52f + ((travel * 2 + k * 0.06f) % 1f) * (w * 0.5f + px(20f))
                val y = h * 0.22f + px(9f) * k + px(3f) * sin(phase + k)
                val flap = px(3.5f) * sin(phase * 4 + k)
                canvas.drawLine(x - px(6f), y - flap, x, y, paint)
                canvas.drawLine(x, y, x + px(6f), y - flap, paint)
            }
            paint.style = Paint.Style.FILL
        }
        paint.alpha = 255
    }
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (Motion.on) { climb.start(); drift.start(); wind.start() } else level = to
    }
    override fun onDetachedFromWindow() { climb.cancel(); drift.cancel(); wind.cancel(); super.onDetachedFromWindow() }

    // Behind a sheet or another app the sky holds still, leaving the frames to what is in front.
    override fun onWindowFocusChanged(focused: Boolean) {
        super.onWindowFocusChanged(focused)
        if (focused) { drift.resume(); wind.resume() } else { drift.pause(); wind.pause() }
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        clip.reset()
        clip.addRoundRect(0f, 0f, w, h, px(28f), px(28f), Path.Direction.CW)
        canvas.clipPath(clip)
        paint.style = Paint.Style.FILL
        paint.color = context.getColor(R.color.accent_soft)
        canvas.drawRect(0f, 0f, w, h, paint)

        air(canvas, w, h)

        val x = w - px(78f)
        val y = h - px(30f) - (h - px(92f)) * level.coerceIn(0f, 1.05f)
        val r = px(34f)
        paint.color = context.getColor(R.color.accent)
        for (k in 3 downTo 1) { // halo
            paint.alpha = 22
            canvas.drawCircle(x, y, r + px(12f) * k + px(3f) * sin(phase + k), paint)
        }
        paint.alpha = 255
        canvas.drawCircle(x, y, r, paint)
        if (to >= 1f) { // a finished day shines
            paint.strokeWidth = px(4f)
            for (k in 0 until 12) {
                val a = k * Math.PI / 6 + phase / 12
                canvas.drawLine(x + cos(a).toFloat() * (r + px(9f)), y + sin(a).toFloat() * (r + px(9f)),
                    x + cos(a).toFloat() * (r + px(17f)), y + sin(a).toFloat() * (r + px(17f)), paint)
            }
        }
        for (k in 0..1) {
            paint.color = context.getColor(if (k == 0) R.color.line else R.color.card)
            val base = h - px(if (k == 0) 34f else 18f)
            path.reset()
            path.moveTo(0f, h)
            var at = 0f
            while (at <= w + px(8f)) {
                path.lineTo(at, base + px(6f) * sin(at / w * 7f + phase * (if (k == 0) 1 else -1) + k * 2f))
                at += px(8f)
            }
            path.lineTo(w, h)
            path.close()
            canvas.drawPath(path, paint)
        }
    }
}

/** A burst of little suns and dots from whatever was just completed. */
class Burst(c: Context, private val cx: Float, private val cy: Float) : View(c) {
    private var t = 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 800; interpolator = DecelerateInterpolator(1.6f)
        addUpdateListener {
            t = it.animatedValue as Float
            invalidate()
            if (t >= 1f) post { (parent as? android.view.ViewGroup)?.removeView(this@Burst) }
        }
    }
    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); anim.start() }
    override fun onDetachedFromWindow() { anim.cancel(); super.onDetachedFromWindow() }
    override fun onDraw(canvas: Canvas) {
        val colors = intArrayOf(context.getColor(R.color.accent), context.getColor(R.color.accent_text), context.getColor(R.color.muted))
        for (i in 0 until 18) {
            val a = i * Math.PI * 2 / 18 + (i % 3) * 0.12
            val reach = px(34f + (i % 4) * 17f) * t
            val x = cx + cos(a).toFloat() * reach
            val y = cy + sin(a).toFloat() * reach + px(46f) * t * t // gravity
            val r = px(3f + i % 3 * 1.6f) * (1 - t * 0.6f)
            paint.color = colors[i % 3]
            paint.alpha = (255 * (1 - t * t)).toInt()
            if (i % 3 == 0) canvas.drawArc(x - r * 1.5f, y - r * 1.5f, x + r * 1.5f, y + r * 1.5f, 180f, 180f, true, paint)
            else canvas.drawCircle(x, y, r, paint)
        }
    }

    companion object {
        fun from(v: View) {
            if (!Motion.on) return
            val root = v.rootView as? android.view.ViewGroup ?: return
            val at = IntArray(2)
            v.getLocationInWindow(at)
            root.addView(Burst(v.context, at[0] + v.width / 2f, at[1] + v.height / 2f), android.view.ViewGroup.LayoutParams(-1, -1))
            val d = v.resources.displayMetrics.density
            val sun = LogoMark(v.context)
            sun.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            val size = (56 * d).toInt()
            root.addView(sun, android.view.ViewGroup.LayoutParams(size, size))
            sun.x = at[0] + v.width / 2f - size / 2f
            sun.y = at[1] - size / 2f
            sun.scaleX = 0.4f; sun.scaleY = 0.4f
            sun.animate().y(sun.y - 80 * d).scaleX(1.3f).scaleY(1.3f).setDuration(650).setInterpolator(Motion.spring)
                .withEndAction { sun.animate().alpha(0f).translationYBy(-20 * d).setDuration(250).withEndAction { root.removeView(sun) }.start() }.start()
        }
    }
}
