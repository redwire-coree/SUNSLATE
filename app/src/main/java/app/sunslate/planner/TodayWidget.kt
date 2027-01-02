package app.sunslate.planner

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import app.sunslate.planner.core.Glance
import app.sunslate.planner.core.Planner
import java.time.LocalDate

/** Today on the home screen: progress, the next few things, and a tap to finish them. */
class TodayWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        val store = Store.get(c)
        store.write({ pending.finish() })
    }

    override fun onReceive(c: Context, i: Intent) {
        if (i.action != TICK) return super.onReceive(c, i)
        // Both changes only ever finish something, so a double tap cannot undo it.
        val id = i.data?.lastPathSegment ?: return
        val pending = goAsync()
        val store = Store.get(c)
        if (i.data?.host == "habit") store.write({ pending.finish() }) { db ->
            db.insertWithOnConflict("habit_log", null, ContentValues().apply {
                put("habit_id", id); put("day", LocalDate.now().toEpochDay())
            }, SQLiteDatabase.CONFLICT_IGNORE)
        } else store.setDone(id, true) { pending.finish() }
    }

    companion object {
        private const val TICK = "app.sunslate.planner.TICK"
        private val ROWS = intArrayOf(R.id.row1, R.id.row2, R.id.row3, R.id.row4)
        private val TICKS = intArrayOf(R.id.tick1, R.id.tick2, R.id.tick3, R.id.tick4)
        private val TITLES = intArrayOf(R.id.title1, R.id.title2, R.id.title3, R.id.title4)
        private val NOTES = intArrayOf(R.id.note1, R.id.note2, R.id.note3, R.id.note4)

        fun refresh(c: Context, s: Snapshot) {
            val manager = AppWidgetManager.getInstance(c) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(c, TodayWidget::class.java))
            if (ids.isNotEmpty()) manager.updateAppWidget(ids, views(c, s))
        }

        private fun views(c: Context, s: Snapshot): RemoteViews {
            val v = RemoteViews(c.packageName, R.layout.widget_today)
            val glance = Glance.today(s.tasks, s.habits, LocalDate.now())
            val h24 = android.text.format.DateFormat.is24HourFormat(c)
            v.setTextViewText(R.id.progress, if (glance.total == 0) "A free day" else "${glance.done} of ${glance.total} done")
            v.setProgressBar(R.id.bar, glance.total.coerceAtLeast(1), glance.done, false)
            ROWS.indices.forEach { n ->
                val row = glance.rows.getOrNull(n)
                v.setViewVisibility(ROWS[n], when { row != null -> View.VISIBLE; glance.rows.isEmpty() -> View.GONE; else -> View.INVISIBLE })
                if (row == null) return@forEach
                v.setTextViewText(TITLES[n], row.title)
                val note = when { row.late -> "Late"; row.minute != null -> Planner.clock(row.minute, h24); row.habit -> "Habit"; else -> "" }
                v.setTextViewText(NOTES[n], note)
                v.setContentDescription(TICKS[n], "Finish ${row.title}")
                val tick = Intent(c, TodayWidget::class.java).setAction(TICK)
                    .setData(Uri.parse("sunslate://${if (row.habit) "habit" else "task"}/${row.id}"))
                v.setOnClickPendingIntent(TICKS[n], PendingIntent.getBroadcast(c, 0, tick, PendingIntent.FLAG_IMMUTABLE))
            }
            v.setViewVisibility(R.id.rest, if (glance.rows.isEmpty()) View.VISIBLE else View.GONE)
            v.setTextViewText(R.id.rest, if (glance.total == 0) "Tap + to plan something." else "All done. Enjoy the rest of your day.")
            fun open(action: String) = PendingIntent.getActivity(c, action.hashCode(),
                Intent(c, MainActivity::class.java).setAction(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
            v.setOnClickPendingIntent(R.id.widget, open(Intent.ACTION_MAIN))
            v.setOnClickPendingIntent(R.id.plus, open(MainActivity.ADD))
            return v
        }
    }
}
