package app.sunslate.planner

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.*

/** Three short steps. Everything is optional and can be changed later in Settings. */
class Onboarding(
    private val ui: Ui, private var step: Int, private var name: String, private var mondayFirst: Boolean,
    private val onStep: (Int) -> Unit, private val onDone: (String, Boolean) -> Unit,
) {
    val view = ScrollView(ui.c).apply { setBackgroundColor(ui.color(R.color.bg)); isFillViewport = true; isClickable = true }
    private var field: EditText? = null

    init { draw() }

    private fun draw() {
        val c: Context = ui.c
        val page = ui.column()
        page.addView(Waves(c), ui.lp(-1, ui.dp(190)))
        val body = ui.column().apply { setPadding(ui.dp(24), ui.dp(20), ui.dp(24), ui.dp(24)) }

        val dots = ui.row().apply { contentDescription = "Step ${step + 1} of 3" }
        for (i in 0..2) {
            dots.addView(ui.text(if (i < step) "✓" else "${i + 1}", Type.BUTTON, if (i <= step) R.color.on_accent else R.color.muted).apply {
                gravity = Gravity.CENTER
                background = ui.shape(ui.color(if (i <= step) R.color.accent else R.color.line), 17)
            }, ui.lp(ui.dp(34), ui.dp(34)))
            if (i < 2) dots.addView(View(c).apply { setBackgroundColor(ui.color(if (i < step) R.color.accent else R.color.line)) },
                ui.lp(0, ui.dp(2), 1f).apply { leftMargin = ui.dp(8); rightMargin = ui.dp(8) })
        }
        body.addView(ui.art(R.drawable.ic_wordmark).apply {
            scaleType = ImageView.ScaleType.FIT_START
            contentDescription = "Sunslate"
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        }, ui.lp(-1, ui.dp(30)))
        body.addView(dots, ui.lp(top = 18))

        val content = ui.column()
        when (step) {
            0 -> {
                content.addView(ui.text("Make your day feel lighter.", Type.DISPLAY))
                content.addView(ui.text("Sunslate keeps tasks, time and habits in one calm place, on your phone only.", Type.BODY, R.color.muted), ui.lp(top = 8))
                content.addView(ui.text("What should we call you? (optional)", Type.STRONG), ui.lp(top = 24))
                val f = ui.input("Your name", name)
                field = f
                content.addView(f, ui.lp(top = 8))
            }
            1 -> {
                content.addView(ui.text("When does your week start?", Type.DISPLAY))
                val (chips, _) = ui.chips(listOf("Monday", "Sunday"), if (mondayFirst) 0 else 1) { mondayFirst = it == 0 }
                content.addView(chips, ui.lp(top = 20))
            }
            else -> {
                content.addView(ui.text("Three things to know", Type.DISPLAY))
                listOf(
                    "+ adds anything" to "Tasks, events, habits and notes.",
                    "Plan shows your day" to "Ask for a suggested schedule. Nothing moves until you approve.",
                    "No account needed" to "Export a backup from Settings whenever you like.",
                ).forEach { (head, detail) ->
                    content.addView(ui.card().apply {
                        addView(ui.text(head, Type.SECTION))
                        addView(ui.text(detail, Type.SUPPORT, R.color.muted))
                    }, ui.lp(top = 10))
                }
            }
        }
        body.addView(content, ui.lp(top = 24))
        body.addView(View(c), ui.lp(-1, 0, 1f))
        body.addView(ui.primary(if (step == 2) "Start planning" else "Continue") {
            keepName()
            if (step == 2) onDone(name, mondayFirst) else { step++; onStep(step); draw() }
        }, ui.lp(top = 28))
        val foot = ui.row()
        if (step > 0) foot.addView(ui.button("Back") { step--; onStep(step); draw() }, ui.lp(0, -2, 1f).apply { marginEnd = ui.dp(8) })
        if (step < 2) foot.addView(ui.button("Skip setup") { keepName(); onDone(name, mondayFirst) }, ui.lp(0, -2, 1f))
        body.addView(foot, ui.lp(top = 10))
        page.addView(body, ui.lp(-1, 0, 1f))
        view.removeAllViews()
        view.addView(page)
        Motion.rise(content)
    }

    private fun keepName() { field?.let { name = it.text.toString().trim() }; field = null }
}
