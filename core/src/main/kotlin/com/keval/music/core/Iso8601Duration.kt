package com.keval.music.core

/** Parses YouTube's ISO-8601 durations such as `PT1H2M3S` or `P1DT2H`. */
object Iso8601Duration {
    private val PATTERN = Regex("""^P(?:(\d+)D)?(?:T(?:(\d+)H)?(?:(\d+)M)?(?:(\d+)S)?)?$""")

    fun toSeconds(value: String?): Long {
        if (value.isNullOrBlank()) return 0
        val m = PATTERN.matchEntire(value.trim()) ?: return 0
        val (d, h, min, s) = m.destructured
        return (d.toLongOrNull() ?: 0) * 86_400 +
            (h.toLongOrNull() ?: 0) * 3_600 +
            (min.toLongOrNull() ?: 0) * 60 +
            (s.toLongOrNull() ?: 0)
    }
}
