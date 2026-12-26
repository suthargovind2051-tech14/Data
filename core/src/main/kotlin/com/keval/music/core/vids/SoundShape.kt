package com.keval.music.core.vids

import kotlin.math.ln

/** Ready-made sounds for the equaliser, as louder or softer (in decibels) at five pitches. */
enum class SoundShape(val label: String, private val gains: List<Float>) {
    FLAT("Normal", listOf(0f, 0f, 0f, 0f, 0f)),
    BASS("Bass", listOf(6f, 4f, 0f, 0f, 1f)),
    VOCAL("Vocal", listOf(-3f, -1f, 4f, 3f, 0f)),
    PARTY("Party", listOf(5f, 2f, -1f, 3f, 5f)),
    TREBLE("Treble", listOf(-1f, 0f, 1f, 4f, 6f)),
    SOFT("Soft", listOf(2f, 1f, 0f, -2f, -4f)),
    /** What you set yourself. */
    OWN("My own", listOf(0f, 0f, 0f, 0f, 0f));

    /** The five, in decibels. */
    fun five(): List<Float> = gains

    companion object {
        /** The pitches of the five sliders, in hertz. */
        val PITCHES = listOf(60, 230, 910, 3_600, 14_000)
        const val MOST = 12f

        /** How loud at [hz], between the sliders' pitches: devices have bands of their own. */
        fun at(five: List<Float>, hz: Int): Float {
            if (hz <= PITCHES.first()) return five.first()
            if (hz >= PITCHES.last()) return five.last()
            val i = PITCHES.indexOfLast { it <= hz }
            val (a, b) = PITCHES[i] to PITCHES[i + 1]
            val f = (ln(hz.toDouble() / a) / ln(b.toDouble() / a)).toFloat()
            return five[i] + (five[i + 1] - five[i]) * f
        }

        fun of(n: Int) = entries.getOrElse(n) { FLAT }
        fun read(s: String): List<Float> = s.split(',').mapNotNull { it.toFloatOrNull()?.takeIf { f -> !f.isNaN() }?.coerceIn(-MOST, MOST) }.takeIf { it.size == PITCHES.size } ?: OWN.gains
        fun write(five: List<Float>): String = five.joinToString(",") { "%.1f".format(java.util.Locale.US, it) }
    }
}
