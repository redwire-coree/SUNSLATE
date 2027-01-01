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
    const val CUSTOM = -3

    /** Order of the choices inside a face: the same order as AvatarArt.presets. */
    const val SKIN = 0; const val HAIR = 1; const val HAIR_COLOR = 2; const val HAT_COLOR = 3; const val EYES = 4; const val EYE_COLOR = 5
    const val MOUTH = 6; const val BEARD = 7; const val GLASSES = 8; const val EXTRA = 9; const val TOP = 10; const val TOP_COLOR = 11
    const val SHAPE = 12; const val BROWS = 13; const val PATTERN = 14

    private fun prefs(c: Context) = c.getSharedPreferences("settings", Context.MODE_PRIVATE)
    fun look(c: Context) = prefs(c).getInt("avatar", INITIAL)
    fun color(c: Context) = prefs(c).getInt("avatarColor", 0).coerceIn(0, AvatarArt.backgrounds.lastIndex)
    fun set(c: Context, key: String, value: Int) = prefs(c).edit().putInt(key, value).apply()
    fun file(c: Context) = File(c.filesDir, "avatar.jpg")

    /** How many choices each part has; a saved number outside this falls back to the first. */
    val sizes: IntArray get() = AvatarArt.run {
        intArrayOf(skins.size, hairNames.size, hairs.size, cloths.size, eyeNames.size, eyeColors.size,
            mouthNames.size, beardNames.size, glassesNames.size, extraNames.size, topNames.size, cloths.size,
            shapeNames.size, browNames.size, patternNames.size)
    }

    /** The face on show, whether it is a ready-made one or one the user built. */
    fun parts(c: Context): IntArray {
        val look = look(c)
        if (look >= 0) return AvatarArt.presets.getOrElse(look) { AvatarArt.presets[0] }.copyOf()
        val saved = prefs(c).getString("avatarParts", null)?.split(',')?.mapNotNull { it.toIntOrNull() }
        return IntArray(sizes.size) { i -> saved?.getOrNull(i)?.takeIf { it in 0 until sizes[i] } ?: AvatarArt.presets[0][i] }
    }

    fun build(c: Context, parts: IntArray) =
        prefs(c).edit().putInt("avatar", CUSTOM).putString("avatarParts", parts.joinToString(",")).apply()

    private var cached: Pair<Long, Bitmap>? = null
    /** The photo, decoded once and reused until the file changes. */
    fun photo(c: Context): Bitmap? {
        val stamp = file(c).lastModified()
        cached?.let { if (it.first == stamp) return it.second }
        return BitmapFactory.decodeFile(file(c).path)?.also { cached = stamp to it }
    }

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

/** One flat shape, parsed once. [stroke] is zero for a filled shape. */
private class Shape(val color: String, val stroke: Float, val path: Path)

private val parsed = HashMap<String, Shape>()

private fun mix(a: Int, b: Int, k: Float) = Color.rgb(
    (Color.red(a) + (Color.red(b) - Color.red(a)) * k + 0.5f).toInt(),
    (Color.green(a) + (Color.green(b) - Color.green(a)) * k + 0.5f).toInt(),
    (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * k + 0.5f).toInt(),
)

private const val INK = 0xFF33201C.toInt()
private const val DEEP = 0xFF3A1408.toInt()

/** Turns a colour name from the art into this face's colour: "hair-d22" is the hair, 22% darker. */
private fun colour(name: String, p: IntArray, back: Int): Int {
    if (name.startsWith("#")) return Color.parseColor(name)
    val hair = AvatarArt.hairs[p[Profile.HAIR_COLOR]]
    if (name == "brow") return if (p[Profile.HAIR] == 0 || p[Profile.HAIR] == 12) INK else mix(hair, DEEP, 0.25f)
    val base = when (name.substringBefore('-')) {
        "skin" -> AvatarArt.skins[p[Profile.SKIN]]
        "hair" -> hair
        "bg" -> back
        "hat" -> AvatarArt.cloths[p[Profile.HAT_COLOR]]
        else -> AvatarArt.cloths[p[Profile.TOP_COLOR]]
    }
    val change = name.substringAfter('-', "")
    if (change.isEmpty()) return base
    val target = when (change[0]) { 'd' -> DEEP; 'l' -> Color.WHITE; 'h' -> hair; else -> 0xFFFF4F6D.toInt() }
    return mix(base, target, change.drop(1).toInt() / 100f)
}

