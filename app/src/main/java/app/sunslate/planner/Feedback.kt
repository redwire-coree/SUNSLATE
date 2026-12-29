package app.sunslate.planner

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import android.view.HapticFeedbackConstants
import android.view.View

/** Touch and sound feedback. Vibration follows the system setting too; sound is off unless chosen. */
object Feedback {
    var haptics = true
        private set
    var sound = false
        private set
    private var pool: SoundPool? = null
    private var chime = 0

    fun load(c: Context) {
        val p = c.getSharedPreferences("settings", Context.MODE_PRIVATE)
        haptics = p.getBoolean("haptics", true)
        sound = p.getBoolean("sound", false)
        if (sound && pool == null) pool = SoundPool.Builder().setMaxStreams(1).setAudioAttributes(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
        ).build().also { chime = it.load(c.applicationContext, R.raw.done, 1) }
    }

    fun tap(v: View) { if (haptics) v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY) }

    /** Plays only when the ringer is on, so silent and vibrate modes stay quiet. */
    fun completed(c: Context) {
        if (sound && c.getSystemService(AudioManager::class.java).ringerMode == AudioManager.RINGER_MODE_NORMAL)
            pool?.play(chime, 0.7f, 0.7f, 1, 0, 1f)
    }
}
