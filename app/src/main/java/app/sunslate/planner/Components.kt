package app.sunslate.planner

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.ViewGroup
import android.view.MotionEvent
import android.view.View
import android.widget.*
import kotlin.math.*

private fun View.px(v: Float) = v * resources.displayMetrics.density

/**
 * Bottom navigation with a liquid active pill, a native take on the "Gooey Nav" idea.
 * The leading edge of the pill moves first and the trailing edge follows, joined by a pinched neck.
 * Each destination is a real focusable view, so keyboard and screen readers work as usual.
 */
class GooNav(c: Context, items: List<Pair<String, Int>>, private val onPick: (Int) -> Unit) : FrameLayout(c) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c.getColor(R.color.accent) }
    private val path = Path()
    private val row = LinearLayout(c)
    private val icons = mutableListOf<ImageView>()
    private val labels = mutableListOf<TextView>()
    private var selected = -1
    private var lead = 0f
    private var trail = 0f
    private var burst = 1f
    private val running = mutableListOf<ValueAnimator>()

    init {
        setWillNotDraw(false)
        setBackgroundColor(c.getColor(R.color.card))
        items.forEachIndexed { i, (name, icon) ->
            val image = ImageView(c).apply { setImageResource(icon) }
            val label = TextView(c).apply {
                text = name; Type.LABEL.apply(this); gravity = Gravity.CENTER; maxLines = 1
                val scale = resources.configuration.fontScale
                if (scale > 1.25f) setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, Type.LABEL.size * 1.25f)
            }
            icons += image; labels += label
            row.addView(LinearLayout(c).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                minimumHeight = px(68f).toInt()
                isClickable = true; isFocusable = true
                contentDescription = name
                addView(image, px(24f).toInt(), px(24f).toInt())
                addView(label)
                setOnClickListener { Feedback.tap(this); onPick(i) }
                setOnFocusChangeListener { v, has -> v.alpha = if (has) 0.7f else 1f }
            }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        addView(row, LayoutParams(-1, -2))
        tint()
    }

    /** Pass -1 on screens that are not one of the destinations. */
    fun select(index: Int, animate: Boolean) {
        if (index == selected) return
        val from = selected
        selected = index
        running.forEach { it.cancel() }
        running.clear()
        for (i in 0 until row.childCount) row.getChildAt(i).isSelected = i == index
        if (index < 0 || from < 0 || !animate || !Motion.on) {
            lead = index.toFloat(); trail = lead; burst = 1f
            tint(); invalidate(); return
        }
        fun run(start: Float, end: Float, time: Long, delay: Long, set: (Float) -> Unit) {
            running += ValueAnimator.ofFloat(start, end).apply {
                duration = time; startDelay = delay; interpolator = Motion.glide
                addUpdateListener { set(it.animatedValue as Float); tint(); invalidate() }
                start()
            }
        }
        burst = 0f
        icons[index].let { icon ->
            icon.scaleX = 0.6f; icon.scaleY = 0.6f; icon.translationY = px(5f)
            icon.animate().scaleX(1f).scaleY(1f).translationY(0f).setStartDelay(90).setDuration(420).setInterpolator(Motion.spring).start()
        }
        run(lead, index.toFloat(), Motion.BASE, 0) { lead = it }
        run(trail, index.toFloat(), Motion.EMPHASIS, 50) { trail = it }
        run(0f, 1f, 460, 120) { burst = it }
    }

    private fun tail() = trail.coerceIn(lead - 1f, lead + 1f)

    private fun tint() {
        val muted = context.getColor(R.color.muted)
        val active = context.getColor(R.color.on_accent)
        val low = min(lead, tail())
        val high = max(lead, tail())
        icons.indices.forEach { i ->
            val cover = if (selected < 0) 0f else (1f - max(0f, max(low - i, i - high)) * 1.6f).coerceIn(0f, 1f)
            val color = android.animation.ArgbEvaluator().evaluate(cover, muted, active) as Int
            icons[i].imageTintList = ColorStateList.valueOf(color)
            labels[i].setTextColor(color)
        }
    }

    override fun onDraw(canvas: Canvas) {
        if (selected < 0 || icons.isEmpty()) return
        val slot = width / icons.size.toFloat()
        val w = min(slot - px(10f), px(86f))
        val h = height - px(14f)
        val top = px(7f)
        fun center(p: Float) = slot * (p + 0.5f)
        val a = center(min(lead, tail()))
        val b = center(max(lead, tail()))
        val stretch = min(1f, abs(lead - tail()))
        val shrink = px(9f) * stretch
        val radius = h / 2
        fun blob(x: Float, inset: Float) =
            canvas.drawRoundRect(x - w / 2 + inset, top + inset / 2, x + w / 2 - inset, top + h - inset / 2, radius, radius, paint)
        blob(center(lead), 0f)
        blob(center(tail()), shrink)
        if (stretch > 0.01f) {
            val mid = (a + b) / 2
            val pinch = h * 0.55f * stretch
            path.reset()
            path.moveTo(a, top + shrink / 2)
            path.quadTo(mid, top + pinch, b, top + shrink / 2)
            path.lineTo(b, top + h - shrink / 2)
            path.quadTo(mid, top + h - pinch, a, top + h - shrink / 2)
            path.close()
            canvas.drawPath(path, paint)
        }
        if (burst > 0f && burst < 1f) { // droplets that split from the pill and fade
            paint.alpha = (255 * (1 - burst)).toInt()
            val cx = center(selected.toFloat())
            for (k in 0 until 6) {
                val angle = Math.PI / 3 * k + 0.5
                canvas.drawCircle(cx + cos(angle).toFloat() * (w / 2 + px(10f) * burst),
                    top + h / 2 + sin(angle).toFloat() * (h / 2 + px(5f) * burst), px(4f) * (1 - burst), paint)
            }
            paint.alpha = 255
        }
    }

    override fun onDetachedFromWindow() { running.forEach { it.cancel() }; super.onDetachedFromWindow() }
}

