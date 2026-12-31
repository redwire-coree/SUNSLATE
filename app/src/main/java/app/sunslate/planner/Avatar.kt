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

/** One flat shape, parsed once. [stroke] is zero for a filled shape. */
private class Shape(val color: Int, val stroke: Float, val path: Path)

private val parsed = HashMap<String, Shape>()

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
    Shape(Color.parseColor(parts[0]), parts.getOrNull(1)?.toFloat() ?: 0f, path)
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
) : View(c) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val atop = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
    private var blink = 1f
    private var gaze = 0f
    private var wink = false
    private val happy = day != null && day.second > 0 && day.first >= day.second

    // Twelve places around the face; a fuller day than that is shown in proportion.
    private val planned = min(day?.second ?: 0, 12)
    private val finished = day?.let { (done, total) -> if (total <= 12) done else done * 12 / total } ?: 0
    private var shine = if (Motion.on) 0f else finished.toFloat()
    private val photo = if (look == Profile.PHOTO) BitmapFactory.decodeFile(Profile.file(c).path) else null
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
            if (lid != blink || side != gaze) { blink = lid; gaze = side; invalidate() }
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!Motion.on) return
        if (finished > 0 && shine != finished.toFloat()) rise.start()
        if (alive && look >= 0) life.start()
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
        val r = if (day != null) outer * 0.70f else outer
        if (day != null) rays(canvas, cx, cy, outer)

        // Drawing "atop" the background circle keeps the edge smooth, which a clip would not.
        val layer = canvas.saveLayer(cx - r, cy - r, cx + r, cy + r, null)
        paint.style = Paint.Style.FILL
        paint.color = AvatarArt.backgrounds[color]
        canvas.drawCircle(cx, cy, r, paint)
        paint.xfermode = atop
        when {
            photo != null -> canvas.drawBitmap(photo, null, RectF(cx - r, cy - r, cx + r, cy + r), paint.apply { isFilterBitmap = true })
            look in Profile.LOOKS.indices -> {
                canvas.translate(cx - r, cy - r)
                canvas.scale(r / 50f, r / 50f) // the portrait is drawn on a 100 by 100 board
                face(canvas)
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

    /** Long orange for done, a short pale stub for still to do, a dot for a free place. */
    private fun rays(canvas: Canvas, cx: Float, cy: Float, outer: Float) {
        paint.strokeCap = Paint.Cap.ROUND
        paint.style = Paint.Style.STROKE
        for (i in 0 until 12) {
            val a = Math.toRadians(i * 30.0 - 90)
            val x = cos(a).toFloat()
            val y = sin(a).toFloat()
            fun ray(from: Float, to: Float, width: Float, color: Int) {
                paint.strokeWidth = outer * width; paint.color = context.getColor(color)
                canvas.drawLine(cx + x * outer * from, cy + y * outer * from, cx + x * outer * to, cy + y * outer * to, paint)
            }
            val grown = (shine - i).coerceIn(0f, 1f)
            if (grown > 0f) ray(0.81f, 0.81f + 0.12f * grown, 0.13f, R.color.accent)
            else if (i < planned) ray(0.82f, 0.86f, 0.11f, R.color.ray_waiting)
            else ray(0.84f, 0.841f, 0.06f, R.color.line)
        }
        paint.style = Paint.Style.FILL
    }

    private fun face(canvas: Canvas) {
        fun draw(specs: List<String>) = specs.forEach {
            val s = shape(it)
            paint.color = s.color
            if (s.stroke > 0f) {
                paint.style = Paint.Style.STROKE; paint.strokeWidth = s.stroke
                paint.strokeCap = Paint.Cap.ROUND; paint.strokeJoin = Paint.Join.ROUND
            } else paint.style = Paint.Style.FILL
            canvas.drawPath(s.path, paint)
        }
        draw(AvatarArt.under[look])
        eye(canvas, 40f, happy)
        eye(canvas, 60f, happy || wink)
        draw(if (happy || wink) AvatarArt.wide[look] else AvatarArt.calm[look])
        draw(AvatarArt.over[look])
        paint.style = Paint.Style.FILL
    }

    private fun eye(canvas: Canvas, x: Float, shut: Boolean) {
        val ink = 0xFF33201C.toInt()
        if (shut) { // a smiling closed eye
            paint.style = Paint.Style.STROKE; paint.strokeWidth = 3f; paint.strokeCap = Paint.Cap.ROUND; paint.color = ink
            canvas.drawArc(x - 5, 45f, x + 5, 53f, 200f, 140f, false, paint)
            return
        }
        paint.style = Paint.Style.FILL
        fun oval(cx: Float, cy: Float, rx: Float, ry: Float, color: Int) {
            paint.color = color; canvas.drawOval(cx - rx, cy - ry, cx + rx, cy + ry, paint)
        }
        val inward = if (x < 50) 0.6f else -0.6f
        oval(x, 47.5f, 6f, 7f * blink, Color.WHITE)
        oval(x + inward + gaze, 48.2f, 4.1f, min(4.9f, 7f * blink), ink)
        if (blink > 0.6f) oval(x + 1.9f + gaze, 46.2f, 1.6f, 1.6f, Color.WHITE)
    }
}

private fun MainActivity.initial() = prefs.getString("name", "")!!.trim().let { if (it.isEmpty()) "☀" else String(Character.toChars(it.codePointAt(0))).uppercase() }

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

internal fun greeting() = when (java.time.LocalTime.now().hour) { in 5..11 -> "Good morning"; in 12..16 -> "Good afternoon"; else -> "Good evening" }

/** Name, face and colour in one place, with a large live preview. Every choice applies at once. */
internal fun MainActivity.openProfile() {
    val d = ui.sheet("Your profile") { sheet, d ->
        val preview = LinearLayout(this).apply { gravity = Gravity.CENTER }
        var face: AvatarView? = null
        fun showPreview() {
            preview.removeAllViews()
            val v = AvatarView(this, Profile.look(this), Profile.color(this), initial(), alive = true)
            v.setOnClickListener { v.greet() }
            preview.addView(v, LinearLayout.LayoutParams(ui.dp(132), ui.dp(132)))
            if (Motion.on) { v.scaleX = 0.8f; v.scaleY = 0.8f; v.animate().scaleX(1f).scaleY(1f).setDuration(380).setInterpolator(Motion.spring).start() }
            face = v
        }
        val hello = ui.text("", Type.TITLE).apply { gravity = Gravity.CENTER; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
        fun sayHello(typed: Boolean) {
            val name = prefs.getString("name", "")!!
            hello.text = if (name.isEmpty()) "What should I call you?" else "${greeting()}, $name!"
            if (typed && Motion.on) { hello.scaleX = 1.06f; hello.scaleY = 1.06f; hello.animate().scaleX(1f).scaleY(1f).setDuration(260).setInterpolator(Motion.spring).start() }
        }
        val grid = ui.column()
        val colors = ui.row()
        fun choices() {
            colors.removeAllViews(); grid.removeAllViews()
            AvatarArt.backgrounds.forEachIndexed { i, tint ->
                val dot = View(this).apply {
                    background = android.graphics.drawable.GradientDrawable().apply {
                        shape = android.graphics.drawable.GradientDrawable.OVAL
                        setColor(tint)
                        if (i == Profile.color(this@openProfile)) setStroke(ui.dp(3), ui.color(R.color.ink))
                    }
                    contentDescription = Profile.COLOR_NAMES[i] + " background"
                    setOnClickListener { Profile.set(this@openProfile, "avatarColor", i); Feedback.tap(this); showPreview(); choices() }
                }
                colors.addView(LinearLayout(this).apply { gravity = Gravity.CENTER; addView(dot, LinearLayout.LayoutParams(ui.dp(30), ui.dp(30))) },
                    LinearLayout.LayoutParams(0, ui.dp(48), 1f))
            }
            val all = Profile.LOOKS.indices + Profile.INITIAL + Profile.PHOTO
            all.chunked(4).forEach { four ->
                val row = ui.row()
                four.forEach { i ->
                    val cell = LinearLayout(this).apply { gravity = Gravity.CENTER; setPadding(0, ui.dp(6), 0, ui.dp(6)) }
                    val chosen = Profile.look(this) == i
                    val view: View = if (i == Profile.PHOTO) ui.text(if (chosen) "Change\nphoto" else "My\nphoto", Type.LABEL, R.color.accent_text).apply {
                        gravity = Gravity.CENTER; background = ui.shape(ui.color(R.color.accent_soft), 40)
                    } else AvatarView(this, i, Profile.color(this), initial())
                    view.contentDescription = when (i) { Profile.PHOTO -> "Use my photo"; Profile.INITIAL -> "My initial"; else -> Profile.LOOKS[i] }
                    if (chosen) view.foreground = android.graphics.drawable.GradientDrawable().apply { shape = android.graphics.drawable.GradientDrawable.OVAL; setStroke(ui.dp(3), ui.color(R.color.ink)) }
                    view.setOnClickListener {
                        Feedback.tap(view)
                        if (i == Profile.PHOTO) { d.dismiss(); pickPhoto() } else { Profile.set(this, "avatar", i); showPreview(); choices(); face?.greet() }
                    }
                    cell.addView(view, LinearLayout.LayoutParams(ui.dp(64), ui.dp(64)))
                    row.addView(cell, ui.lp(0, -2, 1f))
                }
                repeat(4 - four.size) { row.addView(View(this), ui.lp(0, 1, 1f)) }
                grid.addView(row)
            }
        }
        val name = ui.input("Your name", prefs.getString("name", "")!!).apply {
            Type.TITLE.apply(this)
            gravity = Gravity.CENTER
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PERSON_NAME or
                android.text.InputType.TYPE_TEXT_FLAG_CAP_WORDS
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
            filters = arrayOf(android.text.InputFilter.LengthFilter(18))
        }
        name.setOnEditorActionListener { v, _, _ ->
            v.clearFocus()
            getSystemService(android.view.inputmethod.InputMethodManager::class.java).hideSoftInputFromWindow(v.windowToken, 0)
            face?.greet()
            true
        }
        name.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable) {
                val before = initial()
                prefs.edit().putString("name", s.toString().trim()).apply()
                sayHello(true)
                // Only the letter face depends on the name, so the rest is left alone while typing.
                if (initial() != before) { if (Profile.look(this@openProfile) == Profile.INITIAL) showPreview(); choices() }
            }
        })
        showPreview(); sayHello(false); choices()
        sheet.addView(preview, ui.lp(top = 8))
        sheet.addView(hello, ui.lp(top = 8))
        sheet.addView(name, ui.lp(top = 12))
        sheet.addView(colors, ui.lp(top = 12))
        sheet.addView(grid, ui.lp(top = 4))
        sheet.addView(ui.tertiary("Surprise me") {
            Profile.set(this, "avatar", Profile.LOOKS.indices.filter { it != Profile.look(this) }.random())
            Profile.set(this, "avatarColor", AvatarArt.backgrounds.indices.random())
            showPreview(); choices(); face?.greet()
        }, ui.lp(top = 8))
        val foot = d.window!!.decorView.findViewWithTag<LinearLayout>("footer")
        foot.visibility = View.VISIBLE
        foot.addView(ui.primary("Done") { d.dismiss() })
    }
    d.setOnDismissListener { render() }
}

internal fun MainActivity.pickPhoto() {
    val i = Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE)
    @Suppress("DEPRECATION")
    runCatching { startActivityForResult(i, 3) }.onFailure { notice("No app on this phone can pick a photo.") }
}
