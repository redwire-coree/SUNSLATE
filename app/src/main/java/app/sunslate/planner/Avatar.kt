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
    )
    val COLOR_NAMES = listOf("Sunrise", "Rose", "Violet", "Sky", "Mint", "Night")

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
 * A face on a colour, drawn in code. With [progress] set, twelve sun rays around it light up
 * as the day gets done: the Sunslate mark, made personal.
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
    private var lit = if (Motion.on && progress != null) 0f else progress ?: 0f
    private val photo = if (look == Profile.PHOTO) BitmapFactory.decodeFile(Profile.file(c).path) else null
    private val fill = ValueAnimator.ofFloat(0f, progress ?: 0f).apply {
        duration = 900; startDelay = 250; addUpdateListener { lit = it.animatedValue as Float; invalidate() }
    }
    private val blinking = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 3600; repeatCount = ValueAnimator.INFINITE
        addUpdateListener {
            val t = it.animatedValue as Float
            val next = if (t > 0.92f) (kotlin.math.abs(t - 0.96f) / 0.04f).coerceAtLeast(0.1f) else 1f
            if (next != blink) { blink = next; invalidate() }
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!Motion.on) return
        if (progress != null && lit != progress) fill.start()
        if (alive && look >= 0) blinking.start()
    }

    override fun onDetachedFromWindow() { fill.cancel(); blinking.cancel(); super.onDetachedFromWindow() }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val outer = min(cx, cy)
        val r = if (progress != null) outer * 0.76f else outer
        if (progress != null) {
            paint.style = Paint.Style.STROKE; paint.strokeWidth = outer * 0.075f; paint.strokeCap = Paint.Cap.ROUND
            val on = Math.round(lit * 12)
            for (i in 0 until 12) {
                val a = Math.toRadians(i * 30.0 - 90)
                paint.color = context.getColor(if (i < on) R.color.accent else R.color.line)
                canvas.drawLine(cx + cos(a).toFloat() * outer * 0.85f, cy + sin(a).toFloat() * outer * 0.85f,
                    cx + cos(a).toFloat() * outer * 0.95f, cy + sin(a).toFloat() * outer * 0.95f, paint)
            }
            paint.style = Paint.Style.FILL
        }
        canvas.save()
        path.reset(); path.addCircle(cx, cy, r, Path.Direction.CW)
        canvas.clipPath(path)
        val (top, bottom) = Profile.COLORS[color]
        paint.shader = LinearGradient(cx - r, cy - r, cx + r, cy + r, top, bottom, Shader.TileMode.CLAMP)
        canvas.drawRect(cx - r, cy - r, cx + r, cy + r, paint)
        paint.shader = null
        when {
            photo != null -> canvas.drawBitmap(photo, null, RectF(cx - r, cy - r, cx + r, cy + r), paint.apply { isFilterBitmap = true })
            look in Profile.LOOKS.indices -> {
                canvas.translate(cx - r, cy - r)
                canvas.scale(r / 50f, r / 50f) // the face is drawn on a 100 by 100 board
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

    private fun face(canvas: Canvas, k: Profile.Look) {
        fun oval(l: Float, t: Float, r: Float, b: Float, color: Long) { paint.color = color.toInt(); canvas.drawOval(l, t, r, b, paint) }
        fun box(l: Float, t: Float, r: Float, b: Float, round: Float, color: Long) { paint.color = color.toInt(); canvas.drawRoundRect(l, t, r, b, round, round, paint) }
        fun arc(l: Float, t: Float, r: Float, b: Float, from: Float, sweep: Float, color: Long) {
            paint.color = color.toInt(); canvas.drawArc(l, t, r, b, from, sweep, false, paint)
        }
        val ink = 0xFF2A1A12
        // behind the head
        when (k.style) {
            3 -> box(23f, 22f, 77f, 86f, 24f, k.hair)
            4 -> oval(38f, 7f, 62f, 29f, k.hair)
            5 -> box(22f, 22f, 78f, 68f, 20f, k.hair)
            6 -> box(21f, 17f, 79f, 88f, 28f, k.hair)
        }
        oval(16f, 72f, 84f, 130f, k.shirt)
        box(42f, 60f, 58f, 78f, 7f, k.skin)
        if (k.style != 6) { oval(24f, 41f, 33f, 53f, k.skin); oval(67f, 41f, 76f, 53f, k.skin) }
        oval(29f, 23f, 71f, 70f, k.skin)
        if (k.beard) { arc(30f, 30f, 70f, 73f, 10f, 160f, k.hair); oval(41f, 54f, 59f, 64f, k.skin) }
        // hair and headwear
        when (k.style) {
            0 -> { arc(27f, 19f, 73f, 55f, 180f, 180f, k.hair); box(27f, 34f, 33f, 45f, 3f, k.hair); box(67f, 34f, 73f, 45f, 3f, k.hair) }
            1 -> {
                arc(28f, 23f, 72f, 53f, 180f, 180f, k.hair)
                path.reset(); path.moveTo(29f, 36f)
                floatArrayOf(27f, 22f, 37f, 25f, 40f, 12f, 49f, 22f, 58f, 10f, 62f, 23f, 75f, 19f, 71f, 36f).let {
                    var i = 0; while (i < it.size) { path.lineTo(it[i], it[i + 1]); i += 2 }
                }
                path.close(); paint.color = k.hair.toInt(); canvas.drawPath(path, paint)
            }
            2 -> for ((x, y) in listOf(31f to 36f, 34f to 27f, 43f to 21f, 53f to 20f, 63f to 24f, 69f to 33f, 70f to 42f, 30f to 44f)) oval(x - 8, y - 8, x + 8, y + 8, k.hair)
            3, 5 -> { arc(27f, 20f, 73f, 56f, 180f, 180f, k.hair); path.reset(); path.moveTo(29f, 38f); path.quadTo(48f, 40f, 58f, 24f); path.quadTo(40f, 18f, 29f, 38f); paint.color = k.hair.toInt(); canvas.drawPath(path, paint) }
            4 -> arc(27f, 20f, 73f, 54f, 180f, 180f, k.hair)
            6 -> { paint.style = Paint.Style.STROKE; paint.strokeWidth = 8f; paint.color = k.hair.toInt(); canvas.drawOval(28f, 22f, 72f, 71f, paint); paint.style = Paint.Style.FILL; arc(27f, 19f, 73f, 46f, 180f, 180f, k.hair) }
            7 -> { arc(27f, 16f, 73f, 56f, 180f, 180f, 0xFFFFD43B); box(27f, 33f, 82f, 39f, 3f, 0xFFF08C00) }
            8 -> {
                arc(24f, 9f, 76f, 63f, 180f, 180f, 0xFFF76707)
                paint.style = Paint.Style.STROKE; paint.strokeWidth = 2f; paint.color = 0xFFD9480F.toInt()
                canvas.drawLine(27f, 33f, 60f, 13f, paint); canvas.drawLine(36f, 35f, 70f, 19f, paint)
                paint.style = Paint.Style.FILL
            }
        }
        // eyes, cheeks, smile
        oval(39f, 45f - 3.2f * blink, 44.4f, 45f + 3.2f * blink, ink)
        oval(55.6f, 45f - 3.2f * blink, 61f, 45f + 3.2f * blink, ink)
        oval(33f, 51f, 40f, 55f, 0x55FF6B6B); oval(60f, 51f, 67f, 55f, 0x55FF6B6B)
        paint.style = Paint.Style.STROKE; paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = 2.2f; paint.color = ink.toInt()
        canvas.drawArc(42f, 49f, 58f, 61f, 30f, 120f, false, paint)
        if (k.glasses) {
            paint.strokeWidth = 1.8f
            canvas.drawCircle(41.7f, 45f, 7f, paint); canvas.drawCircle(58.3f, 45f, 7f, paint)
            canvas.drawLine(48.7f, 44f, 51.3f, 44f, paint)
        }
        paint.style = Paint.Style.FILL
    }
}

private fun MainActivity.initial() = prefs.getString("name", "")!!.trim().let { if (it.isEmpty()) "☀" else String(Character.toChars(it.codePointAt(0))).uppercase() }

/** The avatar as it sits beside the greeting; a tap opens the profile. */
internal fun MainActivity.avatarBadge(share: Float): View = AvatarView(this, Profile.look(this), Profile.color(this), initial(), share, alive = true).apply {
    contentDescription = "Your profile"
    isClickable = true; isFocusable = true
    setOnClickListener { Feedback.tap(this); openProfile() }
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
            preview.addView(face, LinearLayout.LayoutParams(ui.dp(128), ui.dp(128)))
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
                colors.addView(LinearLayout(this).apply { gravity = Gravity.CENTER; addView(dot, LinearLayout.LayoutParams(ui.dp(36), ui.dp(36))) },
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
        sheet.addView(name, ui.lp(top = 14))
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