/** Reads "#colour[@stroke]|M x y L x y C x y x y x y Q x y x y Z". */
private fun shape(spec: String) = parsed.getOrPut(spec) {
    val (style, data) = spec.split('|')
    val parts = style.split('@')
    val path = Path()
    val t = data.split(' ')
    var i = 0
    var command = ""
    fun next() = t[i++].toFloat()
    while (i < t.size) {
        if (t[i][0].isLetter()) command = t[i++]
        when (command) {
            "M" -> path.moveTo(next(), next())
            "L" -> path.lineTo(next(), next())
            "Q" -> path.quadTo(next(), next(), next(), next())
            "C" -> path.cubicTo(next(), next(), next(), next(), next(), next())
            else -> path.close()
        }
    }
    Shape(parts[0], parts.getOrNull(1)?.toFloat() ?: 0f, path)
}

/**
 * A flat cartoon face on one bold colour. It blinks, glances about and winks when tapped.
 * With [day] set (done to planned), one sun ray shines around it for each thing finished today.
 */
class AvatarView(
    c: Context,
    private val look: Int,
    private val color: Int,
    private val initial: String,
    private val day: Pair<Int, Int>? = null,
    private val alive: Boolean = false,
    chosen: IntArray = if (look >= 0) AvatarArt.presets.getOrElse(look) { AvatarArt.presets[0] } else Profile.parts(c),
) : View(c) {
    /** The choices being drawn; changing them redraws in place, with no new view. */
    var parts: IntArray = chosen
    /** Close-up on part of the board, for choices too small to tell apart at full size. */
    var zoom = 1f
    var focusY = 50f
        set(value) { field = value; invalidate() }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val atop = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
    private var blink = 1f
    private var gaze = 0f
    private var bob = 0f
    private var wink = false
    private val happy = day != null && day.second > 0 && day.first >= day.second

    private val ray = Path()

    // Twelve rays; a fuller day than that is shown in proportion.
    private val finished = day?.let { (done, total) -> if (total <= 12) done else done * 12 / total } ?: 0
    private var shine = if (Motion.on) 0f else finished.toFloat()
    private val photo = if (look == Profile.PHOTO) Profile.photo(c) else null
    private val rise = ValueAnimator.ofFloat(0f, finished.toFloat()).apply {
        duration = 260L + 110L * finished; startDelay = 250
        addUpdateListener { shine = it.animatedValue as Float; invalidate() }
    }
    private val life = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 7200; repeatCount = ValueAnimator.INFINITE
        interpolator = android.view.animation.LinearInterpolator()
        addUpdateListener {
            val t = it.animatedValue as Float
            var lid = 1f
            for (at in floatArrayOf(0.22f, 0.68f, 0.72f)) {
                val d = kotlin.math.abs(t - at)
                if (d < 0.015f) lid = (d / 0.015f).coerceAtLeast(0.12f)
            }
            val side = when { t in 0.40f..0.50f -> -1f; t in 0.50f..0.58f -> 1f; else -> 0f }
            // Two slow breaths for each round of blinks.
            val breath = kotlin.math.sin(t * 4 * Math.PI).toFloat() * 0.7f
            if (lid != blink || side != gaze || kotlin.math.abs(breath - bob) > 0.08f) { blink = lid; gaze = side; bob = breath; invalidate() }
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!Motion.on) return
        if (finished > 0 && shine != finished.toFloat()) rise.start()
        if (alive && look != Profile.PHOTO && look != Profile.INITIAL) life.start()
    }

    override fun onDetachedFromWindow() { rise.cancel(); life.cancel(); super.onDetachedFromWindow() }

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
        val r = if (day != null) outer * 0.66f else outer
        if (day != null) rays(canvas, cx, cy, outer)

        // Drawing "atop" the background circle keeps the edge smooth, which a clip would not.
        val layer = canvas.saveLayer(cx - r, cy - r, cx + r, cy + r, null)
        paint.style = Paint.Style.FILL
        paint.color = AvatarArt.backgrounds[color]
        canvas.drawCircle(cx, cy, r, paint)
        paint.xfermode = atop
        when {
            photo != null -> canvas.drawBitmap(photo, null, RectF(cx - r, cy - r, cx + r, cy + r), paint.apply { isFilterBitmap = true })
            look >= 0 || look == Profile.CUSTOM -> {
                canvas.translate(cx - r, cy - r)
                canvas.scale(r / 50f, r / 50f) // the portrait is drawn on a 100 by 100 board
                if (zoom != 1f) { canvas.translate(50f, 50f); canvas.scale(zoom, zoom); canvas.translate(-50f, -focusY) }
                face(canvas)
            }
            initial == "☀" -> { // no name yet: a plain white sun, not the system's emoji
                paint.color = Color.WHITE
                canvas.drawCircle(cx, cy, r * 0.30f, paint)
                paint.style = Paint.Style.STROKE; paint.strokeWidth = r * 0.12f; paint.strokeCap = Paint.Cap.ROUND
                for (i in 0 until 8) {
                    val a = Math.toRadians(i * 45.0)
                    val x = cos(a).toFloat() * r
                    val y = sin(a).toFloat() * r
                    canvas.drawLine(cx + x * 0.48f, cy + y * 0.48f, cx + x * 0.62f, cy + y * 0.62f, paint)
                }
                paint.style = Paint.Style.FILL
            }
            else -> {
                paint.color = Color.WHITE; paint.textAlign = Paint.Align.CENTER
                paint.textSize = r * 1.05f; paint.typeface = Type.face(context, R.font.display_bold)
                canvas.drawText(initial, cx, cy - (paint.ascent() + paint.descent()) / 2, paint)
            }
        }
        paint.xfermode = null
        canvas.restoreToCount(layer)
    }

    /** A whole sun of twelve rays; each finished thing turns one of them bright and longer. */
    private fun rays(canvas: Canvas, cx: Float, cy: Float, outer: Float) {
        paint.style = Paint.Style.FILL_AND_STROKE
        paint.strokeJoin = Paint.Join.ROUND
        paint.strokeWidth = outer * 0.07f
        for (i in 0 until 12) {
            val a = Math.toRadians(i * 30.0 - 90)
            val x = cos(a).toFloat()
            val y = sin(a).toFloat()
            fun ray(base: Float, tip: Float, half: Float, color: Int) {
                paint.color = context.getColor(color)
                ray.reset()
                ray.moveTo(cx + (x * base + y * half) * outer, cy + (y * base - x * half) * outer)
                ray.lineTo(cx + x * tip * outer, cy + y * tip * outer)
                ray.lineTo(cx + (x * base - y * half) * outer, cy + (y * base + x * half) * outer)
                ray.close()
                canvas.drawPath(ray, paint)
            }
            val grown = (shine - i).coerceIn(0f, 1f)
            if (grown > 0f) ray(0.76f, 0.90f + 0.06f * grown, 0.105f, R.color.accent)
            else ray(0.77f, 0.90f, 0.08f, R.color.ray_waiting)
        }
        paint.style = Paint.Style.FILL
    }

    private fun face(canvas: Canvas) {
        val p = parts
        fun draw(specs: List<String>) = specs.forEach {
            val s = shape(it)
            paint.color = colour(s.color, p, AvatarArt.backgrounds[color])
            if (s.stroke > 0f) {
                paint.style = Paint.Style.STROKE; paint.strokeWidth = s.stroke
                paint.strokeCap = Paint.Cap.ROUND; paint.strokeJoin = Paint.Join.ROUND
            } else paint.style = Paint.Style.FILL
            canvas.drawPath(s.path, paint)
        }
        val hair = p[Profile.HAIR]
        val beard = p[Profile.BEARD]
        val art = AvatarArt
        draw(art.patterns[p[Profile.PATTERN]])
        // The head rises and falls a touch over still shoulders, like breathing.
        fun headwards(block: () -> Unit) { canvas.save(); canvas.translate(0f, bob); block(); canvas.restore() }
        headwards { draw(art.hairBack[hair]) }
        draw(art.tops[p[Profile.TOP]]); draw(art.neck)
        if (hair != 12) { draw(art.collars[p[Profile.TOP]]); draw(art.ears) } // a headscarf covers both
        canvas.save(); canvas.translate(0f, bob)
        draw(art.heads[p[Profile.SHAPE]]); draw(art.extrasUnder[p[Profile.EXTRA]]); draw(art.beardsUnder[beard]); draw(art.hairFront[hair])
        draw((if (hair == 13 || hair == 15) art.browsLow else art.brows)[p[Profile.BROWS]]); draw(art.nose)
        draw(art.moustaches[beard])
        if (art.moustaches[beard].isEmpty()) draw(art.blush)
        eye(canvas, 40f, happy)
        eye(canvas, 60f, happy || wink)
        canvas.save()
        if (beard == 1 || beard == 4) canvas.translate(0f, 2f)
        draw(art.mouths[if (happy || wink) 1 else p[Profile.MOUTH]])
        canvas.restore()
        draw(art.glasses[p[Profile.GLASSES]]); draw(art.extrasOver[p[Profile.EXTRA]])
        canvas.restore()
        paint.style = Paint.Style.FILL
    }

    private fun eye(canvas: Canvas, x: Float, shut: Boolean) {
        if (shut) { // a smiling closed eye
            paint.style = Paint.Style.STROKE; paint.strokeWidth = 3f; paint.strokeCap = Paint.Cap.ROUND; paint.color = INK
            canvas.drawArc(x - 5, 45f, x + 5, 53f, 200f, 140f, false, paint)
            return
        }
        paint.style = Paint.Style.FILL
        fun oval(cx: Float, cy: Float, rx: Float, ry: Float, color: Int) {
            paint.color = color; canvas.drawOval(cx - rx, cy - ry, cx + rx, cy + ry, paint)
        }
        fun line(x1: Float, y1: Float, x2: Float, y2: Float, width: Float) {
            paint.style = Paint.Style.STROKE; paint.strokeWidth = width; paint.strokeCap = Paint.Cap.ROUND; paint.color = INK
            canvas.drawLine(x1, y1, x2, y2, paint)
            paint.style = Paint.Style.FILL
        }
        val style = parts[Profile.EYES]
        val iris = AvatarArt.eyeColors[parts[Profile.EYE_COLOR]]
        val side = if (x < 50) -1f else 1f
        if (style == 2) { // button eyes
            oval(x + gaze, 48f, 5f, min(6f, 7f * blink), iris)
            if (blink > 0.6f) oval(x + 1.8f + gaze, 45.8f, 1.8f, 1.8f, Color.WHITE)
            return
        }
        oval(x, 47.5f, 6f, 7f * blink, Color.WHITE)
        oval(x - 0.6f * side + gaze, 48.2f, 4.1f, min(4.9f, 7f * blink), iris)
        if (blink > 0.6f) oval(x + 1.9f + gaze, 46.2f, 1.6f, 1.6f, Color.WHITE)
        if (style == 1) { // lashes
            line(x + 3.5f * side, 42f, x + 7f * side, 38.5f, 2.6f)
            line(x + 5.5f * side, 45f, x + 10f * side, 42.5f, 2.6f)
            line(x + 6f * side, 48.5f, x + 10.5f * side, 48f, 2.6f)
        }
        if (style == 3) { // sleepy: a lid over the top half
            paint.color = AvatarArt.skins[parts[Profile.SKIN]]
            canvas.drawRect(x - 6.6f, 39.5f, x + 6.6f, 47f, paint)
            line(x - 6.2f, 47f, x + 6.2f, 47f, 2.2f)
        }
    }
}

