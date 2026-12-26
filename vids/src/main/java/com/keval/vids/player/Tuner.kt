package com.keval.vids.player

import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.os.Build
import com.keval.music.core.vids.SoundShape

/** What the equaliser is set to. */
data class Tuning(val on: Boolean = false, val five: List<Float> = SoundShape.FLAT.five(), /** 0 to 100. */ val bass: Int = 0, val even: Boolean = false) {
    val works: Boolean get() = on && (bass > 0 || even || five.any { it != 0f })
}

/** Android's own sound effects on the player's sound. Not every device has them; without one it's left out. */
class Tuner(private val session: () -> Int) {
    private var at = 0
    private var eq: Equalizer? = null
    private var low: BassBoost? = null
    private var level: DynamicsProcessing? = null
    /** False once this device turned out not to have an equaliser. */
    var can = true
        private set

    fun set(t: Tuning) {
        if (!t.works) { release(); return }
        val id = session()
        if (id == 0) return
        if (id != at) { release(); at = id }
        if (eq == null) eq = runCatching { Equalizer(0, id) }.onFailure { can = false }.getOrNull()
        runCatching {
            eq?.let { e ->
                val (least, most) = e.bandLevelRange.let { it[0].toInt() to it[1].toInt() }
                for (b in 0 until e.numberOfBands) e.setBandLevel(b.toShort(), (SoundShape.at(t.five, e.getCenterFreq(b.toShort()) / 1000) * 100).toInt().coerceIn(least, most).toShort())
                e.enabled = true
            }
        }
        if (t.bass > 0) runCatching { val b = low ?: BassBoost(0, id).also { low = it }; b.setStrength((t.bass * 10).coerceIn(0, 1000).toShort()); b.enabled = true }
        else { runCatching { low?.release() }; low = null }
        if (t.even && Build.VERSION.SDK_INT >= 28) { if (level == null) level = runCatching { even(id) }.getOrNull() }
        else { runCatching { level?.release() }; level = null }
    }

    /** Loud parts softer and the whole a little louder, so songs come out alike; never so loud that it breaks up. */
    @androidx.annotation.RequiresApi(28)
    private fun even(id: Int): DynamicsProcessing {
        val c = DynamicsProcessing.Config.Builder(DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, 2, false, 0, true, 1, false, 0, true).build()
        return DynamicsProcessing(0, id, c).apply {
            setMbcAllChannelsTo(DynamicsProcessing.Mbc(true, true, 1).apply { setBand(0, DynamicsProcessing.MbcBand(true, 20_000f, 12f, 180f, 2.6f, -24f, 8f, -80f, 1f, 0f, 6f)) })
            setLimiterAllChannelsTo(DynamicsProcessing.Limiter(true, true, 0, 2f, 70f, 12f, -1.5f, 0f))
            enabled = true
        }
    }

    fun release() {
        listOf(eq, low, level).forEach { e -> runCatching { e?.release() } }
        eq = null; low = null; level = null; at = 0
    }
}
