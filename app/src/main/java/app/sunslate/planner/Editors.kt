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

internal fun MainActivity.editTask(t: Task?) {
    ui.sheet(if (t == null) "New task" else "Edit task") { sheet, d ->
        val name = ui.input("What needs doing?", t?.title ?: "")
        sheet.addView(name, ui.lp(top = 14))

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
                android.app.DatePickerDialog(this, { _, y, m, dd -> on = LocalDate.of(y, m + 1, dd); drawDates() }, from.year, from.monthValue - 1, from.dayOfMonth).show()
            }
            chip("Someday", on == null) { on = null; drawDates() }
            dates.addView(ui.flow(row))
        }
        drawDates()
        label(sheet, "When")
        sheet.addView(dates, ui.lp(top = 6))
        val (timeView, time) = ui.timeField("Start time", t?.start, true)
        sheet.addView(timeView, ui.lp(top = 8))

        val more = ui.column()
        val advanced = t != null && (t.priority > 0 || t.due != null || t.notes.isNotEmpty() || t.repeat != Repeat.NONE || t.remind || t.duration != 30)
        more.visibility = if (advanced) View.VISIBLE else View.GONE
        lateinit var moreButton: TextView
        fun moreText() { moreButton.text = if (more.visibility == View.VISIBLE) "Fewer options" else "More options" }
        moreButton = ui.button("") { more.visibility = if (more.visibility == View.VISIBLE) View.GONE else View.VISIBLE; moreText() }
        moreText()
        sheet.addView(moreButton, ui.lp(top = 8))

        val durations = (DURATIONS + (t?.duration ?: 30)).distinct().sorted()
        label(more, "How long")
        val (durationView, duration) = ui.chips(durations.map { "$it min" }, durations.indexOf(t?.duration ?: 30))
        more.addView(durationView, ui.lp(top = 6))
        label(more, "Priority")
        val (priorityView, priority) = ui.chips(PRIORITIES, t?.priority ?: 0)
        more.addView(priorityView, ui.lp(top = 6))
        label(more, "Repeat")
        val (repeatView, repeat) = ui.chips(REPEATS, t?.repeat?.ordinal ?: 0)
        more.addView(repeatView, ui.lp(top = 6))
        val (dueView, due) = ui.dateField("Deadline", t?.due, true)
        more.addView(dueView, ui.lp(top = 14))
        val notes = ui.input("Notes", t?.notes ?: "", 2)
        more.addView(notes, ui.lp(top = 8))
        val remind = ui.toggle("Remind me at the start time", t?.remind ?: false)
        more.addView(remind, ui.lp(top = 8))
        more.addView(ui.text("Long-press a time or deadline to clear it.", Type.LABEL, R.color.muted))
        sheet.addView(more)

        actions(sheet, d, t?.let { { store.delete("tasks", it.id) } }) {
            val title = name.text.toString().trim()
            val start = time()
            val planned = on ?: if (start != null) today else null
            if (title.isEmpty()) return@actions "Give the task a title."
            if (remind.isChecked && start == null) return@actions "A reminder needs a start time."
            val minutes = durations[duration()]
            val task = Task(t?.id ?: Store.newId(), title, notes.text.toString(), priority(), due(), planned, start, minutes,
                Repeat.entries[repeat()], remind.isChecked, t?.doneOn, t?.created ?: today, t?.spawnedId)
            if (remind.isChecked) askForNotifications()
            val others = Planner.busy(planned ?: today, store.data.tasks.filter { it.id != task.id }, store.data.events)
            if (start != null && task.doneOn == null && Planner.conflicts(Slot(start, start + minutes), others) > 0) notice("Saved. It overlaps another commitment.")
            store.save(task)
            null
        }
        if (t == null) {
            name.requestFocus()
            d.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        }
    }
}

internal fun MainActivity.editEvent(e: Event?, block: Boolean) {
    ui.sheet((if (e == null) "New " else "Edit ") + if (block) "time block" else "event") { sheet, d ->
        val name = ui.input(if (block) "What is this time for?" else "Event title", e?.title ?: "")
        sheet.addView(name, ui.lp(top = 14))
        val (dayView, date) = ui.dateField("Date", e?.day ?: newDate(), false)
        val (startView, start) = ui.timeField("Starts", e?.start ?: 9 * 60, false)
        val (endView, end) = ui.timeField("Ends", e?.end ?: 10 * 60, false)
        sheet.addView(dayView, ui.lp(top = 10))
        sheet.addView(startView, ui.lp(top = 8))
        sheet.addView(endView, ui.lp(top = 8))
        label(sheet, "Repeat")
        val (repeatView, repeat) = ui.chips(REPEATS, e?.repeat?.ordinal ?: 0)
        sheet.addView(repeatView, ui.lp(top = 6))
        val remind = ui.toggle("Remind me", e?.remind ?: false)
        sheet.addView(remind, ui.lp(top = 8))
        if (e != null && e.repeat != Repeat.NONE) label(sheet, "Changes and deletion apply to the whole series.")
        actions(sheet, d, e?.let { { store.delete("events", it.id) } }) {
            val title = name.text.toString().trim()
            if (title.isEmpty()) return@actions "Give it a title."
            if (end()!! <= start()!!) return@actions "The end must be after the start."
            val event = Event(e?.id ?: Store.newId(), title, date()!!, start()!!, end()!!, Repeat.entries[repeat()], block, remind.isChecked)
            if (remind.isChecked) askForNotifications()
            val others = Planner.busy(event.day, store.data.tasks, store.data.events.filter { it.id != event.id })
            if (Planner.conflicts(Slot(event.start, event.end), others) > 0) notice("Saved. It overlaps another commitment.")
            store.save(event)
            null
        }
    }
}

internal fun MainActivity.editHabit(h: Habit?) {
    ui.sheet(if (h == null) "New habit" else "Edit habit") { sheet, d ->
        val name = ui.input("Habit name", h?.name ?: "")
        sheet.addView(name, ui.lp(top = 14))
        var mask = h?.maskOn(LocalDate.now()) ?: 127
        label(sheet, "Days")
        val days = ui.column()
        fun draw() {
            days.removeAllViews()
            days.addView(ui.flow(listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun").mapIndexed { i, text ->
                ui.chip(text, mask and (1 shl i) != 0) { mask = mask xor (1 shl i); draw() }
            }))
        }
        draw()
        sheet.addView(days, ui.lp(top = 6))
        actions(sheet, d, h?.let { { store.delete("habits", it.id) } }) {
            val title = name.text.toString().trim()
            if (title.isEmpty()) return@actions "Give the habit a name."
            if (mask == 0) return@actions "Choose at least one day."
            store.saveHabit(h?.id ?: Store.newId(), title, mask, h?.created ?: LocalDate.now())
            null
        }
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
