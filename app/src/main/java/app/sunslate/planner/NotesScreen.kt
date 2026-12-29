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

internal fun MainActivity.notes() {
    header("Notes", back = true)
    if (store.data.notes.isEmpty()) show(ui.empty("No notes yet", "Capture a thought in a few seconds.", R.drawable.art_notes, "New note") { editNote(null) }, "nonotes", 16)
    else body.addView(ui.button("New note") { editNote(null) }, ui.lp(top = 12))
    store.data.notes.forEach { n ->
        show(ui.item(n.body.lineSequence().first().take(60), n.body.lineSequence().drop(1).joinToString(" ").take(80)) { editNote(n) }, "n" + n.id)
    }
}
