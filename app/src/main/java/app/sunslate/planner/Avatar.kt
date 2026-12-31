package app.sunslate.planner

import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.net.Uri
import android.os.Build
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import java.io.File
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private fun View.px(v: Float) = v * resources.displayMetrics.density

/** The person's chosen face, kept on this phone only. */
object Profile {
    const val INITIAL = -1
    const val PHOTO = -2

    /** Background pairs: top and bottom of each gradient. */
    val COLORS = listOf(
        0xFFFFB25C.toInt() to 0xFFE8641E.toInt(), // sunrise
        0xFFFF8FA3.toInt() to 0xFFD6336C.toInt(), // rose
        0xFFB794F6.toInt() to 0xFF6741D9.toInt(), // violet
        0xFF74C0FC.toInt() to 0xFF1C7ED6.toInt(), // sky
        0xFF63E6BE.toInt() to 0xFF0C8F6A.toInt(), // mint
        0xFF5C6B8A.toInt() to 0xFF1F2A44.toInt(), // night
        0xFFFFE066.toInt() to 0xFFF59F00.toInt(), // gold
        0xFFFFA8A8.toInt() to 0xFFF03E3E.toInt(), // coral
    )
    val COLOR_NAMES = listOf("Sunrise", "Rose", "Violet", "Sky", "Mint", "Night", "Gold", "Coral")

    /** skin, hair, shirt, hairstyle, glasses, beard */
    class Look(val name: String, val skin: Long, val hair: Long, val shirt: Long, val style: Int, val glasses: Boolean = false, val beard: Boolean = false)

    val LOOKS = listOf(
        Look("Short hair", 0xFFF1C27D, 0xFF2B1B12, 0xFF2F3E66, 0),
        Look("Spiky hair", 0xFFE0AC69, 0xFF1A1210, 0xFF2B8A3E, 1),
        Look("Curly hair", 0xFF8D5524, 0xFF1B120E, 0xFFF59F00, 2),
        Look("Beard and glasses", 0xFFD99F6C, 0xFF3A2418, 0xFF495057, 0, glasses = true, beard = true),
        Look("Long hair", 0xFFF3CBA0, 0xFF3B2314, 0xFF9C36B5, 3),
        Look("Hair bun", 0xFFC68642, 0xFF1F1410, 0xFFE03131, 4),
        Look("Bob and glasses", 0xFFFFDBAC, 0xFF7A3E1D, 0xFF1971C2, 5, glasses = true),
        Look("Headscarf", 0xFFE8B98A, 0xFF0B7285, 0xFF0B7285, 6),
        Look("Cap", 0xFFB97A4B, 0xFF1C1C1C, 0xFF364FC7, 7),
        Look("Turban", 0xFFD9A066, 0xFF2A1A12, 0xFF343A40, 8, beard = true),
        Look("Headphones", 0xFFF1C27D, 0xFF4A2C1A, 0xFF212529, 9),
        Look("Ponytail", 0xFFE0AC69, 0xFF6B3A1F, 0xFF0CA678, 10),
        Look("Afro", 0xFF7A4A28, 0xFF17100C, 0xFFE8590C, 11),
        Look("Side part and glasses", 0xFFFFDBAC, 0xFFC98A2E, 0xFF5F3DC4, 12, glasses = true),
        Look("Braids", 0xFFC68642, 0xFF241610, 0xFFD6336C, 13),
        Look("Shaved head and beard", 0xFFA86B3C, 0xFF21140D, 0xFF2B8A3E, 14, beard = true),
    )

    private fun prefs(c: Context) = c.getSharedPreferences("settings", Context.MODE_PRIVATE)
    fun look(c: Context) = prefs(c).getInt("avatar", INITIAL)
    fun color(c: Context) = prefs(c).getInt("avatarColor", 0).coerceIn(0, COLORS.lastIndex)
    fun set(c: Context, key: String, value: Int) = prefs(c).edit().putInt(key, value).apply()
    fun file(c: Context) = File(c.filesDir, "avatar.jpg")

