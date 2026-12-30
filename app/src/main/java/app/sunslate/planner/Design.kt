package app.sunslate.planner

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Typeface
import android.view.View
import android.view.animation.PathInterpolator
import android.widget.TextView

/** Motion tokens. All motion is skipped when the system "remove animations" setting is on. */
object Motion {
    const val QUICK = 140L
    const val BASE = 240L
    const val EMPHASIS = 380L
    const val STAGGER = 30L
    val enter = PathInterpolator(0.2f, 0.8f, 0.2f, 1f)
    val glide = PathInterpolator(0.4f, 0f, 0.2f, 1f)
    val on: Boolean get() = ValueAnimator.areAnimatorsEnabled()

    val spring = android.view.animation.OvershootInterpolator(1.4f)

    /** Items float up and settle with a little spring. Never blocks input. */
    fun rise(v: View, index: Int = 0) {
        if (!on) return
        v.alpha = 0.4f
        v.translationY = 20f * v.resources.displayMetrics.density
        v.scaleX = 0.96f; v.scaleY = 0.96f
        v.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f).setStartDelay(index.coerceAtMost(8) * STAGGER)
            .setDuration(EMPHASIS + 40).setInterpolator(spring).start()
    }

    /** Sinks under the finger and springs back. */
    fun pressable(v: View, down: Float = 0.95f) {
        if (!on) return
        fun to(scale: Float, time: Long, curve: android.animation.TimeInterpolator) = android.animation.ObjectAnimator.ofPropertyValuesHolder(v,
            android.animation.PropertyValuesHolder.ofFloat(View.SCALE_X, scale),
            android.animation.PropertyValuesHolder.ofFloat(View.SCALE_Y, scale)).apply { duration = time; interpolator = curve }
        v.stateListAnimator = android.animation.StateListAnimator().apply {
            addState(intArrayOf(android.R.attr.state_pressed), to(down, 110, glide))
            addState(intArrayOf(), to(1f, 320, android.view.animation.OvershootInterpolator(3f)))
        }
    }

    /** A gentle float, a few times, then rest. */
    fun float(v: View) {
        v.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            var anim: android.animation.ObjectAnimator? = null
            override fun onViewAttachedToWindow(view: View) {
                if (!on) return
                anim = android.animation.ObjectAnimator.ofFloat(view, View.TRANSLATION_Y, 0f, -7f * view.resources.displayMetrics.density).apply {
                    duration = 1300; repeatCount = 5; repeatMode = ValueAnimator.REVERSE; interpolator = glide; start()
                }
            }
            override fun onViewDetachedFromWindow(view: View) { anim?.cancel() }
        })
    }
}

/** Type scale: Cabinet Grotesk for display roles, Switzer for everything people read or tap. */
enum class Type(val size: Float, val font: Int, val tracking: Float = 0f) {
    DISPLAY(27f, R.font.display_medium),
    TITLE(21f, R.font.display_medium),
    SECTION(15f, R.font.ui_medium, 0.01f),
    NUMBER(24f, R.font.display_medium),
    BODY(14f, R.font.ui_light, 0.005f),
    STRONG(14.5f, R.font.ui_regular, 0.005f),
    SUPPORT(12.5f, R.font.ui_light, 0.01f),
    BUTTON(13f, R.font.ui_medium, 0.01f),
    LABEL(11.5f, R.font.ui_regular, 0.02f);

    fun apply(t: TextView) {
        t.textSize = size
        t.typeface = face(t.context, font)
        t.letterSpacing = tracking
        t.fontFeatureSettings = "tnum"
    }

    companion object {
        private val cache = HashMap<Int, Typeface>()
        // Glyphs the two brand fonts lack (Bengali, Devanagari, ...) fall back to the system fonts.
        fun face(c: Context, id: Int): Typeface = cache.getOrPut(id) { c.resources.getFont(id) }
    }
}
