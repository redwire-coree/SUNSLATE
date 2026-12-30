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

/** Save and, for existing items, Delete. Problems show inside the sheet, which stays open. */
internal fun MainActivity.actions(sheet: LinearLayout, d: Dialog, onDelete: (() -> Unit)?, onSave: () -> String?) {
    val problem = ui.error()
    sheet.addView(problem, ui.lp(top = 12))
    sheet.addView(ui.primary("Save") {
        val error = onSave()
        if (error == null) d.dismiss() else { problem.text = error; problem.visibility = View.VISIBLE; problem.requestRectangleOnScreen(android.graphics.Rect(0, 0, problem.width, ui.dp(120))) }
    }, ui.lp(top = 10))
    val row = ui.row()
    if (onDelete != null) row.addView(ui.destructive("Delete") {
        ui.confirm("Delete this?", "It is removed permanently.", "Delete") { _, c -> onDelete(); c.dismiss(); d.dismiss() }
    }, ui.lp(0, -2, 1f).apply { marginEnd = ui.dp(8) })
    row.addView(ui.tertiary("Cancel") { d.dismiss() }, ui.lp(0, -2, 1f))
    sheet.addView(row, ui.lp(top = 8))
    d.setCanceledOnTouchOutside(false)
}

internal fun MainActivity.askForNotifications() {
    if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
        requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
}

internal fun MainActivity.label(sheet: LinearLayout, text: String) = sheet.addView(ui.text(text, Type.LABEL, R.color.muted), ui.lp(top = 14))

/**
 * One form for everything you add. The switch at the top chooses task, event or habit;
 * editing an existing item shows its form without the switch.
 */