private fun MainActivity.initial() = initialOf(prefs.getString("name", "")!!)

internal fun initialOf(name: String) = name.trim().let { if (it.isEmpty()) "☀" else String(Character.toChars(it.codePointAt(0))).uppercase() }

internal fun greeting() = when (java.time.LocalTime.now().hour) { in 5..11 -> "Good morning"; in 12..16 -> "Good afternoon"; else -> "Good evening" }

/** The avatar as it sits beside the greeting; a tap opens the profile. */
internal fun MainActivity.avatarBadge(done: Int, total: Int): View = AvatarView(this, Profile.look(this), Profile.color(this), initial(), done to total, alive = true).apply {
    contentDescription = "Your profile"
    if (total > 0 && Build.VERSION.SDK_INT >= 30) stateDescription = "$done of $total done today"
    isClickable = true; isFocusable = true
    setOnClickListener { Feedback.tap(this); greet(); postDelayed({ openProfile() }, if (Motion.on) 260L else 0L) }
    Motion.pressable(this, 0.92f)
    if (seen.add("today-avatar") && Motion.on) {
        scaleX = 0.5f; scaleY = 0.5f; rotation = -30f
        animate().scaleX(1f).scaleY(1f).rotation(0f).setStartDelay(120).setDuration(620).setInterpolator(Motion.spring).start()
    }
}

internal fun MainActivity.pickPhoto() {
    val i = Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE)
    @Suppress("DEPRECATION")
    runCatching { startActivityForResult(i, 3) }.onFailure { notice("No app on this phone can pick a photo.") }
}
