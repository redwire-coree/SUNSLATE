package app.sunslate.planner

import android.app.Dialog
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView

private val CATEGORIES = listOf("Faces", "Face", "Hair", "Eyes", "Brows", "Mouth", "Beard", "Glasses", "Extras", "Clothes", "Background")

/**
 * The avatar studio. The face and name stay at the top while the choices scroll underneath,
 * and every choice is shown as your own face wearing it. Changes apply at once.
 */
internal fun MainActivity.openProfile() {
    if (ui.showing("studio") != null) return
    val d = Dialog(this, R.style.App)
    var category = 0
    val past = ArrayList<Pair<Int, String>>() // earlier faces, for Undo: look and parts
    var backdrop = Profile.color(this)

    val stage = FrameLayout(this)
    var face: AvatarView? = null
    val hello = ui.text("", Type.STRONG).apply { gravity = Gravity.CENTER; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
    val tabs = ui.row()
    val panel = ui.column().apply { setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(24)) }
    val list = ScrollView(this).apply { addView(panel); isVerticalScrollBarEnabled = false }
    lateinit var undo: View
    // Each entry repaints one choice in place, so picking never rebuilds the grid.
    val refresh = ArrayList<() -> Unit>()

    fun name() = prefs.getString("name", "")!!
    fun ring(width: Int, color: Int) = GradientDrawable().apply { shape = GradientDrawable.OVAL; setStroke(ui.dp(width), color) }

    fun showFace(pop: Boolean) {
        backdrop = Profile.color(this)
        stage.removeAllViews()
        val v = AvatarView(this, Profile.look(this), backdrop, initialOf(name()), alive = true)
        v.contentDescription = "Your avatar"
        v.setOnClickListener { Feedback.tap(v); v.greet() }
        stage.addView(v, FrameLayout.LayoutParams(ui.dp(118), ui.dp(118), Gravity.CENTER))
        if (pop && Motion.on) { v.scaleX = 0.86f; v.scaleY = 0.86f; v.animate().scaleX(1f).scaleY(1f).setDuration(340).setInterpolator(Motion.spring).start() }
        face = v
        val tint = GradientDrawable().apply { setColor(AvatarArt.backgrounds[backdrop]); alpha = 46; cornerRadius = ui.dp(28).toFloat() }
        stage.background = tint
    }

    fun sayHello(typed: Boolean) {
        hello.text = if (name().isEmpty()) "What should I call you?" else "${greeting()}, ${name()}!"
        if (typed && Motion.on) { hello.scaleX = 1.05f; hello.scaleY = 1.05f; hello.animate().scaleX(1f).scaleY(1f).setDuration(240).setInterpolator(Motion.spring).start() }
    }

    fun changed(greet: Boolean = true) {
        // The preview is kept when only the parts changed, so it keeps blinking instead of restarting.
        val v = face
        if (v != null && Profile.look(this) == Profile.CUSTOM && v.tag == Profile.CUSTOM && backdrop == Profile.color(this)) {
            v.parts = Profile.parts(this)
            if (Motion.on) { v.scaleX = 0.94f; v.scaleY = 0.94f; v.animate().scaleX(1f).scaleY(1f).setDuration(300).setInterpolator(Motion.spring).start() }
        } else showFace(true)
        face?.tag = Profile.look(this)
        if (greet) face?.greet()
        refresh.forEach { it() }
        undo.visibility = if (past.isEmpty()) View.INVISIBLE else View.VISIBLE
    }

    fun remember() {
        past += Profile.look(this) to (Profile.parts(this).joinToString(",") + ";" + Profile.color(this))
        if (past.size > 30) past.removeAt(0)
    }

    fun choose(part: Int, value: Int) {
        val next = Profile.parts(this)
        if (next[part] == value && Profile.look(this) != Profile.PHOTO && Profile.look(this) != Profile.INITIAL) return
        remember()
        next[part] = value
        Profile.build(this, next)
        changed()
    }

    fun heading(text: String) = panel.addView(ui.text(text, Type.STRONG), ui.lp(top = 10))

    fun grid(cells: List<View>) = cells.chunked(4).forEach { four ->
        val row = ui.row()
        four.forEach { row.addView(LinearLayout(this).apply { gravity = Gravity.CENTER; setPadding(0, ui.dp(6), 0, ui.dp(6)); addView(it, LinearLayout.LayoutParams(ui.dp(70), ui.dp(70))) }, ui.lp(0, -2, 1f)) }
        repeat(4 - four.size) { row.addView(View(this), ui.lp(0, 1, 1f)) }
        panel.addView(row)
    }

    /** One choice, drawn as the current face with that single thing changed. */
    fun option(label: String, part: Int, value: Int): View {
        val v = AvatarView(this, Profile.CUSTOM, Profile.color(this), "")
        var shade = Profile.color(this)
        val holder = FrameLayout(this).apply { contentDescription = label; isClickable = true; isFocusable = true }
        holder.addView(v, FrameLayout.LayoutParams(-1, -1).apply { setMargins(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4)) })
        // Eyes, brows and mouths are shown close up; face shapes without anything that hides the outline.
        when (part) {
            Profile.EYES, Profile.BROWS, Profile.GLASSES -> { v.zoom = 1.9f; v.focusY = 46f }
            Profile.MOUTH, Profile.BEARD -> { v.zoom = 1.8f; v.focusY = 61f }
        }
        fun update() {
            val mine = Profile.parts(this)
            holder.isSelected = mine[part] == value && Profile.look(this) != Profile.PHOTO && Profile.look(this) != Profile.INITIAL
            holder.foreground = if (holder.isSelected) Chosen(ui.color(R.color.accent), ui.dp(3).toFloat()) else null
            v.parts = mine.also {
                it[part] = value
                if (part == Profile.SHAPE) { it[Profile.BEARD] = 0; it[Profile.GLASSES] = 0; it[Profile.EXTRA] = 0 }
            }
        }
        update(); refresh += ::update
        holder.setOnClickListener { Feedback.tap(holder); choose(part, value) }
        Motion.pressable(holder, 0.9f)
        return holder
    }

    fun swatches(title: String, colours: IntArray, names: List<String>?, current: () -> Int, pick: (Int) -> Unit) {
        heading(title)
        colours.toList().chunked(5).forEachIndexed { line, five ->
            val row = ui.row()
            five.forEachIndexed { at, tint ->
                val i = line * 5 + at
                val dot = View(this).apply { contentDescription = names?.get(i)?.let { "$it background" } ?: "$title ${i + 1}" }
                fun update() {
                    dot.background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL; setColor(tint)
                        setStroke(ui.dp(if (current() == i) 4 else 1), ui.color(if (current() == i) R.color.ink else R.color.line))
                    }
                }
                update(); refresh += ::update
                dot.setOnClickListener { Feedback.tap(dot); pick(i) }
                Motion.pressable(dot, 0.85f)
                row.addView(LinearLayout(this).apply { gravity = Gravity.CENTER; addView(dot, LinearLayout.LayoutParams(ui.dp(42), ui.dp(42))) }, LinearLayout.LayoutParams(0, ui.dp(52), 1f))
            }
            repeat(5 - five.size) { row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f)) }
            panel.addView(row)
        }
    }

    fun partColours(title: String, part: Int, colours: IntArray) = swatches(title, colours, null, { Profile.parts(this)[part] }) { choose(part, it) }
    fun partGrid(names: List<String>, part: Int) = grid(names.indices.map { option(names[it], part, it) })

    fun ready() {
        val all = AvatarArt.presetNames.indices + Profile.INITIAL + Profile.PHOTO
        grid(all.map { i ->
            val view: View = when (i) {
                Profile.PHOTO -> ui.text("My\nphoto", Type.LABEL, R.color.accent_text).apply { gravity = Gravity.CENTER; background = ui.shape(ui.color(R.color.accent_soft), 40) }
                else -> AvatarView(this, i, Profile.color(this), initialOf(name()))
            }
            view.contentDescription = when (i) { Profile.PHOTO -> "Use my photo"; Profile.INITIAL -> "My initial"; else -> AvatarArt.presetNames[i] }
            fun update() { view.foreground = if (Profile.look(this) == i) Chosen(ui.color(R.color.accent), ui.dp(3).toFloat()) else null }
            update(); refresh += ::update
            view.setOnClickListener {
                Feedback.tap(view)
                if (i == Profile.PHOTO) { d.dismiss(); pickPhoto() } else { remember(); Profile.set(this, "avatar", i); changed() }
            }
            Motion.pressable(view, 0.9f)
            view
        })
    }

    fun draw() {
        panel.removeAllViews(); refresh.clear()
        val hat = Profile.parts(this)[Profile.HAIR] in 12..15
        when (category) {
            0 -> ready()
            1 -> { partColours("Skin tone", Profile.SKIN, AvatarArt.skins); heading("Face shape"); partGrid(AvatarArt.shapeNames, Profile.SHAPE) }
            2 -> {
                partColours("Hair colour", Profile.HAIR_COLOR, AvatarArt.hairs)
                if (hat) partColours("Headwear colour", Profile.HAT_COLOR, AvatarArt.cloths)
                heading("Style"); partGrid(AvatarArt.hairNames, Profile.HAIR)
            }
            3 -> { partColours("Eye colour", Profile.EYE_COLOR, AvatarArt.eyeColors); heading("Shape"); partGrid(AvatarArt.eyeNames, Profile.EYES) }
            4 -> partGrid(AvatarArt.browNames, Profile.BROWS)
            5 -> partGrid(AvatarArt.mouthNames, Profile.MOUTH)
            6 -> partGrid(AvatarArt.beardNames, Profile.BEARD)
            7 -> partGrid(AvatarArt.glassesNames, Profile.GLASSES)
            8 -> partGrid(AvatarArt.extraNames, Profile.EXTRA)
            9 -> { partColours("Clothes colour", Profile.TOP_COLOR, AvatarArt.cloths); heading("Style"); partGrid(AvatarArt.topNames, Profile.TOP) }
            else -> {
                swatches("Colour", AvatarArt.backgrounds, AvatarArt.backgroundNames, { Profile.color(this) }) {
                    remember(); Profile.set(this, "avatarColor", it); changed(); draw()
                }
                heading("Pattern"); partGrid(AvatarArt.patternNames, Profile.PATTERN)
            }
        }
        list.scrollTo(0, 0)
        if (Motion.on) {
            panel.alpha = 0f; panel.translationY = ui.dp(18).toFloat()
            panel.animate().alpha(1f).translationY(0f).setDuration(Motion.BASE).setInterpolator(Motion.enter).start()
        }
    }

    val chips = CATEGORIES.mapIndexed { i, title ->
        ui.text(title, Type.LABEL).apply {
            gravity = Gravity.CENTER
            minHeight = ui.dp(40)
            setPadding(ui.dp(16), 0, ui.dp(16), 0)
            isClickable = true; isFocusable = true
            Motion.pressable(this, 0.92f)
        }
    }
    fun paintChips() = chips.forEachIndexed { i, chip ->
        chip.isSelected = i == category
        chip.background = ui.shape(ui.color(if (i == category) R.color.accent else R.color.accent_soft), 20)
        chip.setTextColor(ui.color(if (i == category) R.color.on_accent else R.color.accent_text))
    }
    chips.forEachIndexed { i, chip ->
        chip.setOnClickListener {
            if (category != i) { Feedback.tap(chip); category = i; paintChips(); draw() }
            // Keep the chosen tab towards the middle, so the next ones are in reach.
            (tabs.parent as? HorizontalScrollView)?.let { it.smoothScrollTo(chip.left - (it.width - chip.width) / 2, 0) }
        }
        tabs.addView(chip, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = ui.dp(8) })
    }
    paintChips()

    undo = ui.tertiary("Undo") {
        val (look, saved) = past.removeLastOrNull() ?: return@tertiary
        val (parts, shade) = saved.split(';')
        Profile.build(this, parts.split(',').map { it.toInt() }.toIntArray())
        Profile.set(this, "avatar", look)
        Profile.set(this, "avatarColor", shade.toInt())
        changed(greet = false); draw()
    }
    val surprise = ui.tertiary("Surprise me") {
        remember()
        val sizes = Profile.sizes
        val next = IntArray(sizes.size) { (0 until sizes[it]).random() }
        // Keep extras occasional, so a surprise looks like a person and not everything at once.
        for (part in listOf(Profile.BEARD, Profile.GLASSES, Profile.EXTRA, Profile.PATTERN)) if ((0..2).random() != 0) next[part] = 0
        Profile.build(this, next)
        Profile.set(this, "avatarColor", AvatarArt.backgrounds.indices.random())
        changed(); draw()
    }

    val input = ui.input("Your name", name()).apply {
        gravity = Gravity.CENTER
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PERSON_NAME or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        imeOptions = EditorInfo.IME_ACTION_DONE
        filters = arrayOf(InputFilter.LengthFilter(18))
    }
    input.setOnEditorActionListener { v, _, _ ->
        v.clearFocus()
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(v.windowToken, 0)
        face?.greet()
        true
    }
    // While typing, the big preview steps aside so the keyboard does not crowd the screen.
    input.setOnFocusChangeListener { _, focused -> stage.visibility = if (focused) View.GONE else View.VISIBLE }
    input.addTextChangedListener(object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
        override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
        override fun afterTextChanged(s: Editable) {
            val before = initialOf(name())
            prefs.edit().putString("name", s.toString().trim()).apply()
            sayHello(true)
            if (initialOf(name()) != before && Profile.look(this@openProfile) == Profile.INITIAL) showFace(false)
        }
    })

    val top = ui.column().apply {
        setPadding(ui.dp(16), ui.dp(10), ui.dp(16), 0)
        addView(ui.row().apply {
            addView(ui.title("Your avatar"), ui.lp(0, -2, 1f))
            addView(ui.primary("Done") { d.dismiss() }, LinearLayout.LayoutParams(ui.dp(96), -2))
        })
        addView(stage, ui.lp(-1, ui.dp(134), top = 6))
        addView(hello, ui.lp(top = 6))
        addView(input, ui.lp(top = 6))
        addView(ui.row().apply {
            addView(undo, ui.lp(0, -2, 1f))
            addView(surprise, ui.lp(0, -2, 1f))
        })
        addView(HorizontalScrollView(this@openProfile).apply { addView(tabs); isHorizontalScrollBarEnabled = false }, ui.lp(top = 4))
    }
    val page = ui.column().apply {
        setBackgroundColor(ui.color(R.color.bg))
        addView(top)
        addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
        setOnApplyWindowInsetsListener { v, insets ->
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
                v.setPadding(i.left, i.top, i.right, i.bottom)
            } else @Suppress("DEPRECATION") {
                v.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            }
            insets
        }
    }
    d.setContentView(page, ViewGroup.LayoutParams(-1, -1))
    showFace(true); face?.tag = Profile.look(this); sayHello(false); undo.visibility = View.INVISIBLE; draw()
    d.setOnDismissListener { render() }
    ui.track("studio", d)
    d.show()
    d.window?.setLayout(-1, -1)
    d.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN)
}

/** A ring round the chosen face with a small tick on its shoulder. */
private class Chosen(private val colour: Int, private val line: Float) : android.graphics.drawable.Drawable() {
    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    override fun draw(canvas: android.graphics.Canvas) {
        val w = bounds.width().toFloat()
        val r = w / 2f - line / 2f
        paint.style = android.graphics.Paint.Style.STROKE; paint.strokeWidth = line; paint.color = colour
        canvas.drawCircle(w / 2f, bounds.height() / 2f, r, paint)
        val x = w * 0.83f
        val y = bounds.height() * 0.83f
        val dot = w * 0.15f
        paint.style = android.graphics.Paint.Style.FILL
        canvas.drawCircle(x, y, dot, paint)
        paint.style = android.graphics.Paint.Style.STROKE; paint.color = android.graphics.Color.WHITE
        paint.strokeCap = android.graphics.Paint.Cap.ROUND
        canvas.drawLine(x - dot * 0.45f, y, x - dot * 0.1f, y + dot * 0.35f, paint)
        canvas.drawLine(x - dot * 0.1f, y + dot * 0.35f, x + dot * 0.48f, y - dot * 0.32f, paint)
    }
    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(filter: android.graphics.ColorFilter?) { paint.colorFilter = filter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
}
