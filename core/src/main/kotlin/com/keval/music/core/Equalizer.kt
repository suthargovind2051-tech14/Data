package com.keval.music.core

import kotlinx.serialization.Serializable
import kotlin.math.exp
import kotlin.math.ln

/**
 * An equalizer setting: gains in dB for ten bands (31 Hz … 16 kHz), plus bass boost, surround
 * and volume boost strength (0..1). Applied to whatever bands the phone offers by following the
 * curve between these points. Older five-band settings still read correctly.
 */
@Serializable
data class EqProfile(
    val preset: String = EqPresets.FLAT,
    val gains: List<Float> = List(EqPresets.BANDS_HZ.size) { 0f },
    val bass: Float = 0f,
    val surround: Float = 0f,
    val loudness: Float = 0f,
    /** Vocal clarity (0..1): lifts the voice's presence range and clears a little low-mid mud. */
    val vocal: Float = 0f,
) {
    private val bands: List<Float> get() = if (gains.size == EqPresets.LEGACY_BANDS_HZ.size) EqPresets.LEGACY_BANDS_HZ else EqPresets.BANDS_HZ

    /** Gain in dB at [hz], smoothly interpolated between the bands (log frequency). */
    fun gainAt(hz: Float): Float {
        val b = bands
        val g = gains.takeIf { it.size == b.size } ?: return 0f
        if (hz <= b.first()) return g.first()
        if (hz >= b.last()) return g.last()
        val i = b.indexOfLast { it <= hz }
        val t = ((ln(hz) - ln(b[i])) / (ln(b[i + 1]) - ln(b[i])))
        return g[i] + (g[i + 1] - g[i]) * t
    }

    /**
     * What Vocal clarity adds at [hz], in dB: up to +6 dB around 2.8 kHz (where words become
     * clear) and up to -2.5 dB around 250 Hz (the boxy, muddy range), both soft and wide.
     */
    fun vocalGainAt(hz: Float): Float {
        if (vocal <= 0f) return 0f
        val oct = ln(2f)
        fun bell(center: Float, width: Float): Float { val d = (ln(hz) - ln(center)) / (width * oct); return exp(-d * d / 2f) }
        return vocal * (6f * bell(2_800f, 1.0f) - 2.5f * bell(250f, 0.8f))
    }

    /** The bands and Vocal clarity together: what the phone's equalizer is set to at [hz]. */
    fun totalGainAt(hz: Float): Float = gainAt(hz) + vocalGainAt(hz)

    /** The same sound as ten bands (converts older five-band settings). */
    fun normalized(): EqProfile = if (gains.size == EqPresets.BANDS_HZ.size) this else copy(gains = EqPresets.BANDS_HZ.map { gainAt(it) })

    val isFlat: Boolean get() = gains.all { it == 0f } && bass == 0f && surround == 0f && loudness == 0f && vocal == 0f

    fun withGain(band: Int, db: Float): EqProfile {
        val n = normalized()
        return n.copy(preset = EqPresets.CUSTOM, gains = n.gains.mapIndexed { i, v -> if (i == band) db.coerceIn(-EqPresets.MAX_DB, EqPresets.MAX_DB) else v })
    }
}

object EqPresets {
    const val FLAT = "Flat"
    const val CUSTOM = "Custom"
    const val MAX_DB = 12f
    val BANDS_HZ = listOf(31f, 62f, 125f, 250f, 500f, 1_000f, 2_000f, 4_000f, 8_000f, 16_000f)
    val BAND_LABELS = listOf("31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")
    /** Bands used by settings saved before the ten-band equalizer. */
    val LEGACY_BANDS_HZ = listOf(60f, 230f, 910f, 3_600f, 14_000f)

    private fun p(name: String, vararg g: Float, bass: Float = 0f, surround: Float = 0f, loudness: Float = 0f) =
        EqProfile(name, g.toList(), bass, surround, loudness)