    /** Copies a small square of the chosen picture into the app, so the original is never needed again. */
    fun savePhoto(c: Context, uri: Uri): Boolean = runCatching {
        val source = if (Build.VERSION.SDK_INT >= 28) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.contentResolver, uri)) { d, info, _ ->
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                d.setTargetSampleSize(maxOf(1, min(info.size.width, info.size.height) / 384))
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            c.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
            val options = BitmapFactory.Options().apply { inSampleSize = maxOf(1, min(bounds.outWidth, bounds.outHeight) / 384) }
            c.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, options)!! }
        }
        val side = min(source.width, source.height)
        val square = Bitmap.createBitmap(source, (source.width - side) / 2, (source.height - side) / 2, side, side)
        val small = Bitmap.createScaledBitmap(square, 384, 384, true)
        file(c).outputStream().use { small.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        set(c, "avatar", PHOTO)
    }.isSuccess
}

/**
 * A shaded portrait on a colour, drawn in code. It blinks, breathes, glances about and winks when tapped.
 * With [progress] set, a ring around it fills as the day gets done, and a finished day makes it beam.
 */
class AvatarView(
    c: Context,
    private val look: Int,
    private val color: Int,
    private val initial: String,
    private val progress: Float? = null,
    private val alive: Boolean = false,
) : View(c) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private var blink = 1f
    private var gaze = 0f
    private var breath = 0f
    private var wink = false
    private val happy = progress != null && progress >= 1f
    private var lit = if (Motion.on && progress != null) 0f else progress ?: 0f
    private val photo = if (look == Profile.PHOTO) BitmapFactory.decodeFile(Profile.file(c).path) else null
    private val fill = ValueAnimator.ofFloat(0f, progress ?: 0f).apply {
        duration = 900; startDelay = 250; addUpdateListener { lit = it.animatedValue as Float; invalidate() }
    }
    private val life = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 7200; repeatCount = ValueAnimator.INFINITE
        interpolator = android.view.animation.LinearInterpolator()
        addUpdateListener {
            val t = it.animatedValue as Float
            breath = sin(t * Math.PI * 4).toFloat()
            blink = 1f
            for (at in floatArrayOf(0.22f, 0.68f, 0.72f)) {
                val d = kotlin.math.abs(t - at)
                if (d < 0.015f) blink = (d / 0.015f).coerceAtLeast(0.12f)
            }
            gaze = when { t in 0.40f..0.50f -> -1f; t in 0.50f..0.58f -> 1f; else -> 0f }
            invalidate()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!Motion.on) return
        if (progress != null && lit != progress) fill.start()
        if (alive && look >= 0) life.start()
    }

    override fun onDetachedFromWindow() { fill.cancel(); life.cancel(); super.onDetachedFromWindow() }

    /** A quick wink and hop. */
    fun greet() {
        wink = true; invalidate()
        postDelayed({ wink = false; invalidate() }, 420)
        if (Motion.on) animate().rotation(10f).scaleX(1.12f).scaleY(1.12f).setDuration(140)
            .withEndAction { animate().rotation(0f).scaleX(1f).scaleY(1f).setDuration(380).setInterpolator(Motion.spring).start() }.start()
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val outer = min(cx, cy)
        val r = if (progress != null) outer * 0.82f else outer
        if (progress != null) {
            paint.style = Paint.Style.STROKE; paint.strokeWidth = outer * 0.09f; paint.strokeCap = Paint.Cap.ROUND
            val rr = outer - paint.strokeWidth / 2
            paint.color = context.getColor(R.color.line)
            canvas.drawCircle(cx, cy, rr, paint)
            paint.color = context.getColor(R.color.accent)
            canvas.drawArc(cx - rr, cy - rr, cx + rr, cy + rr, -90f, 360f * lit.coerceIn(0f, 1f), false, paint)
            paint.style = Paint.Style.FILL
        }
        canvas.save()
        path.reset(); path.addCircle(cx, cy, r, Path.Direction.CW)
        canvas.clipPath(path)
        val (top, bottom) = Profile.COLORS[color]
        paint.color = Color.BLACK
        paint.shader = LinearGradient(cx - r, cy - r, cx + r, cy + r, top, bottom, Shader.TileMode.CLAMP)
        canvas.drawRect(cx - r, cy - r, cx + r, cy + r, paint)
        paint.shader = null
        when {
            photo != null -> canvas.drawBitmap(photo, null, RectF(cx - r, cy - r, cx + r, cy + r), paint.apply { isFilterBitmap = true })
            look in Profile.LOOKS.indices -> {
                canvas.translate(cx - r, cy - r)
                canvas.scale(r / 50f, r / 50f) // the portrait is drawn on a 100 by 100 board
                backdrop(canvas)
                // Small faces are drawn a little closer so the eyes still read.
                val zoom = if (width < 60 * resources.displayMetrics.density) 1.14f else 1f
                canvas.scale(zoom, zoom, 50f, 52f)
                face(canvas, Profile.LOOKS[look])
            }
            else -> {
                paint.color = Color.WHITE; paint.textAlign = Paint.Align.CENTER
                paint.textSize = r * 1.05f; paint.typeface = Type.face(context, R.font.display_bold)
                canvas.drawText(initial, cx, cy - (paint.ascent() + paint.descent()) / 2, paint)
            }
        }
        canvas.restore()
    }

    /** A soft light, a low sun and three rays: the Sunslate sunrise behind every face. */
    private fun backdrop(canvas: Canvas) {
        paint.color = Color.BLACK
        paint.shader = RadialGradient(30f, 22f, 60f, 0x66FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, 100f, 100f, paint)
        paint.shader = null
        paint.color = 0x2EFFFFFF
        canvas.drawCircle(50f, 52f, 40f, paint)
        paint.color = 0x55FFFFFF; paint.style = Paint.Style.STROKE; paint.strokeWidth = 2.6f; paint.strokeCap = Paint.Cap.ROUND
        for (deg in intArrayOf(-160, -135, -45, -20)) {
            val a = Math.toRadians(deg.toDouble())
            val far = 46f + breath
            canvas.drawLine(50f + cos(a).toFloat() * 42f, 52f + sin(a).toFloat() * 42f, 50f + cos(a).toFloat() * far, 52f + sin(a).toFloat() * far, paint)
        }
        paint.style = Paint.Style.FILL
    }

    private fun shade(color: Long, by: Float): Int {
        val v = color.toInt()
        fun part(x: Int) = if (by >= 0) (x + (255 - x) * by).toInt() else (x * (1 + by)).toInt()
        return Color.argb(Color.alpha(v), part(Color.red(v)), part(Color.green(v)), part(Color.blue(v)))
    }

    /** Paint lit from the upper left, which gives flat shapes some volume. */
    private fun lit(color: Long, top: Float, bottom: Float) {
        paint.color = Color.BLACK
        paint.shader = LinearGradient(25f, top, 75f, bottom, shade(color, 0.16f), shade(color, -0.14f), Shader.TileMode.CLAMP)
    }

    private fun face(canvas: Canvas, k: Profile.Look) {
        fun flat(color: Int) { paint.shader = null; paint.color = color }
        fun oval(l: Float, t: Float, r: Float, b: Float, color: Long) { flat(color.toInt()); canvas.drawOval(l, t, r, b, paint) }
        fun box(l: Float, t: Float, r: Float, b: Float, round: Float, color: Long) { lit(color, t, b); canvas.drawRoundRect(l, t, r, b, round, round, paint); paint.shader = null }
        fun ball(l: Float, t: Float, r: Float, b: Float, color: Long) { lit(color, t, b); canvas.drawOval(l, t, r, b, paint); paint.shader = null }
        fun cap(l: Float, t: Float, r: Float, b: Float, from: Float, sweep: Float, color: Long) { lit(color, t, b); canvas.drawArc(l, t, r, b, from, sweep, false, paint); paint.shader = null }
        fun line(width: Float, color: Int) { flat(color); paint.style = Paint.Style.STROKE; paint.strokeWidth = width; paint.strokeCap = Paint.Cap.ROUND }
        fun shape(color: Long, vararg c: Float) { // a closed run of curves: start, then control and end pairs
            path.reset(); path.moveTo(c[0], c[1])
            var i = 2
            while (i + 3 < c.size) { path.quadTo(c[i], c[i + 1], c[i + 2], c[i + 3]); i += 4 }
            path.close(); lit(color, 15f, 70f); canvas.drawPath(path, paint); paint.shader = null
        }
        val ink = 0xFF2A1A12.toInt()
        val bob = breath * 0.7f

        // shoulders stay still; the head rides the breath
        ball(14f, 72f - bob * 0.4f, 86f, 134f, k.shirt)
        flat(shade(k.shirt, 0.35f)); canvas.drawArc(39f, 66f, 61f, 82f - bob * 0.4f, 0f, 180f, false, paint)
        canvas.save()
        canvas.translate(0f, bob)
        // behind the head
        when (k.style) {
            3 -> box(23f, 22f, 77f, 84f, 24f, k.hair)
            4 -> ball(37f, 6f, 63f, 30f, k.hair)
            5 -> box(21f, 22f, 79f, 68f, 22f, k.hair)
            6 -> box(20f, 16f, 80f, 86f, 29f, k.hair)
            10 -> { shape(k.hair, 62f, 24f, 92f, 24f, 84f, 66f, 80f, 74f, 74f, 56f, 70f, 40f, 62f, 24f); ball(62f, 25f, 72f, 35f, 0xFFFFD43B) }
            11 -> { ball(16f, 8f, 84f, 70f, k.hair); for ((x, y) in listOf(20f to 40f, 24f to 24f, 36f to 13f, 50f to 9f, 64f to 13f, 76f to 24f, 80f to 40f)) ball(x - 9, y - 9, x + 9, y + 9, k.hair) }
            13 -> for (side in floatArrayOf(25f, 75f)) { for (n in 0..3) ball(side - 6, 46f + n * 9, side + 6, 58f + n * 9, k.hair); ball(side - 3.5f, 82f, side + 3.5f, 89f, 0xFFFFD43B) }
        }
        // neck and its shadow
        box(42f, 58f, 58f, 77f, 7f, k.skin)
        flat(0x26000000); canvas.drawArc(41f, 58f, 59f, 73f, 0f, 180f, false, paint)
        if (k.style != 6) for (x in floatArrayOf(28.5f, 71.5f)) {
            ball(x - 5, 40f, x + 5, 53f, k.skin)
            oval(x - 2, 43.5f, x + 2, 49.5f, 0x22000000)
        }
        ball(29f, 22f, 71f, 69f, k.skin)
        if (k.style == 4 || k.style == 10) for (x in floatArrayOf(27.5f, 72.5f)) oval(x - 2, 52f, x + 2, 56f, 0xFFFFD43B)
        if (k.beard) {
            shape(k.hair, 29f, 45f, 29f, 76f, 50f, 74f, 71f, 76f, 71f, 45f, 66f, 58f, 58f, 55f, 50f, 51f, 42f, 55f, 34f, 58f, 29f, 45f)
            oval(42f, 55f, 58f, 64f, k.skin)
        }
        // hair and headwear
        when (k.style) {
            0 -> { shape(k.hair, 28f, 44f, 24f, 16f, 50f, 17f, 76f, 16f, 72f, 44f, 69f, 30f, 60f, 29f, 46f, 36f, 33f, 33f, 30f, 36f, 28f, 44f) }
            1 -> {
                flat(Color.BLACK); path.reset(); path.moveTo(29f, 42f)
                val tips = floatArrayOf(26f, 24f, 35f, 27f, 38f, 10f, 48f, 22f, 58f, 7f, 62f, 23f, 77f, 17f, 71f, 42f, 66f, 31f, 50f, 33f, 34f, 31f)
                var i = 0; while (i < tips.size) { path.lineTo(tips[i], tips[i + 1]); i += 2 }
                path.close(); lit(k.hair, 8f, 45f); canvas.drawPath(path, paint); paint.shader = null
            }
            2 -> for ((x, y) in listOf(31f to 37f, 33f to 27f, 42f to 20f, 53f to 18f, 63f to 22f, 69f to 31f, 70f to 41f, 30f to 46f, 45f to 27f, 56f to 26f)) ball(x - 8, y - 8, x + 8, y + 8, k.hair)
            3, 5 -> shape(k.hair, 28f, 48f, 24f, 15f, 52f, 17f, 78f, 16f, 72f, 48f, 68f, 30f, 61f, 26f, 48f, 42f, 30f, 38f, 29f, 40f, 28f, 48f)
            4 -> shape(k.hair, 28f, 45f, 24f, 16f, 50f, 17f, 76f, 16f, 72f, 45f, 68f, 28f, 50f, 29f, 32f, 28f, 28f, 45f)
            6 -> { line(8.5f, shade(k.hair, -0.05f)); canvas.drawOval(28f, 21f, 72f, 70f, paint); paint.style = Paint.Style.FILL; cap(27f, 17f, 73f, 46f, 180f, 180f, k.hair) }
            7 -> { cap(27f, 14f, 73f, 56f, 180f, 180f, 0xFFFFD43B); box(27f, 32f, 84f, 39f, 3.5f, 0xFFF08C00); ball(47f, 12f, 53f, 18f, 0xFFF08C00) }
            8 -> {
                cap(24f, 7f, 76f, 64f, 180f, 180f, 0xFFF76707)
                line(1.8f, 0xFFD9480F.toInt())
                canvas.drawLine(27f, 33f, 60f, 11f, paint); canvas.drawLine(34f, 35f, 70f, 17f, paint); canvas.drawLine(48f, 35f, 74f, 25f, paint)
                paint.style = Paint.Style.FILL
                ball(47f, 8f, 54f, 15f, 0xFFFFD43B)
            }
            9 -> {
                shape(k.hair, 29f, 43f, 26f, 17f, 50f, 18f, 74f, 17f, 71f, 43f, 66f, 30f, 50f, 31f, 34f, 30f, 29f, 43f)
                line(4.5f, 0xFF212529.toInt()); canvas.drawArc(25f, 15f, 75f, 66f, 185f, 170f, false, paint); paint.style = Paint.Style.FILL
                box(21f, 38f, 31f, 56f, 5f, 0xFFE8641E); box(69f, 38f, 79f, 56f, 5f, 0xFFE8641E)
            }
            10 -> shape(k.hair, 29f, 44f, 25f, 17f, 50f, 17f, 75f, 17f, 71f, 40f, 62f, 25f, 46f, 31f, 32f, 34f, 29f, 44f)
            11 -> shape(k.hair, 29f, 40f, 30f, 20f, 50f, 20f, 70f, 20f, 71f, 40f, 62f, 29f, 50f, 30f, 36f, 29f, 29f, 40f)
            12 -> shape(k.hair, 28f, 46f, 22f, 12f, 54f, 14f, 80f, 15f, 72f, 46f, 70f, 32f, 62f, 25f, 46f, 36f, 36f, 27f, 30f, 32f, 28f, 46f)
            13 -> shape(k.hair, 28f, 46f, 25f, 16f, 50f, 17f, 75f, 16f, 72f, 46f, 66f, 29f, 50f, 25f, 34f, 29f, 28f, 46f)
            14 -> { flat(0x33000000); canvas.drawArc(29f, 22f, 71f, 60f, 190f, 160f, false, paint) }
        }
        // a glint on the hair
        if (k.style !in intArrayOf(6, 7, 8, 14)) { line(2.2f, 0x40FFFFFF); canvas.drawArc(34f, 21f, 66f, 44f, 215f, 50f, false, paint); paint.style = Paint.Style.FILL }

        // brows, eyes, nose, cheeks, mouth
        val brow = if (k.style == 14) ink else shade(k.hair, -0.1f)
        line(1.9f, brow)
        val raise = if (happy || wink) -1.2f else 0f
        canvas.drawArc(36f, 37f + raise, 47f, 43f + raise, 215f, 110f, false, paint)
        canvas.drawArc(53f, 37f + raise, 64f, 43f + raise, 215f, 110f, false, paint)
        paint.style = Paint.Style.FILL
        fun eye(x: Float, shut: Boolean) {
            if (happy || shut) { // a smiling closed eye
                line(2.1f, ink); canvas.drawArc(x - 4, 44f, x + 4, 50f, 200f, 140f, false, paint); paint.style = Paint.Style.FILL
                return
            }
            val h = 4.3f * blink
            oval(x - 4.3f, 46f - h, x + 4.3f, 46f + h, 0xFFFFFFFF)
            oval(x - 2.7f + gaze, 46f - min(h, 3f), x + 2.7f + gaze, 46f + min(h, 3f), 0xFF3B2314)
            if (blink > 0.6f) { oval(x - 0.2f + gaze, 43.9f, x + 2f + gaze, 46.1f, 0xFFFFFFFF) }
        }
        eye(41.5f, false); eye(58.5f, wink)
        line(1.6f, 0x40000000); canvas.drawArc(46.5f, 46f, 53.5f, 54f, 40f, 100f, false, paint); paint.style = Paint.Style.FILL
        oval(32.5f, 51f, 40.5f, 56f, 0x4DFF5C6C); oval(59.5f, 51f, 67.5f, 56f, 0x4DFF5C6C)
        if (happy) { // a wide open smile
            flat(0xFF7A1F1F.toInt()); canvas.drawArc(41f, 50f, 59f, 66f, 0f, 180f, true, paint)
            flat(Color.WHITE); canvas.drawRect(43f, 58f, 57f, 60f, paint)
            oval(45f, 61f, 55f, 65.5f, 0xFFFF7B7B)
        } else {
            line(2.3f, if (k.beard) 0xFF5A1E12.toInt() else ink)
            canvas.drawArc(42.5f, 50f, 57.5f, 61f, 30f, 120f, false, paint); paint.style = Paint.Style.FILL
        }
        if (k.glasses) {
            flat(0x22FFFFFF); canvas.drawCircle(41.5f, 46f, 7.6f, paint); canvas.drawCircle(58.5f, 46f, 7.6f, paint)
            line(1.8f, ink)
            canvas.drawCircle(41.5f, 46f, 7.6f, paint); canvas.drawCircle(58.5f, 46f, 7.6f, paint)
            canvas.drawLine(49.1f, 45f, 50.9f, 45f, paint)
            canvas.drawLine(34f, 45f, 29.5f, 43f, paint); canvas.drawLine(66f, 45f, 70.5f, 43f, paint)
            paint.style = Paint.Style.FILL
        }
        canvas.restore()
        paint.shader = null; paint.style = Paint.Style.FILL; paint.color = Color.BLACK
    }
}