/** Round completion control; the tick draws itself only when it has just been checked. */
class CheckCircle(c: Context, private val checked: Boolean, animate: Boolean) : View(c) {
    private var progress = if (checked) 1f else 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val anim = if (checked && animate && Motion.on) ValueAnimator.ofFloat(0f, 1f).apply {
        duration = Motion.EMPHASIS; interpolator = Motion.enter
        addUpdateListener { progress = it.animatedValue as Float; invalidate() }
    } else null

    init { isClickable = true; isFocusable = true; anim?.let { progress = 0f } }
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        anim?.let { it.start(); scaleX = 0.5f; scaleY = 0.5f; animate().scaleX(1f).scaleY(1f).setDuration(460).setInterpolator(Motion.spring).start() }
    }
    override fun onDetachedFromWindow() { anim?.cancel(); super.onDetachedFromWindow() }
    override fun getAccessibilityClassName(): CharSequence = "android.widget.CheckBox"
    override fun onDraw(canvas: Canvas) {
        val x = width / 2f
        val y = height / 2f
        val r = px(12f)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = px(2f)
        paint.color = context.getColor(if (checked) R.color.accent else R.color.muted)
        canvas.drawCircle(x, y, r, paint)
        if (!checked) return
        paint.style = Paint.Style.FILL
        canvas.drawCircle(x, y, r * min(1f, progress * 1.5f), paint)
        paint.style = Paint.Style.STROKE
        paint.color = context.getColor(R.color.on_accent)
        paint.strokeWidth = px(2.5f)
        val tick = Path().apply { moveTo(x - px(5f), y); lineTo(x - px(1.5f), y + px(3.5f)); lineTo(x + px(5.5f), y - px(4f)) }
        val part = Path()
        PathMeasure(tick, false).let { it.getSegment(0f, it.length * progress, part, true) }
        canvas.drawPath(part, paint)
    }
}

/** Day progress ring; animates from its previous value. */
class Ring(c: Context, private val from: Float, private val to: Float) : View(c) {
    private var shown = from
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val anim = ValueAnimator.ofFloat(from, to).apply {
        duration = if (Motion.on) 600 else 0; interpolator = Motion.enter
        addUpdateListener { shown = it.animatedValue as Float; invalidate() }
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); anim.start() }
    override fun onDetachedFromWindow() { anim.cancel(); super.onDetachedFromWindow() }
    override fun onDraw(canvas: Canvas) {
        val w = px(10f)
        paint.strokeWidth = w
        paint.color = context.getColor(R.color.line)
        canvas.drawArc(w, w, width - w, height - w, 0f, 360f, false, paint)
        paint.color = context.getColor(R.color.accent)
        if (shown > 0) canvas.drawArc(w, w, width - w, height - w, -90f, 360f * shown, false, paint)
    }
}