    /** Presets tuned for the music people play most here. */
    val ALL: Map<String, EqProfile> = listOf(
        p(FLAT, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
        p("Bass boost", 7f, 6f, 5f, 3f, 1f, 0f, 0f, 0f, 1f, 1f, bass = 0.5f),
        p("Bollywood", 4f, 3f, 2f, 0f, 1f, 2f, 3f, 3f, 2f, 2f),
        p("Punjabi", 6f, 5f, 3f, 1f, -1f, 0f, 2f, 3f, 4f, 4f, bass = 0.3f),
        p("Vocal", -2f, -2f, -1f, 1f, 3f, 4f, 4f, 2f, 0f, -1f),
        p("Party", 6f, 5f, 3f, 0f, -1f, 1f, 3f, 4f, 5f, 5f, bass = 0.4f, surround = 0.3f, loudness = 0.2f),
        p("Lo-fi", 3f, 3f, 2f, 1f, 0f, -1f, -2f, -3f, -4f, -5f),
        p("Devotional", 1f, 1f, 2f, 2f, 3f, 2f, 1f, 0f, 0f, 0f, surround = 0.4f),
        p("Sufi", 2f, 2f, 1f, 1f, 2f, 3f, 3f, 2f, 1f, 1f, surround = 0.3f),
        p("Classical", 4f, 3f, 2f, 1f, -1f, -1f, 0f, 2f, 3f, 4f),
        p("Hip-Hop", 6f, 5f, 2f, 3f, -1f, -1f, 1f, 1f, 2f, 3f, bass = 0.4f),
        p("Rock", 5f, 4f, 3f, 1f, -1f, -1f, 1f, 3f, 4f, 4f),
        p("Electronic", 5f, 4f, 1f, 0f, -2f, 2f, 1f, 2f, 4f, 5f),
        p("Acoustic", 3f, 3f, 2f, 1f, 1f, 1f, 2f, 3f, 2f, 1f),
        p("Treble", -2f, -2f, -1f, 0f, 0f, 1f, 3f, 5f, 6f, 7f),
        p("Late night", -1f, 0f, 1f, 1f, 0f, -1f, -2f, -2f, -3f, -4f),
        p("Headphones 3D", 2f, 2f, 1f, 0f, 0f, 0f, 1f, 2f, 2f, 3f, surround = 0.7f),
        p("Loud", 3f, 2f, 1f, 0f, 0f, 1f, 2f, 2f, 3f, 3f, loudness = 0.6f),
    ).associateBy { it.preset }

    fun named(name: String): EqProfile? = ALL[name]
}

/** What one pair of headphones (or the speaker) remembers: on or off, and its sound. */
@Serializable
data class EqDevice(val enabled: Boolean = false, val profile: EqProfile = EqProfile())

/**
 * The listener's equalizer: on/off, the setting for all songs, and settings for single songs.
 * [enabled] and [global] belong to the output playing now ([device]); every other output keeps
 * its own in [devices], so each pair of headphones sounds the way it was set.
 */
@Serializable
data class EqState(
    val enabled: Boolean = false,
    val global: EqProfile = EqProfile(),
    val songs: Map<String, EqProfile> = emptyMap(),
    val device: String = "",
    val devices: Map<String, EqDevice> = emptyMap(),
) {
    /** What a song plays with: its own setting if it has one, otherwise the all-songs one. */
    fun profileFor(videoId: String?): EqProfile = videoId?.let { songs[it] } ?: global

    /**
     * The sound moves to another output: what was set keeps for the one that went, and the one
     * that came back gets its own again. An output heard for the first time starts from the
     * sound you had, so nothing changes until you change it.
     */
    fun switchTo(key: String): EqState {
        if (key == device || key.isBlank()) return this
        val kept = if (device.isBlank()) devices else devices + (device to EqDevice(enabled, global))
        val back = kept[key]
        return copy(device = key, devices = kept, enabled = back?.enabled ?: enabled, global = back?.profile ?: global)
    }
}
