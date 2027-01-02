package app.sunslate.planner

import android.app.Dialog
import android.content.Intent
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.*
import app.sunslate.planner.core.*
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import android.Manifest
import android.content.pm.PackageManager

/** Cancel, Delete and Save stay in a bar under the form. Problems show there too, and the sheet stays open. */
internal fun MainActivity.actions(sheet: LinearLayout, d: Dialog, onDelete: (() -> Unit)?, onSave: () -> String?) {
    val foot = d.window!!.decorView.findViewWithTag<LinearLayout>("footer")
    foot.removeAllViews()
    foot.visibility = View.VISIBLE
    val problem = ui.error()
    foot.addView(problem)
    val row = ui.row()
    row.addView(ui.tertiary("Cancel") { d.dismiss() }, ui.lp(0, -2, 1f))
    if (onDelete != null) row.addView(ui.destructive("Delete") {
        ui.confirm("Delete this?", "It is removed permanently.", "Delete") { _, c -> onDelete(); c.dismiss(); d.dismiss() }
    }, ui.lp(0, -2, 1f).apply { marginStart = ui.dp(8) })
    row.addView(ui.primary("Save") {
        val error = onSave()
        if (error == null) d.dismiss() else { problem.text = error; problem.visibility = View.VISIBLE }
    }, ui.lp(0, -2, 1.6f).apply { marginStart = ui.dp(8) })
    foot.addView(row, ui.lp(top = 4))
    d.setCanceledOnTouchOutside(false)
}

internal fun MainActivity.askForNotifications() {
    if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
        requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
}

internal fun MainActivity.label(sheet: LinearLayout, text: String) = sheet.addView(ui.text(text, Type.STRONG), ui.lp(top = 18))

/**
 * One form for everything you add. The switch at the top chooses task, event or habit;
 * editing an existing item shows its form without the switch.
 */
private fun MainActivity.editor(start: Int, t: Task?, e: Event?, h: Habit?, block: Boolean = false, prefill: String = "") {
    val adding = t == null && e == null && h == null
    val heading = if (adding) "Add" else if (t != null) "Edit task" else if (h != null) "Edit habit" else "Edit event"
    var first: EditText? = null
    val dialog = ui.sheet(heading) { sheet, d ->
        val form = ui.column()
        var typed = t?.title ?: e?.title ?: h?.name ?: prefill
        var field: EditText? = null
        fun draw(kind: Int) {
            field?.let { typed = it.text.toString() }
            form.removeAllViews()
            val name = ui.input(listOf("What needs doing?", "What is happening?", "What do you want to repeat?")[kind], typed)
            name.textSize = 20f
            name.typeface = resources.getFont(R.font.ui_medium)
            field = name
            form.addView(name, ui.lp(top = 14))
            when (kind) {
                0 -> taskForm(form, d, name, t)
                1 -> eventForm(form, d, name, e, block)
                else -> habitForm(form, d, name, h)
            }
            for (i in 1 until form.childCount) Motion.rise(form.getChildAt(i), i)
        }
        if (adding) sheet.addView(Segmented(this, listOf("Task", "Event", "Habit"), start) { draw(it) }, ui.lp(top = 14))
        sheet.addView(form)
        draw(start)
        if (adding) first = field
    }
    thinType(dialog)
    // A new item starts with the keyboard up, so it is ready to type.
    first?.let { f ->
        f.requestFocus()
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        f.postDelayed({ getSystemService(android.view.inputmethod.InputMethodManager::class.java).showSoftInput(f, 0) }, 250)
    }
}

internal fun MainActivity.addNew() = editor(if (tab == "Habits") 2 else 0, null, null, null)
/** A new task starting with text from elsewhere, cut to one tidy line. */
internal fun MainActivity.addTask(text: String) =
    editor(0, null, null, null, prefill = text.lineSequence().firstOrNull().orEmpty().take(200))
internal fun MainActivity.editTask(t: Task?) = editor(0, t, null, null)
internal fun MainActivity.editEvent(e: Event?, block: Boolean) = editor(1, null, e, null, block)
internal fun MainActivity.editHabit(h: Habit?) = editor(2, null, null, h)

