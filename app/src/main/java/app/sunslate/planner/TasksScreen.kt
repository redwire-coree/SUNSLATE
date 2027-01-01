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

internal fun MainActivity.tasks() {
    header("Tasks", "${store.data.tasks.count { it.doneOn == null }} open · ${store.data.tasks.count { it.doneOn != null }} done", back = true)
    val search = ui.input("Search titles and notes", query)
    body.addView(search, ui.lp(top = 12))
    val list = ui.column()
    fun fill() {
        list.removeAllViews()
        val today = LocalDate.now()
        val chosen = TaskFilter.entries[filter.coerceIn(TaskFilter.entries.indices)]
        val shown = store.data.tasks.filter { t ->
            chosen.matches(t, today) && (query.isEmpty() || t.title.contains(query, true) || t.notes.contains(query, true))
        }
        if (shown.isEmpty()) list.addView(ui.empty("No tasks here", "Try another filter or search.",
            if (store.data.tasks.isEmpty()) R.drawable.art_tasks else R.drawable.art_search))
        shown.take(200).forEach { list.addView(taskRow(it)) }
        if (shown.size > 200) list.addView(ui.text("Showing 200 of ${shown.size}. Search to narrow the list.", Type.SUPPORT, R.color.muted))
    }
    val (chips, _) = ui.chips(TaskFilter.entries.map { it.label }, filter) { filter = it; fill() }
    body.addView(chips, ui.lp(top = 10))
    body.addView(list)
    search.addTextChangedListener(object : android.text.TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
        override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { query = s.toString(); fill() }
        override fun afterTextChanged(s: android.text.Editable?) = Unit
    })
    fill()
    // A data change redraws the screen; keep the cursor where the person was typing.
    search.setOnFocusChangeListener { _, has -> searching = has }
    if (searching) search.post { search.requestFocus(); search.setSelection(search.text.length) }
}
