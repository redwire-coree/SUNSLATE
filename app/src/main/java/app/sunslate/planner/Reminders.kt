package app.sunslate.planner

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

object Reminders {
    private const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

    private fun intent(c: Context, key: String) =
        Intent(c, ReminderReceiver::class.java).setData(Uri.parse("sunslate://reminder/$key"))

    private fun millis(day: LocalDate, minute: Int) =
        LocalDateTime.of(day, LocalTime.of(minute / 60, minute % 60)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    /** Cancels what was scheduled and schedules the next future alarm of each item, one per identity. */
    fun sync(c: Context, s: Snapshot) {
        val alarms = c.getSystemService(AlarmManager::class.java)
        val prefs = c.getSharedPreferences("reminders", Context.MODE_PRIVATE)
        prefs.getStringSet("keys", emptySet())!!.forEach {
            alarms.cancel(PendingIntent.getBroadcast(c, 0, intent(c, it), FLAGS))
        }
        val now = System.currentTimeMillis()
        val keys = mutableSetOf<String>()
        fun set(key: String, at: Long, title: String, taskId: String?) {
            if (at <= now) return
            val i = intent(c, key).putExtra("title", title).putExtra("task", taskId)
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, PendingIntent.getBroadcast(c, 0, i, FLAGS))
            keys += key
        }
        s.tasks.filter { it.remind && it.doneOn == null && it.day != null && it.start != null }
            .forEach { set("t/${it.id}", millis(it.day!!, it.start!!), it.title, it.id) }
        val today = LocalDate.now()
        s.events.filter { it.remind }.forEach { e ->
            val from: LocalDate = if (e.day.isAfter(today)) e.day else today
            (0L..8L).map { from.plusDays(it) }.firstOrNull { e.occursOn(it) && millis(it, e.start) > now }
                ?.let { set("e/${e.id}", millis(it, e.start), e.title, null) }
        }
        prefs.edit().putStringSet("keys", keys).apply()
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val manager = c.getSystemService(NotificationManager::class.java)
        val tag = i.data?.toString() ?: return
        val taskId = i.getStringExtra("task")
        val pending = goAsync()
        if (i.action == "done" && taskId != null) {
            manager.cancel(tag, 1)
            Store.get(c).setDone(taskId, true) { pending.finish() }
            return
        }
        manager.createNotificationChannel(NotificationChannel("reminders", "Reminders", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(c, "reminders").setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(i.getStringExtra("title")).setContentText("Starting now")
            .setContentIntent(open).setAutoCancel(true)
        if (taskId != null) {
            val done = Intent(c, ReminderReceiver::class.java).setData(i.data).setAction("done").putExtra("task", taskId)
            n.addAction(Notification.Action.Builder(null, "Mark done",
                PendingIntent.getBroadcast(c, 1, done, PendingIntent.FLAG_IMMUTABLE)).build())
        }
        runCatching { manager.notify(tag, 1, n.build()) }
        Store.get(c).write({ pending.finish() }) // queues the next repeat
    }
}

class SystemReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val pending = goAsync()
        Store.get(c).write({ pending.finish() })
    }
}