private val DAY_CHOICES = listOf("Today", "Tomorrow")

/** Picks a date no earlier than today. Cancelling leaves the earlier choice showing. */
private fun MainActivity.pickDate(start: LocalDate?, onPick: (LocalDate) -> Unit, onCancel: () -> Unit) {
    val from = start ?: LocalDate.now()
    android.app.DatePickerDialog(this, { _, y, m, dd -> onPick(LocalDate.of(y, m + 1, dd)) },
        from.year, from.monthValue - 1, from.dayOfMonth).apply {
        datePicker.minDate = System.currentTimeMillis() - 1000
        setOnCancelListener { onCancel() }
    }.show()
}

private fun MainActivity.taskForm(form: LinearLayout, d: Dialog, name: EditText, t: Task?) {
    val today = LocalDate.now()
    if (t == null) {
        val understood = ui.text("Try typing: Call mom tomorrow 5pm", Type.SUPPORT, R.color.accent_text)
        form.addView(understood, ui.lp(top = 6))
        name.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable) {
                val q = QuickAdd.parse(s.toString(), today)
                val parts = listOfNotNull(
                    q.day?.let { if (it == today) "Today" else if (it == today.plusDays(1)) "Tomorrow" else ui.date(it) },
                    q.start?.let { "${ui.clock(it)}, with a reminder" },
                )
                understood.text = if (parts.isEmpty()) "Try typing: Call mom tomorrow 5pm" else "✓ Will set: " + parts.joinToString(" · ")
            }
        })
        if (name.text.isNotEmpty()) name.setText(name.text)
    }
    if (t != null && t.doneOn == null && Rules.canComplete(t, today))
        form.addView(ui.button("Start focus") { d.dismiss(); openFocus(t) }, ui.lp(top = 10))
    var on: LocalDate? = if (t != null) t.day else newDate()
    val dates = ui.column()
    var shownDay = -1
    fun drawDates() {
        dates.removeAllViews()
        val other = on?.takeIf { it != today && it != today.plusDays(1) }
        val selected = when (on) { today -> 0; today.plusDays(1) -> 1; null -> 3; else -> 2 }
        val labels = DAY_CHOICES + (other?.let { it.format(DateTimeFormatter.ofPattern("d MMM")) } ?: "Date") + "Later"
        dates.addView(Segmented(this, labels, selected, if (shownDay < 0) selected else shownDay) { i ->
            when (i) {
                0 -> { on = today; drawDates() }
                1 -> { on = today.plusDays(1); drawDates() }
                2 -> pickDate(on, { on = it; drawDates() }, { drawDates() })
                else -> { on = null; drawDates() }
            }
        })
        shownDay = selected
    }
    drawDates()
    label(form, "When")
    form.addView(dates, ui.lp(top = 8))
    val remind = ui.toggle("Remind me", t?.remind ?: false)
    remind.visibility = if (t?.start != null) View.VISIBLE else View.GONE
    var hadTime = t?.start != null
    val (timeView, time) = ui.timeField("Time", t?.start, true) {
        // Choosing a time for the first time turns the reminder on; that is why people set one.
        if (it != null && !hadTime) remind.isChecked = true
        if (it == null) remind.isChecked = false
        hadTime = it != null
        remind.visibility = if (it != null) View.VISIBLE else View.GONE
    }
    form.addView(timeView, ui.lp(top = 12))
    form.addView(remind, ui.lp(top = 4))

    label(form, "Deadline")
    var due: LocalDate? = t?.due
    val deadline = ui.column()
    var shownDue = -1
    fun drawDue() {
        deadline.removeAllViews()
        val other = due?.takeIf { it != today && it != today.plusDays(1) }
        val selected = when (due) { null -> 0; today -> 1; today.plusDays(1) -> 2; else -> 3 }
        val labels = listOf("None") + DAY_CHOICES + (other?.let { it.format(DateTimeFormatter.ofPattern("d MMM")) } ?: "Date")
        deadline.addView(Segmented(this, labels, selected, if (shownDue < 0) selected else shownDue) { i ->
            when (i) {
                0 -> { due = null; drawDue() }
                1 -> { due = today; drawDue() }
                2 -> { due = today.plusDays(1); drawDue() }
                else -> pickDate(due, { due = it; drawDue() }, { drawDue() })
            }
        })
        due?.let {
            val left = java.time.temporal.ChronoUnit.DAYS.between(today, it)
            val words = when { left < 0 -> "${-left} days overdue"; left == 0L -> "Due today"; left == 1L -> "Due tomorrow"; else -> "$left days left" }
            deadline.addView(ui.text(words, Type.SUPPORT, if (left <= 0) R.color.warn else R.color.accent_text), ui.lp(top = 6))
        }
        shownDue = selected
    }
    drawDue()
    form.addView(deadline, ui.lp(top = 8))

    val more = ui.column()
    val advanced = t != null && (t.priority >= 3 || t.notes.isNotEmpty() || t.repeat != Repeat.NONE || t.duration != 30)
    more.visibility = if (advanced) View.VISIBLE else View.GONE
    lateinit var moreButton: TextView
    fun moreText() { moreButton.text = if (more.visibility == View.VISIBLE) "Fewer options" else "More options" }
    moreButton = ui.tertiary("") {
        if (Motion.on) android.transition.TransitionManager.beginDelayedTransition(form.rootView as android.view.ViewGroup)
        more.visibility = if (more.visibility == View.VISIBLE) View.GONE else View.VISIBLE; moreText()
    }
    moreText()
    form.addView(moreButton, ui.lp(top = 12))

    val important = ui.toggle("Important", (t?.priority ?: 0) >= 3)
    more.addView(important, ui.lp(top = 4))
    label(more, "Repeat")
    var repeat = t?.repeat?.ordinal ?: 0
    more.addView(Segmented(this, REPEATS, repeat) { repeat = it }, ui.lp(top = 8))
    val durations = (listOf(15, 30, 60, 120) + (t?.duration ?: 30)).distinct().sorted()
    label(more, "How long")
    var length = durations.indexOf(t?.duration ?: 30)
    more.addView(Segmented(this, durations.map { if (it % 60 == 0) "${it / 60} h" else "$it m" }, length) { length = it }, ui.lp(top = 8))
    val notes = ui.input("Notes", t?.notes ?: "", 2)
    more.addView(notes, ui.lp(top = 16))
    form.addView(more)

    actions(form, d, t?.let { { store.delete("tasks", it.id) } }) {
        val typed = name.text.toString().trim()
        val quick = if (t == null) QuickAdd.parse(typed, today) else null
        val title = quick?.title ?: typed
        val start = quick?.start ?: time()
        val planned = quick?.day ?: on ?: if (start != null) today else null
        val reminding = remind.isChecked || quick?.start != null
        if (title.isEmpty()) return@actions "Give the task a title."
        if (reminding && start == null) return@actions "Add a time to be reminded."
        val minutes = durations[length]
        val was = t?.priority ?: 0
        val priority = if (important.isChecked == (was >= 3)) was else if (important.isChecked) 3 else 0
        val task = Task(t?.id ?: Store.newId(), title, notes.text.toString(), priority, due, planned, start, minutes,
            Repeat.entries[repeat], reminding, t?.doneOn, t?.created ?: today, t?.spawnedId)
        if (reminding) askForNotifications()
        val others = Planner.busy(planned ?: today, store.data.tasks.filter { it.id != task.id }, store.data.events)
        if (start != null && task.doneOn == null && Planner.conflicts(Slot(start, start + minutes), others) > 0) notice("Saved. It overlaps something else.")
        store.save(task)
        null
    }
}

