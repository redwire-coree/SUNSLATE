package app.sunslate.planner

import android.view.View

/** A living reference of the component library, in the current theme and font size. */
internal fun MainActivity.gallery() {
    header("Components", "The building blocks of Sunslate.", back = true)
    fun section(name: String, vararg views: View) {
        body.addView(ui.section(name))
        views.forEach { body.addView(it, ui.lp(top = 8)) }
    }
    section("Logo", LogoMark(this).apply { minimumHeight = ui.dp(140); setOnClickListener { play() } },
        Wordmark(this, centered = true).apply { minimumHeight = ui.dp(56); setOnClickListener { play() } })
    section("Buttons",
        ui.primary("Primary") { notice("Primary tapped") },
        ui.button("Secondary") { notice("Secondary tapped") },
        ui.tertiary("Tertiary") { notice("Tertiary tapped") },
        ui.destructive("Destructive") {
            ui.confirm("Delete this?", "A sample confirmation. Nothing is removed.", "Delete") { _, d -> d.dismiss() }
        },
        ui.primary("Disabled") {}.apply { isEnabled = false },
        ui.button("") {}.also { ui.busy(it, "Loading…") },
    )
    section("Inputs",
        ui.input("Empty field"),
        ui.input("Field", "Filled field"),
        ui.error().apply { text = "Give the task a title."; visibility = View.VISIBLE },
        ui.toggle("Switch", true),
        ui.chips(listOf("Selected", "Choice", "A much longer choice", "Another"), 0).first,
    )
    section("Rows",
        ui.item("Open task", "9:00 AM · High priority", false) {},
        ui.item("Completed task", "", true) {},
        ui.item("Needs attention", "Reschedule · yesterday", false, highlight = true) {},
    )
    section("Choices and time",
        Segmented(this, listOf("Task", "Event", "Habit"), 0) {},
        ui.timeField("Time", 9 * 60, true).first,
    )
    section("Messages",
        ui.button("Show a message") { notice("Saved.") },
        ui.button("Show undo") { notice("Task completed", "Undo") {} },
    )
    section("Empty states",
        ui.empty("Today", "Nothing for today yet.", R.drawable.art_today),
        ui.empty("Tasks", "No tasks here.", R.drawable.art_tasks),
        ui.empty("Plan", "Nothing to place.", R.drawable.art_plan),
        ui.empty("Habits", "Start with one.", R.drawable.art_habits),
        ui.empty("Progress", "Nothing to measure.", R.drawable.art_progress),
        ui.empty("Notes", "No notes yet.", R.drawable.art_notes),
        ui.empty("Free day", "Nothing planned.", R.drawable.art_free),
        ui.empty("Search", "No matches.", R.drawable.art_search),
    )
}
