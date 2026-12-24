package app.cricfy.ui

import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import app.cricfy.R

/** Short sounds and vibrations. Quiet when the phone is quiet, and never in the way of music. */
class Feel(private val c: Context) {
    enum class Sound(val res: Int) { Bat(R.raw.bat), Stumps(R.raw.stumps), Friends(R.raw.friends), Whoosh(R.raw.whoosh), Coin(R.raw.coin), Stamp(R.raw.stamp), Cheer(R.raw.cheer) }
    @Volatile var soundOn = true
    @Volatile var vibrationOn = true

    private val audio = c.getSystemService(AudioManager::class.java)
    private val nm = c.getSystemService(NotificationManager::class.java)
    private val vibrator: Vibrator? = c.getSystemService(Vibrator::class.java)?.takeIf { it.hasVibrator() }
    // "Sonification" follows the ringer switch, and asks for no audio focus, so music plays on.
    private val pool by lazy {
        SoundPool.Builder().setMaxStreams(3).setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
    }
    private val ids by lazy { Sound.entries.associateWith { pool.load(c, it.res, 1) } }
    /** Loads the sounds early, so that the first one isn't late. */
    fun warmUp() { runCatching { ids } }

    fun soundAllowed() = soundOn && audio.ringerMode == AudioManager.RINGER_MODE_NORMAL && nm.currentInterruptionFilter.let { it == NotificationManager.INTERRUPTION_FILTER_ALL || it == NotificationManager.INTERRUPTION_FILTER_UNKNOWN }
    fun play(s: Sound, volume: Float = .5f) { if (soundAllowed()) runCatching { pool.play(ids.getValue(s), volume, volume, 1, 0, 1f) } }

    fun light() = buzz(12, 70); fun medium() = buzz(18, 130); fun firm() = buzz(24, 220)
    fun twice() = pattern(longArrayOf(0, 16, 80, 16), intArrayOf(0, 150, 0, 150))
    fun rising() = pattern(longArrayOf(0, 12, 120, 16, 120, 24), intArrayOf(0, 70, 0, 130, 0, 220))

    private fun buzz(ms: Long, strength: Int) = go(VibrationEffect.createOneShot(ms, if (vibrator?.hasAmplitudeControl() == true) strength else VibrationEffect.DEFAULT_AMPLITUDE))
    private fun pattern(t: LongArray, a: IntArray) = go(if (vibrator?.hasAmplitudeControl() == true) VibrationEffect.createWaveform(t, a, -1) else VibrationEffect.createWaveform(t, -1))
    private fun go(e: VibrationEffect) {
        if (!vibrationOn) return
        runCatching { if (Build.VERSION.SDK_INT >= 33) vibrator?.vibrate(e, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH)) else vibrator?.vibrate(e) }
    }
}