private fun MainActivity.eventForm(form: LinearLayout, d: Dialog, name: EditText, e: Event?, block: Boolean) {
    val (dayView, date) = ui.dateField("Date", e?.day ?: newDate(), false, fromToday = e == null)
    val (startView, start) = ui.timeField("Starts", e?.start ?: 9 * 60, false)
    val (endView, end) = ui.timeField("Ends", e?.end ?: 10 * 60, false)
    form.addView(dayView, ui.lp(top = 10))
    form.addView(startView, ui.lp(top = 8))
    form.addView(endView, ui.lp(top = 8))
    label(form, "Repeat")
    var repeat = e?.repeat?.ordinal ?: 0
    form.addView(Segmented(this, REPEATS, repeat) { repeat = it }, ui.lp(top = 8))
    val remind = ui.toggle("Remind me", e?.remind ?: true)
    form.addView(remind, ui.lp(top = 8))
    if (e != null && e.repeat != Repeat.NONE) label(form, "Changes and deletion apply to the whole series.")
    actions(form, d, e?.let { { store.delete("events", it.id) } }) {
        val title = name.text.toString().trim()
        if (title.isEmpty()) return@actions "Give it a title."
        if (end()!! <= start()!!) return@actions "The end must be after the start."
        val event = Event(e?.id ?: Store.newId(), title, date()!!, start()!!, end()!!, Repeat.entries[repeat], e?.block ?: block, remind.isChecked)
        if (remind.isChecked) askForNotifications()
        val others = Planner.busy(event.day, store.data.tasks, store.data.events.filter { it.id != event.id })
        if (Planner.conflicts(Slot(event.start, event.end), others) > 0) notice("Saved. It overlaps something else.")
        store.save(event)
        null
    }
}

