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
    body.addView(ui.item("Name", prefs.getString("name", "")!!.ifEmpty { "Not set" }) {
        ui.sheet("Your name") { sheet, d ->
            val name = ui.input("Preferred name", prefs.getString("name", "")!!)
            sheet.addView(name, ui.lp(top = 14))
            sheet.addView(ui.primary("Save") { prefs.edit().putString("name", name.text.toString().trim()).apply(); d.dismiss(); render() }, ui.lp(top = 16))
        }
    })
    body.addView(ui.section("Planning"))
    body.addView(ui.item("Working hours", "${ui.clock(workStart)} – ${ui.clock(workEnd)}") {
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
    body.addView(ui.item("Notes", "Quick things to remember") { go("Notes") })
    body.addView(ui.section("Reminders"))
    val manager = getSystemService(NotificationManager::class.java)
    body.addView(ui.item("Notifications", if (manager.areNotificationsEnabled()) "Allowed" else "Off · reminders cannot appear. Tap to change") {
        startActivity(Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(AndroidSettings.EXTRA_APP_PACKAGE, packageName))
    })
    body.addView(ui.text("Reminders can arrive a few minutes late, especially with battery saving on.", Type.SUPPORT, R.color.muted), ui.lp(top = 8))
    body.addView(ui.section("Feedback"))
    fun switch(label: String, key: String, on: Boolean) = body.addView(ui.toggle(label, on).apply {
        setOnCheckedChangeListener { _, checked -> prefs.edit().putBoolean(key, checked).apply(); Feedback.load(this@settings) }
    }, ui.lp(top = 8))
    switch("Vibrate on taps", "haptics", Feedback.haptics)
    switch("Sound when a task is completed", "sound", Feedback.sound)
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
