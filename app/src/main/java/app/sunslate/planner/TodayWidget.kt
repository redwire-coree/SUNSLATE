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
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import app.sunslate.planner.core.Glance
import app.sunslate.planner.core.Planner
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Today on the home screen: progress, a scrolling list of what is left, tap to finish, and Undo. */
class TodayWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        Store.get(c).write({ pending.finish() })
    }

    override fun onReceive(c: Context, i: Intent) {
        if (i.action != TICK && i.action != UNDO) return super.onReceive(c, i)
        val last = c.getSharedPreferences(LAST, Context.MODE_PRIVATE)
        val undo = i.action == UNDO
        val id = (if (undo) last.getString("id", null) else i.getStringExtra("id")) ?: return
        val habit = if (undo) last.getBoolean("habit", false) else i.getBooleanExtra("habit", false)
        if (undo) last.edit().clear().apply()
        else last.edit().putString("id", id).putBoolean("habit", habit).putString("title", i.getStringExtra("title"))
            .putLong("at", System.currentTimeMillis()).apply()
        val pending = goAsync()
        val store = Store.get(c)
        val done = { pending.finish() }
        // Tick only ever finishes and Undo only ever reopens, so a double tap changes nothing more.
        if (!habit) store.setDone(id, !undo, done)
        else store.write(done) { db ->
            val day = LocalDate.now().toEpochDay()
            if (undo) db.delete("habit_log", "habit_id=? AND day=?", arrayOf(id, day.toString()))
            else db.insertWithOnConflict("habit_log", null, ContentValues().apply { put("habit_id", id); put("day", day) },
                SQLiteDatabase.CONFLICT_IGNORE)
        }
    }

    companion object {
        private const val TICK = "app.sunslate.planner.TICK"
        private const val UNDO = "app.sunslate.planner.UNDO"
        private const val LAST = "widget"
        private const val UNDO_FOR = 10 * 60_000L

        fun refresh(c: Context, s: Snapshot) {
            val manager = AppWidgetManager.getInstance(c) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(c, TodayWidget::class.java))
            if (ids.isEmpty()) return
            ids.forEach { manager.updateAppWidget(it, views(c, s, it)) }
            @Suppress("DEPRECATION") manager.notifyAppWidgetViewDataChanged(ids, R.id.list)
        }

        private fun views(c: Context, s: Snapshot, widget: Int): RemoteViews {
            val v = RemoteViews(c.packageName, R.layout.widget_today)
            val today = LocalDate.now()
            val glance = Glance.today(s.tasks, s.habits, today)
            v.setTextViewText(R.id.date, today.format(DateTimeFormatter.ofPattern("EEEE, d MMM")))
            v.setTextViewText(R.id.progress, when {
                glance.total == 0 -> "A free day"
                glance.done == glance.total -> "All done!"
                else -> "${glance.done} of ${glance.total} done"
            })
            v.setProgressBar(R.id.bar, glance.total.coerceAtLeast(1), glance.done, false)

            val list = Intent(c, WidgetList::class.java).setData(Uri.parse("sunslate://widget/$widget"))
            @Suppress("DEPRECATION") v.setRemoteAdapter(R.id.list, list)
            v.setEmptyView(R.id.list, R.id.rest)
            v.setTextViewText(R.id.rest, if (glance.total == 0) "Nothing planned.\nTap + to add something." else "Everything is done.\nEnjoy the rest of your day.")
            // The list fills in the task; Android needs this one template to be changeable.
            val tick = Intent(c, TodayWidget::class.java).setAction(TICK)
            v.setPendingIntentTemplate(R.id.list, PendingIntent.getBroadcast(c, 1, tick,
                PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)))

            val last = c.getSharedPreferences(LAST, Context.MODE_PRIVATE)
            val recent = System.currentTimeMillis() - last.getLong("at", 0) < UNDO_FOR
            v.setViewVisibility(R.id.undo, if (recent) View.VISIBLE else View.GONE)
            if (recent) {
                v.setTextViewText(R.id.undone, "Done: ${last.getString("title", "")}")
                v.setOnClickPendingIntent(R.id.undo, PendingIntent.getBroadcast(c, 2,
                    Intent(c, TodayWidget::class.java).setAction(UNDO), PendingIntent.FLAG_IMMUTABLE))
            }

            fun open(action: String) = PendingIntent.getActivity(c, action.hashCode(),
                Intent(c, MainActivity::class.java).setAction(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
            v.setOnClickPendingIntent(R.id.head, open(Intent.ACTION_MAIN))
            v.setOnClickPendingIntent(R.id.rest, open(Intent.ACTION_MAIN))
            v.setOnClickPendingIntent(R.id.plus, open(MainActivity.ADD))
            return v
        }
    }
}

/** Feeds the scrolling list. */
class WidgetList : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory {
        val c = applicationContext
        return object : RemoteViewsFactory {
            private var rows = emptyList<Glance.Row>()
            override fun onCreate() = Unit
            override fun onDataSetChanged() {
                runCatching { Store.get(c).snapshot() }.onSuccess { rows = Glance.today(it.tasks, it.habits, LocalDate.now()).rows }
            }
            override fun onDestroy() = Unit
            override fun getCount() = rows.size
            override fun getViewTypeCount() = 1
            override fun getLoadingView(): RemoteViews? = null
            override fun hasStableIds() = true
            override fun getItemId(position: Int) = rows.getOrNull(position)?.id?.hashCode()?.toLong() ?: 0L

            override fun getViewAt(position: Int): RemoteViews {
                val v = RemoteViews(c.packageName, R.layout.widget_row)
                val row = rows.getOrNull(position) ?: return v
                val h24 = android.text.format.DateFormat.is24HourFormat(c)
                v.setTextViewText(R.id.title, row.title)
                val note = when {
                    row.daysLate == 1 -> "Since yesterday"
                    row.daysLate > 1 -> "${row.daysLate} days late"
                    row.minute != null -> Planner.clock(row.minute, h24)
                    row.habit -> "Daily habit"
                    else -> "Today"
                }
                v.setTextViewText(R.id.note, note)
                v.setTextColor(R.id.note, c.getColor(if (row.daysLate > 0) R.color.warn else R.color.muted))
                v.setContentDescription(R.id.tick, "Finish ${row.title}")
                v.setOnClickFillInIntent(R.id.tick, Intent().putExtra("id", row.id).putExtra("habit", row.habit).putExtra("title", row.title))
                return v
            }
        }
    }
}