private fun MainActivity.editor(start: Int, t: Task?, e: Event?, h: Habit?, block: Boolean = false) {
    val adding = t == null && e == null && h == null
    val heading = if (adding) "Add" else if (t != null) "Edit task" else if (h != null) "Edit habit" else "Edit event"
    var first: EditText? = null
    val dialog = ui.sheet(heading) { sheet, d ->
        val form = ui.column()
        var typed = t?.title ?: e?.title ?: h?.name ?: ""
        var field: EditText? = null
        fun draw(kind: Int) {
            field?.let { typed = it.text.toString() }
            form.removeAllViews()
            val name = ui.input(listOf("What needs doing?", "What is happening?", "What do you want to repeat?")[kind], typed)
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
    // A new item starts with the keyboard up, so it is ready to type.
    first?.let { f ->
        f.requestFocus()
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        f.postDelayed({ getSystemService(android.view.inputmethod.InputMethodManager::class.java).showSoftInput(f, 0) }, 250)
    }
}

internal fun MainActivity.addNew() = editor(if (tab == "Habits") 2 else 0, null, null, null)
internal fun MainActivity.editTask(t: Task?) = editor(0, t, null, null)
internal fun MainActivity.editEvent(e: Event?, block: Boolean) = editor(1, null, e, null, block)
internal fun MainActivity.editHabit(h: Habit?) = editor(2, null, null, h)

private fun MainActivity.taskForm(form: LinearLayout, d: Dialog, name: EditText, t: Task?) {
    val today = LocalDate.now()
    var on: LocalDate? = if (t != null) t.day else newDate()
    val dates = ui.column()
    fun drawDates() {
        dates.removeAllViews()
        val row = mutableListOf<View>()
        fun chip(text: String, selected: Boolean, pick: () -> Unit) { row += ui.chip(text, selected, pick) }
        chip("Today", on == today) { on = today; drawDates() }
        chip("Tomorrow", on == today.plusDays(1)) { on = today.plusDays(1); drawDates() }
        val other = on?.takeIf { it != today && it != today.plusDays(1) }
        chip(other?.let { ui.date(it) } ?: "Pick date", other != null) {
            val from = on ?: today
            android.app.DatePickerDialog(this, { _, y, m, dd -> on = LocalDate.of(y, m + 1, dd); drawDates() },
                from.year, from.monthValue - 1, from.dayOfMonth).apply { datePicker.minDate = System.currentTimeMillis() - 1000 }.show()
        }
        chip("Someday", on == null) { on = null; drawDates() }
        dates.addView(ui.flow(row))
    }
    drawDates()
    label(form, "When")
    form.addView(dates, ui.lp(top = 6))
    val (timeView, time) = ui.timeField("Time", t?.start, true)
    form.addView(timeView, ui.lp(top = 8))

    val more = ui.column()
    val advanced = t != null && (t.priority >= 3 || t.due != null || t.notes.isNotEmpty() || t.repeat != Repeat.NONE || t.remind || t.duration != 30)
    more.visibility = if (advanced) View.VISIBLE else View.GONE
    lateinit var moreButton: TextView
    fun moreText() { moreButton.text = if (more.visibility == View.VISIBLE) "Fewer options" else "More options" }
    moreButton = ui.tertiary("") { more.visibility = if (more.visibility == View.VISIBLE) View.GONE else View.VISIBLE; moreText() }
    moreText()
    form.addView(moreButton, ui.lp(top = 8))

    val important = ui.toggle("Important", (t?.priority ?: 0) >= 3)
    more.addView(important, ui.lp(top = 4))
    val remind = ui.toggle("Remind me at that time", t?.remind ?: false)
    more.addView(remind, ui.lp(top = 4))
    label(more, "Repeat")
    val (repeatView, repeat) = ui.chips(REPEATS, t?.repeat?.ordinal ?: 0)
    more.addView(repeatView, ui.lp(top = 6))
    val durations = (listOf(15, 30, 60, 120) + (t?.duration ?: 30)).distinct().sorted()
    label(more, "How long")
    val (durationView, duration) = ui.chips(durations.map { "$it min" }, durations.indexOf(t?.duration ?: 30))
    more.addView(durationView, ui.lp(top = 6))
    val (dueView, due) = ui.dateField("Deadline", t?.due, true)
    more.addView(dueView, ui.lp(top = 14))
    more.addView(ui.text("Press and hold the deadline to remove it.", Type.LABEL, R.color.muted))
    val notes = ui.input("Notes", t?.notes ?: "", 2)
    more.addView(notes, ui.lp(top = 8))
    form.addView(more)

    actions(form, d, t?.let { { store.delete("tasks", it.id) } }) {
        val title = name.text.toString().trim()
        val start = time()
        val planned = on ?: if (start != null) today else null
        if (title.isEmpty()) return@actions "Give the task a title."
        if (remind.isChecked && start == null) return@actions "Add a time to be reminded."
        val minutes = durations[duration()]
        val was = t?.priority ?: 0
        val priority = if (important.isChecked == (was >= 3)) was else if (important.isChecked) 3 else 0
        val task = Task(t?.id ?: Store.newId(), title, notes.text.toString(), priority, due(), planned, start, minutes,
            Repeat.entries[repeat()], remind.isChecked, t?.doneOn, t?.created ?: today, t?.spawnedId)
        if (remind.isChecked) askForNotifications()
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
    val (repeatView, repeat) = ui.chips(REPEATS, e?.repeat?.ordinal ?: 0)
    form.addView(repeatView, ui.lp(top = 6))
    val remind = ui.toggle("Remind me", e?.remind ?: false)
    form.addView(remind, ui.lp(top = 8))
    if (e != null && e.repeat != Repeat.NONE) label(form, "Changes and deletion apply to the whole series.")
    actions(form, d, e?.let { { store.delete("events", it.id) } }) {
        val title = name.text.toString().trim()
        if (title.isEmpty()) return@actions "Give it a title."
        if (end()!! <= start()!!) return@actions "The end must be after the start."
        val event = Event(e?.id ?: Store.newId(), title, date()!!, start()!!, end()!!, Repeat.entries[repeat()], e?.block ?: block, remind.isChecked)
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