private fun MainActivity.habitForm(form: LinearLayout, d: Dialog, name: EditText, h: Habit?) {
    var mask = h?.maskOn(LocalDate.now()) ?: 127
    label(form, "Which days")
    val days = ui.column()
    fun draw() {
        days.removeAllViews()
        days.addView(ui.flow(listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun").mapIndexed { i, text ->
            ui.chip(text, mask and (1 shl i) != 0) { mask = mask xor (1 shl i); draw() }
        }))
    }
    draw()
    form.addView(days, ui.lp(top = 6))
    actions(form, d, h?.let { { store.delete("habits", it.id) } }) {
        val title = name.text.toString().trim()
        if (title.isEmpty()) return@actions "Give the habit a name."
        if (mask == 0) return@actions "Choose at least one day."
        store.saveHabit(h?.id ?: Store.newId(), title, mask, h?.created ?: LocalDate.now())
        null
    }
}

/** Notes save automatically when the sheet closes or the app is backgrounded. */
internal fun MainActivity.editNote(n: Note?) {
    val id = n?.id ?: Store.newId()
    var deleted = false
    val dialog = ui.sheet("Note") { sheet, d ->
        val text = ui.input("Write here", n?.body ?: "", 6)
        sheet.addView(text, ui.lp(top = 14))
        saveOpenNote = { if (!deleted && (n != null || text.text.isNotBlank())) store.saveNote(id, text.text.toString()) }
        sheet.addView(ui.primary("Done") { d.dismiss() }, ui.lp(top = 16))
        if (n != null) sheet.addView(ui.destructive("Delete note") {
            deleted = true
            store.delete("notes", id)
            d.dismiss()
            notice("Note deleted", "Undo") { store.saveNote(id, n.body) }
        }, ui.lp(top = 8))
    }
    dialog.setOnDismissListener { saveOpenNote?.invoke(); saveOpenNote = null }
}

/** The add and edit forms use smaller, thinner lettering. Parts drawn later are caught before they show. */
private fun MainActivity.thinType(dialog: Dialog) {
    val root = dialog.window!!.decorView
    val done = java.util.Collections.newSetFromMap(java.util.WeakHashMap<View, Boolean>())
    val light = Type.face(this, R.font.ui_light)
    fun thin(v: View) {
        if (v is TextView && done.add(v)) {
            v.typeface = light
            if (v is FitText) v.base *= 0.86f
            v.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, v.textSize * 0.86f)
        }
        if (v is android.view.ViewGroup) for (i in 0 until v.childCount) thin(v.getChildAt(i))
    }
    thin(root)
    root.viewTreeObserver.addOnPreDrawListener { thin(root); true }
}
