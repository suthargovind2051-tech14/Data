package com.keval.music.core.vids

/** The moment in a link to a video: "t=211", "t=3m31s" or "start=211". */
object LinkTime {
    private val PART = Regex("[?&#](?:t|start|time_continue)=([0-9hms]+)", RegexOption.IGNORE_CASE)
    private val WORDS = Regex("(?:(\\d+)h)?(?:(\\d+)m)?(?:(\\d+)s?)?", RegexOption.IGNORE_CASE)

    /** Seconds from the start, or null when the link names none. */
    fun of(url: String): Long? {
        val m = WORDS.matchEntire(PART.find(url)?.groupValues?.get(1) ?: return null) ?: return null
        val (h, min, s) = m.groupValues.drop(1).map { it.toLongOrNull() ?: 0L }
        return (h * 3600 + min * 60 + s).takeIf { it in 1..360_000 }
    }

    /** YouTube's own short link, from [seconds] on. */
    fun link(id: String, seconds: Long = 0): String = "https://youtu.be/$id" + if (seconds > 0) "?t=$seconds" else ""
}
