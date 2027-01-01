package app.sunslate.planner

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import app.sunslate.planner.core.Digest
import app.sunslate.planner.core.Planner
import android.net.Uri
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

object Reminders {
    private const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    private const val DUE = "due"      // item reminders, with Sunslate's own chime
    private const val DAILY = "daily"  // morning and evening summaries

    private fun intent(c: Context, key: String) =
        Intent(c, ReminderReceiver::class.java).setData(Uri.parse("sunslate://reminder/$key"))

    private fun millis(day: LocalDate, minute: Int) =
        LocalDateTime.of(day, LocalTime.of(minute / 60, minute % 60)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun settings(c: Context) = c.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private fun state(c: Context) = c.getSharedPreferences("reminders", Context.MODE_PRIVATE)

    fun channels(c: Context) {
        val manager = c.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(DUE, "Task and event reminders", NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(Uri.parse("android.resource://${c.packageName}/${R.raw.chime}"),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build())
            enableVibration(true)
        })
        manager.createNotificationChannel(NotificationChannel(DAILY, "Morning and evening summary", NotificationManager.IMPORTANCE_DEFAULT))
        manager.deleteNotificationChannel("reminders") // replaced by the channel with its own sound
    }

    /** Cancels what was scheduled and schedules the next future alarm of each item, one per identity. */
    fun sync(c: Context, s: Snapshot) {
        val alarms = c.getSystemService(AlarmManager::class.java)
        val state = state(c)
        state.getStringSet("keys", emptySet())!!.forEach {
            alarms.cancel(PendingIntent.getBroadcast(c, 0, intent(c, it), FLAGS))
        }
        val now = System.currentTimeMillis()
        val prefs = settings(c)
        val h24 = android.text.format.DateFormat.is24HourFormat(c)
        val early = prefs.getInt("remindEarly", 0)
        val rang = state.getStringSet("rang", emptySet())!!
        val keys = mutableSetOf<String>()
        fun alarm(key: String, at: Long, extras: Intent.() -> Unit) {
            val i = intent(c, key).apply(extras)
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, PendingIntent.getBroadcast(c, 0, i, FLAGS))
            keys += key
        }
        /** Rings [early] minutes ahead, or at the start when that moment has already gone. */
        fun item(key: String, start: Long, minute: Int, title: String, taskId: String?): Boolean {
            val stamp = "$key@$start"
            if (start <= now || stamp in rang) return false
            val ahead = start - early * 60_000L
            val lead = if (ahead > now) early else 0
            alarm(key, if (ahead > now) ahead else start) {
                putExtra("title", title); putExtra("task", taskId); putExtra("stamp", stamp)
                putExtra("text", (if (lead > 0) "Starts in $lead min" else "Starting now") + " · " + Planner.clock(minute, h24))
            }
            return true
        }
        s.tasks.filter { it.remind && it.doneOn == null && it.day != null && it.start != null && millis(it.day!!, it.start!!) > now }
            .sortedBy { millis(it.day!!, it.start!!) }.take(200)
            .forEach { item("t/${it.id}", millis(it.day!!, it.start!!), it.start, it.title, it.id) }
        val today = LocalDate.now()
        s.events.filter { it.remind }.take(200).forEach { e ->
            val from: LocalDate = if (e.day.isAfter(today)) e.day else today
            (0L..8L).map { from.plusDays(it) }.firstOrNull { e.occursOn(it) && item("e/${e.id}", millis(it, e.start), e.start, e.title, null) }
        }
        fun daily(kind: String, on: String, at: String, standard: Int) {
            if (!prefs.getBoolean(on, true)) return
            val minute = prefs.getInt(at, standard)
            var next = millis(today, minute)
            if (next <= now) next = millis(today.plusDays(1), minute)
            alarm("daily/$kind", next) { putExtra("daily", kind) }
        }
        if (prefs.getBoolean("onboarded", false)) {
            daily("morning", "morning", "morningAt", 8 * 60)
            daily("evening", "evening", "eveningAt", 21 * 60)
        }
        state.edit().putStringSet("keys", keys)
            .putStringSet("rang", rang.filter { it.substringAfterLast('@').toLong() > now - 86_400_000L }.toSet()).apply()
    }

    fun rang(c: Context, stamp: String) {
        val state = state(c)
        state.edit().putStringSet("rang", state.getStringSet("rang", emptySet())!! + stamp).apply()
    }

    fun snooze(c: Context, key: Uri, title: String, taskId: String) {
        val i = Intent(c, ReminderReceiver::class.java).setData(Uri.parse("$key/snooze"))
            .putExtra("title", title).putExtra("task", taskId).putExtra("text", "Snoozed reminder")
        c.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,
            System.currentTimeMillis() + 10 * 60_000L, PendingIntent.getBroadcast(c, 0, i, FLAGS))
    }

    /** Rings when a focus session ends, even with the app closed. Null cancels it. */
    fun focusAlarm(c: Context, at: Long?, title: String = "") {
        val alarms = c.getSystemService(AlarmManager::class.java)
        val i = intent(c, "focus").putExtra("title", "Focus time is up").putExtra("text", title)
        val pending = PendingIntent.getBroadcast(c, 0, i, FLAGS)
        if (at == null) alarms.cancel(pending) else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
    }

    private fun builder(c: Context, channel: String, title: String, text: String) =
        Notification.Builder(c, channel).setSmallIcon(R.drawable.ic_stat).setColor(c.getColor(R.color.accent))
            .setContentTitle(title).setContentText(text).setAutoCancel(true)
            .setLargeIcon(android.graphics.drawable.Icon.createWithResource(c, R.mipmap.ic_launcher))
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))

    fun show(c: Context, tag: String, title: String, text: String, key: Uri?, taskId: String?) {
        channels(c)
        val n = builder(c, DUE, title, text)
        if (taskId != null && key != null) {
            fun action(name: String, label: String, code: Int) {
                val i = Intent(c, ReminderReceiver::class.java).setData(key).setAction(name)
                    .putExtra("task", taskId).putExtra("title", title)
                n.addAction(Notification.Action.Builder(null, label,
                    PendingIntent.getBroadcast(c, code, i, FLAGS)).build())
            }
            action("done", "Mark done", 1)
            action("snooze", "In 10 min", 2)
        }
        runCatching { c.getSystemService(NotificationManager::class.java).notify(tag, 1, n.build()) }
    }

    fun summary(c: Context, kind: String, s: Snapshot) {
        channels(c)
        val today = LocalDate.now()
        val message = if (kind == "morning") Digest.morning(s.tasks, s.events, s.habits, today, android.text.format.DateFormat.is24HourFormat(c))
            else Digest.evening(s.tasks, s.habits, today) ?: return
        val n = builder(c, DAILY, message.title, message.lines.joinToString("\n")).build()
        runCatching { c.getSystemService(NotificationManager::class.java).notify("daily/$kind", 1, n) }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val manager = c.getSystemService(NotificationManager::class.java)
        val key = i.data ?: return
        val tag = key.toString().removeSuffix("/snooze")
        val taskId = i.getStringExtra("task")
        val title = i.getStringExtra("title") ?: ""
        val pending = goAsync()
        val store = Store.get(c)
        val daily = i.getStringExtra("daily")
        when {
            daily != null -> store.write({ Reminders.summary(c, daily, store.data); pending.finish() })
            i.action == "done" && taskId != null -> {
                manager.cancel(tag, 1)
                store.setDone(taskId, true) { pending.finish() }
            }
            i.action == "snooze" && taskId != null -> {
                manager.cancel(tag, 1)
                Reminders.snooze(c, Uri.parse(tag), title, taskId)
                pending.finish()
            }
            else -> {
                i.getStringExtra("stamp")?.let { Reminders.rang(c, it) }
                store.write({
                    // Something finished or deleted since it was scheduled stays quiet.
                    if (taskId == null || store.data.tasks.any { it.id == taskId && it.doneOn == null })
                        Reminders.show(c, tag, title, i.getStringExtra("text") ?: "Starting now", Uri.parse(tag), taskId)
                    pending.finish()
                })
            }
        }
    }
}

class SystemReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val pending = goAsync()
        Store.get(c).write({ pending.finish() })
    }
}