/** Orange waves for brand moments. They move for a few seconds and then rest. */
class Waves(c: Context) : View(c) {
    private var phase = 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val anim = ValueAnimator.ofFloat(0f, (Math.PI * 2).toFloat()).apply {
        duration = 5000
        addUpdateListener { phase = it.animatedValue as Float; invalidate() }
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); if (Motion.on) anim.start() }
    override fun onDetachedFromWindow() { anim.cancel(); super.onDetachedFromWindow() }
    override fun onDraw(canvas: Canvas) {
        val base = context.getColor(R.color.accent)
        for (k in 0 until 3) {
            paint.color = base
            paint.alpha = intArrayOf(60, 100, 255)[k]
            val level = height * (0.38f + 0.18f * k)
            val amp = height * 0.09f
            path.reset()
            path.moveTo(0f, height.toFloat())
            var x = 0f
            while (x <= width + px(8f)) {
                path.lineTo(x, level + amp * sin(x / width * 5.2f + phase * (if (k == 1) -1 else 1) + k * 2f))
                x += px(8f)
            }
            path.lineTo(width.toFloat(), height.toFloat())
            path.close()
            canvas.drawPath(path, paint)
        }
    }
}

/** Primary call to action: a highlight travels round the border once, and again when pressed. */
class SpecularButton(c: Context, label: String) : TextView(c) {
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = px(1.5f) }
    private var sweep = 1f
    private val slide = android.graphics.Matrix()
    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 900; interpolator = Motion.glide
        addUpdateListener { sweep = it.animatedValue as Float; invalidate() }
    }

    init {
        text = label
        Type.BUTTON.apply(this)
        setTextColor(c.getColor(R.color.on_accent))
        gravity = Gravity.CENTER
        minHeight = px(52f).toInt()
        setPadding(px(20f).toInt(), 0, px(20f).toInt(), 0)
        background = GradientDrawable().apply { setColor(c.getColor(R.color.accent)); cornerRadius = px(26f) }
        isClickable = true; isFocusable = true
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); if (Motion.on) anim.start() }
    override fun onDetachedFromWindow() { anim.cancel(); super.onDetachedFromWindow() }
    override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) { super.onSizeChanged(w, h, oldW, oldH); edge.shader = null }
    override fun setEnabled(enabled: Boolean) { super.setEnabled(enabled); alpha = if (enabled) 1f else 0.45f }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!isEnabled) return super.onTouchEvent(e)
        if (e.actionMasked == MotionEvent.ACTION_DOWN) { alpha = 0.85f; if (Motion.on) anim.start() }
        if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) alpha = 1f
        return super.onTouchEvent(e)
    }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        // One gradient per size, slid along; making a new one every frame caused needless clean-up pauses.
        val shine = edge.shader ?: LinearGradient(0f, 0f, width.toFloat(), height.toFloat(),
            intArrayOf(0x33FFFFFF, 0xF2FFFFFF.toInt(), 0x33FFFFFF), null, Shader.TileMode.CLAMP).also { edge.shader = it }
        slide.setTranslate(-width + 3 * width * sweep, 0f)
        shine.setLocalMatrix(slide)
        val i = edge.strokeWidth
        canvas.drawRoundRect(i, i, width - i, height - i, height / 2f, height / 2f, edge)
    }
}

/** Lays children out in rows and wraps to the next one, so choices are never cut off. */
class FlowLayout(c: Context) : ViewGroup(c) {
    private val gap = px(8f).toInt()

    private fun arrange(width: Int, place: (View, Int, Int) -> Unit): Int {
        var x = 0
        var y = 0
        var line = 0
        for (i in 0 until childCount) {
            val v = getChildAt(i)
            if (x > 0 && x + v.measuredWidth > width) { x = 0; y += line + gap; line = 0 }
            place(v, x, y)
            x += v.measuredWidth + gap
            line = max(line, v.measuredHeight)
        }
        return y + line
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val width = MeasureSpec.getSize(widthSpec)
        for (i in 0 until childCount) measureChild(getChildAt(i), MeasureSpec.makeMeasureSpec(width, MeasureSpec.AT_MOST),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        setMeasuredDimension(width, arrange(width) { _, _, _ -> })
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
        arrange(r - l) { v, x, y ->
            val left = if (rtl) r - l - x - v.measuredWidth else x
            v.layout(left, y, left + v.measuredWidth, y + v.measuredHeight)
        }
    }
}
