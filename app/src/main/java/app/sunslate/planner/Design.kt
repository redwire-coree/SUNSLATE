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
    const val STAGGER = 36L
    val enter = PathInterpolator(0.2f, 0.8f, 0.2f, 1f)
    val glide = PathInterpolator(0.4f, 0f, 0.2f, 1f)
    val on: Boolean get() = ValueAnimator.areAnimatorsEnabled()

    /** Short rise and fade. Never blocks input. */
    fun rise(v: View, index: Int = 0) {
        if (!on) return
        v.alpha = 0f
        v.translationY = 14f * v.resources.displayMetrics.density
        v.animate().alpha(1f).translationY(0f).setStartDelay(index.coerceAtMost(7) * STAGGER)
            .setDuration(BASE).setInterpolator(enter).start()
    }
}

/** Type scale: Cabinet Grotesk for display roles, Switzer for everything people read or tap. */
enum class Type(val size: Float, val font: Int, val tracking: Float = 0f) {
    DISPLAY(34f, R.font.display_heavy, -0.01f),
    TITLE(29f, R.font.display_bold, -0.005f),
    SECTION(19f, R.font.display_bold),
    NUMBER(30f, R.font.display_heavy),
    BODY(16f, R.font.ui_regular),
    STRONG(16f, R.font.ui_medium),
    SUPPORT(14f, R.font.ui_regular),
    BUTTON(15f, R.font.ui_semibold),
    LABEL(12.5f, R.font.ui_medium, 0.01f);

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