private fun MainActivity.initial() = prefs.getString("name", "")!!.trim().let { if (it.isEmpty()) "☀" else String(Character.toChars(it.codePointAt(0))).uppercase() }

/** The avatar as it sits beside the greeting; a tap opens the profile. */
internal fun MainActivity.avatarBadge(share: Float): View = AvatarView(this, Profile.look(this), Profile.color(this), initial(), share, alive = true).apply {
    contentDescription = "Your profile"
    isClickable = true; isFocusable = true
    setOnClickListener { Feedback.tap(this); greet(); postDelayed({ openProfile() }, if (Motion.on) 260L else 0L) }
    Motion.pressable(this, 0.92f)
    if (seen.add("today-avatar") && Motion.on) {
        scaleX = 0.5f; scaleY = 0.5f; rotation = -30f
        animate().scaleX(1f).scaleY(1f).rotation(0f).setStartDelay(120).setDuration(620).setInterpolator(Motion.spring).start()
    }
}

/** Name, colour and face in one place, with a large live preview. Every choice applies at once. */
internal fun MainActivity.openProfile() {
    val d = ui.sheet("Your profile") { sheet, d ->
        val preview = LinearLayout(this).apply { gravity = Gravity.CENTER }
        fun showPreview() {
            preview.removeAllViews()
            val face = AvatarView(this, Profile.look(this), Profile.color(this), initial(), alive = true)
            face.setOnClickListener { face.greet() }
            preview.addView(face, LinearLayout.LayoutParams(ui.dp(144), ui.dp(144)))
            if (Motion.on) { face.scaleX = 0.8f; face.scaleY = 0.8f; face.animate().scaleX(1f).scaleY(1f).setDuration(380).setInterpolator(Motion.spring).start() }
        }
        val grid = ui.column()
        val colors = ui.row()
        fun choices() {
            colors.removeAllViews(); grid.removeAllViews()
            Profile.COLORS.forEachIndexed { i, (top, bottom) ->
                val dot = View(this).apply {
                    background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR, intArrayOf(top, bottom)).apply {
                        shape = android.graphics.drawable.GradientDrawable.OVAL
                        if (i == Profile.color(context)) setStroke(ui.dp(3), ui.color(R.color.ink))
                    }
                    contentDescription = Profile.COLOR_NAMES[i] + " background"
                    setOnClickListener { Profile.set(context, "avatarColor", i); Feedback.tap(this); showPreview(); choices() }
                }
                colors.addView(LinearLayout(this).apply { gravity = Gravity.CENTER; addView(dot, LinearLayout.LayoutParams(ui.dp(30), ui.dp(30))) },
                    LinearLayout.LayoutParams(0, ui.dp(48), 1f))
            }
            val all = listOf(Profile.INITIAL) + Profile.LOOKS.indices + Profile.PHOTO
            all.chunked(4).forEach { four ->
                val row = ui.row()
                four.forEach { i ->
                    val cell = LinearLayout(this).apply { gravity = Gravity.CENTER; setPadding(0, ui.dp(6), 0, ui.dp(6)) }
                    val chosen = Profile.look(this) == i
                    val view: View = if (i == Profile.PHOTO) ui.text(if (chosen) "Change\nphoto" else "My\nphoto", Type.LABEL, R.color.accent_text).apply {
                        gravity = Gravity.CENTER; background = ui.shape(ui.color(R.color.accent_soft), 40)
                    } else AvatarView(this, i, Profile.color(this), initial())
                    view.contentDescription = when (i) { Profile.PHOTO -> "Use my photo"; Profile.INITIAL -> "My initial"; else -> Profile.LOOKS[i].name }
                    if (chosen) view.foreground = android.graphics.drawable.GradientDrawable().apply { shape = android.graphics.drawable.GradientDrawable.OVAL; setStroke(ui.dp(3), ui.color(R.color.ink)) }
                    view.setOnClickListener {
                        Feedback.tap(view)
                        if (i == Profile.PHOTO) { d.dismiss(); pickPhoto() } else { Profile.set(this, "avatar", i); showPreview(); choices() }
                    }
                    cell.addView(view, LinearLayout.LayoutParams(ui.dp(62), ui.dp(62)))
                    row.addView(cell, ui.lp(0, -2, 1f))
                }
                repeat(4 - four.size) { row.addView(View(this), ui.lp(0, 1, 1f)) }
                grid.addView(row)
            }
        }
        val name = ui.input("Your name", prefs.getString("name", "")!!)
        name.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable) {
                prefs.edit().putString("name", s.toString().trim()).apply()
                showPreview(); choices()
            }
        })
        showPreview(); choices()
        sheet.addView(preview, ui.lp(top = 12))
        sheet.addView(ui.tertiary("Surprise me") {
            Profile.set(this, "avatar", Profile.LOOKS.indices.filter { it != Profile.look(this) }.random())
            Profile.set(this, "avatarColor", Profile.COLORS.indices.random())
            showPreview(); choices()
        }, ui.lp(top = 4))
        sheet.addView(name, ui.lp(top = 8))
        sheet.addView(colors, ui.lp(top = 12))
        sheet.addView(grid, ui.lp(top = 4))
        sheet.addView(ui.primary("Done") { d.dismiss() }, ui.lp(top = 12))
    }
    d.setOnDismissListener { render() }
}

internal fun MainActivity.pickPhoto() {
    val i = Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE)
    @Suppress("DEPRECATION")
    runCatching { startActivityForResult(i, 3) }.onFailure { notice("No app on this phone can pick a photo.") }
}
