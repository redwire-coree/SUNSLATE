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
import android.app.NotificationManager
import android.app.UiModeManager
import android.provider.Settings as AndroidSettings

internal fun MainActivity.settings() {
    header("Settings", back = true)
    body.addView(ui.section("You"))
    body.addView(ui.item("Profile", prefs.getString("name", "")!!.ifEmpty { "Add your name" } + " · your face and colour") { openProfile() })
    body.addView(ui.section("Planning"))
    body.addView(ui.item("Working hours", "${ui.clock(workStart)} – ${ui.clock(workEnd)} · used by Plan my day") {
        ui.sheet("Working hours") { sheet, d ->
            val (from, getFrom) = ui.timeField("From", workStart, false)
            val (to, getTo) = ui.timeField("To", workEnd, false)
            sheet.addView(from, ui.lp(top = 14))
            sheet.addView(to, ui.lp(top = 8))
            val problem = ui.error()
            sheet.addView(problem, ui.lp(top = 10))
            sheet.addView(ui.primary("Save") {
                if (getTo()!! <= getFrom()!!) { problem.text = "The end must be after the start."; problem.visibility = View.VISIBLE }
                else { prefs.edit().putInt("workStart", getFrom()!!).putInt("workEnd", getTo()!!).apply(); d.dismiss(); render() }
            }, ui.lp(top = 16))
        }
    })
    val monday = prefs.getBoolean("mondayFirst", true)
    body.addView(ui.item("Week starts on", if (monday) "Monday" else "Sunday") { prefs.edit().putBoolean("mondayFirst", !monday).apply(); render() })
    if (Build.VERSION.SDK_INT >= 31) {
        body.addView(ui.section("Appearance"))
        body.addView(ui.item("Theme", "System, light or dark") {
            ui.sheet("Theme") { sheet, d ->
                listOf("System", "Light", "Dark").forEachIndexed { i, label ->
                    sheet.addView(ui.item(label, "") {
                        d.dismiss()
                        getSystemService(UiModeManager::class.java).setApplicationNightMode(i)
                    })
                }
            }
        })
    }
    body.addView(ui.section("Extras"))
    val widgets = getSystemService(android.appwidget.AppWidgetManager::class.java)
    if (widgets?.isRequestPinAppWidgetSupported == true)
        body.addView(ui.item("Home screen widget", "See today and tick things off without opening the app") {
            widgets.requestPinAppWidget(android.content.ComponentName(this, TodayWidget::class.java), null, null)
        })
    body.addView(ui.item("Notes", "Quick things to remember") { go("Notes") })
    body.addView(ui.section("Notifications"))
    val manager = getSystemService(NotificationManager::class.java)
    body.addView(ui.item("Permission", if (manager.areNotificationsEnabled()) "Allowed" else "Blocked · nothing can reach you. Tap to allow",
        highlight = !manager.areNotificationsEnabled()) { openNotificationSettings() })
    fun change(edit: android.content.SharedPreferences.Editor.() -> Unit) { prefs.edit().apply(edit).apply(); store.write(); render() }
    fun daily(title: String, purpose: String, on: String, at: String, standard: Int) {
        val enabled = prefs.getBoolean(on, true)
        val minute = prefs.getInt(at, standard)
        val card = ui.card().apply { setPadding(ui.dp(20), ui.dp(12), ui.dp(20), ui.dp(14)) }
        card.addView(ui.toggle(title, enabled).apply {
            setOnCheckedChangeListener { _, checked -> change { putBoolean(on, checked) } }
        })
        card.addView(ui.text(purpose, Type.SUPPORT, R.color.muted))
        if (enabled) card.addView(ui.button("At ${ui.clock(minute)} · change") {
            ui.pickTime(title, minute) { change { putInt(at, it) } }
        }, ui.lp(top = 10))
        body.addView(card, ui.lp(top = 12))
    }
    daily("Morning plan", "What today holds, including deadlines.", "morning", "morningAt", 8 * 60)
    daily("Evening check", "What is still open before the day ends.", "evening", "eveningAt", 21 * 60)
    body.addView(ui.text("Remind me before a task or event", Type.STRONG), ui.lp(top = 18))
    val leads = listOf(0, 10, 30)
    body.addView(Segmented(this, listOf("On time", "10 min", "30 min"), leads.indexOf(prefs.getInt("remindEarly", 0)).coerceAtLeast(0)) {
        prefs.edit().putInt("remindEarly", leads[it]).apply(); store.write()
    }, ui.lp(top = 8))
    body.addView(ui.button("Send a test notification") {
        askForNotifications()
        Reminders.show(this, "test", "This is how Sunslate reminds you", "With its own chime.", null, null)
        if (!manager.areNotificationsEnabled()) notice("Allow notifications first.")
    }, ui.lp(top = 14))
    body.addView(ui.text("Reminders can arrive a few minutes late, especially with battery saving on.", Type.SUPPORT, R.color.muted), ui.lp(top = 8))

    body.addView(ui.section("Sound and touch"))
    val feel = ui.card().apply { setPadding(ui.dp(20), ui.dp(8), ui.dp(20), ui.dp(12)) }
    body.addView(feel, ui.lp(top = 12))
    fun switch(label: String, key: String, on: Boolean) = feel.addView(ui.toggle(label, on).apply {
        setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean(key, checked).apply(); Feedback.load(this@settings)
            if (checked && key == "sound") postDelayed({ Feedback.completed(this@settings) }, 300)
        }
    }, ui.lp(top = 8))
    switch("Sounds when you finish things", "sound", Feedback.sound)
    switch("Vibrate on taps", "haptics", Feedback.haptics)
    body.addView(ui.item("Reminder sound", "Choose another tone in Android settings") {
        Reminders.channels(this)
        startActivity(Intent(AndroidSettings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(AndroidSettings.EXTRA_APP_PACKAGE, packageName).putExtra(AndroidSettings.EXTRA_CHANNEL_ID, "due"))
    })
    body.addView(ui.section("Your data"))
    body.addView(ui.item("Export backup", "Save everything as a JSON file") { pickFile(Intent.ACTION_CREATE_DOCUMENT, 1) })
    body.addView(ui.item("Restore backup", "Replace current data with a JSON backup") { pickFile(Intent.ACTION_OPEN_DOCUMENT, 2) })
    body.addView(ui.section("About"))
    body.addView(ui.item("Font licences", "Cabinet Grotesk and Switzer by Indian Type Foundry") {
        ui.sheet("Font licences") { sheet, _ ->
            listOf("cabinet-grotesk", "switzer").forEach { name ->
                val text = runCatching { assets.open("licenses/$name.txt").use { it.readBytes().decodeToString() } }.getOrDefault("Licence file missing.")
                sheet.addView(ui.text(text, Type.SUPPORT, R.color.muted), ui.lp(top = 14))
            }
        }
    })
    val mark = LogoMark(this)
    val word = Wordmark(this, 400, centered = true)
    body.addView(ui.card().apply {
        gravity = Gravity.CENTER_HORIZONTAL
        addView(mark, LinearLayout.LayoutParams(ui.dp(120), ui.dp(112)))
        addView(word, LinearLayout.LayoutParams(-1, ui.dp(46)))
        addView(ui.text("Tap to watch the sunrise", Type.LABEL, R.color.muted).apply { gravity = Gravity.CENTER }, ui.lp(top = 14))
        contentDescription = "Sunslate logo"
        isClickable = true; isFocusable = true
        setOnClickListener { mark.play(); word.play() }
        setOnLongClickListener { go("Gallery"); true }
        Motion.pressable(this, 0.97f)
    }, ui.lp(top = 24))
    body.addView(ui.text("Version ${packageManager.getPackageInfo(packageName, 0).versionName} · No account, no tracking, no network access. " +
        "Your phone's own backup service may copy app data.", Type.SUPPORT, R.color.muted).apply { gravity = Gravity.CENTER }, ui.lp(top = 8))
}

internal fun MainActivity.pickFile(action: String, request: Int) {
    val i = Intent(action).addCategory(Intent.CATEGORY_OPENABLE).setType(if (request == 1) "application/json" else "*/*")
        .putExtra(Intent.EXTRA_TITLE, "sunslate-backup-${LocalDate.now()}.json")
    @Suppress("DEPRECATION") startActivityForResult(i, request)
}

internal fun MainActivity.openNotificationSettings() {
    startActivity(Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(AndroidSettings.EXTRA_APP_PACKAGE, packageName))
}
