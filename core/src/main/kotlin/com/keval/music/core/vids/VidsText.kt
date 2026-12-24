package com.keval.music.core.vids

import com.keval.music.core.TrackText
import com.keval.music.core.VideoSource

/** Numbers, times and text the way Vids shows them. */
object VidsText {
    /** 312, 8.4K, 845K, 1.2M, 2.3B. */
    fun count(n: Long): String = when {
        n < 0 -> ""
        n < 1_000 -> "$n"
        n < 10_000 -> one(n / 1_000.0) + "K"
        n < 1_000_000 -> "${n / 1_000}K"
        n < 10_000_000 -> one(n / 1_000_000.0) + "M"
        n < 1_000_000_000 -> "${n / 1_000_000}M"
        else -> one(n / 1_000_000_000.0) + "B"
    }

    private fun one(x: Double): String {
        val t = (x * 10).toLong() / 10.0
        return if (t == t.toLong().toDouble()) t.toLong().toString() else t.toString()
    }

    /** The number in "1.2M views", "8,412 views" or "12K watching"; -1 when there's none. */
    fun number(text: String): Long {
        if (text.trim().startsWith("No ", ignoreCase = true)) return 0
        val m = Regex("""([\d.,]+)\s*([KMB]|lakh|crore)?""", RegexOption.IGNORE_CASE).find(text) ?: return -1
        val n = m.groupValues[1].replace(",", "").trimEnd('.').toDoubleOrNull() ?: return -1
        val by = when (m.groupValues[2].lowercase()) { "k" -> 1e3; "m" -> 1e6; "b" -> 1e9; "lakh" -> 1e5; "crore" -> 1e7; else -> 1.0 }
        return Math.round(n * by)
    }

    /** About when "3 days ago" or "Streamed 2 hours ago" was; 0 when it doesn't say. */
    fun time(ago: String, now: Long = System.currentTimeMillis()): Long {
        val m = Regex("""(\d+)\s*(second|minute|hour|day|week|month|year)""", RegexOption.IGNORE_CASE).find(ago) ?: return 0
        val s = when (m.groupValues[2].lowercase()) { "second" -> 1L; "minute" -> 60L; "hour" -> 3600L; "day" -> 86_400L; "week" -> 7 * 86_400L; "month" -> 30 * 86_400L; else -> 365 * 86_400L }
        return now - m.groupValues[1].toLong() * s * 1000
    }

    fun views(n: Long): String = when {
        n < 0 -> ""
        n == 1L -> "1 view"
        else -> count(n) + " views"
    }

    /** "5 minutes ago", "3 days ago", "2 years ago" from a time in milliseconds. */
    fun ago(at: Long, now: Long = System.currentTimeMillis()): String {
        if (at <= 0) return ""
        val s = ((now - at) / 1000).coerceAtLeast(0)
        fun unit(n: Long, name: String) = "$n $name${if (n == 1L) "" else "s"} ago"
        return when {
            s < 60 -> "just now"
            s < 3600 -> unit(s / 60, "minute")
            s < 86_400 -> unit(s / 3600, "hour")
            s < 7 * 86_400 -> unit(s / 86_400, "day")
            s < 30 * 86_400 -> unit(s / (7 * 86_400), "week")
            s < 365 * 86_400 -> unit(s / (30 * 86_400), "month")
            else -> unit(s / (365 * 86_400), "year")
        }
    }

    /** YouTube's upload text, or "3 weeks ago" when it's a raw date ("2026-10-24T17:00:00-07:00"). */
    fun uploaded(textual: String, at: Long): String =
        if (textual.isBlank() || Regex("""^\d{4}-\d{2}-\d{2}""").containsMatchIn(textual)) ago(at).ifBlank { textual.take(10) } else textual

    fun watching(n: Long): String = if (n < 0) "" else count(n) + " watching"

    fun subscribers(n: Long): String = when {
        n < 0 -> ""
        n == 1L -> "1 subscriber"
        else -> count(n) + " subscribers"
    }

    /** 0:42, 18:42, 1:02:03. */
    fun duration(sec: Long): String {
        if (sec <= 0) return ""
        val h = sec / 3600
        val m = (sec % 3600) / 60
        val s = sec % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    /** "Roads of India · 1.2M views · 3 days ago" (the channel left out when [withChannel] is false). */
    fun meta(v: Video, withChannel: Boolean = true): String = listOfNotNull(
        v.channel.takeIf { withChannel && it.isNotBlank() },
        if (v.live) watching(v.views).ifBlank { null } else views(v.views).ifBlank { null },
        v.uploaded.takeIf { it.isNotBlank() && !v.live },
    ).joinToString(" · ")

    fun htmlToText(html: String): String {
        val withBreaks = html
            .replace(Regex("(?i)<br\\s*/?>"), "\n")
            .replace(Regex("(?i)</p>"), "\n")
        val plain = TrackText.decodeHtml(withBreaks.replace(Regex("<[^>]+>"), ""))
        return plain.replace(Regex("\n{3,}"), "\n\n").trim()
    }

    /** What to say about [e] by itself: a missing connection in plain words, else its own message. */
    fun problem(e: Throwable, otherwise: String): String = when (e) {
        is java.net.UnknownHostException, is java.net.ConnectException, is java.net.NoRouteToHostException -> "You're offline. Check your internet connection."
        is java.net.SocketTimeoutException, is java.net.SocketException -> "The connection is too slow or was cut off. Try again."
        is java.io.IOException -> "Couldn't connect. " + reason(e)
        else -> e.message ?: otherwise
    }

    /** A short reason from an error, for the line under "Couldn't ...". */
    fun reason(e: Throwable): String {
        val m = (e.message ?: e.javaClass.simpleName).lineSequence().first().trim()
        return when {
            e is java.net.UnknownHostException || e is java.net.ConnectException -> "Check your internet connection."
            e is java.net.SocketTimeoutException -> "The connection timed out."
            // Car screens often lose their clock, and then no secure site opens.
            generateSequence(e) { it.cause }.take(6).any { it is java.security.cert.CertificateExpiredException || it is java.security.cert.CertificateNotYetValidException } ->
                "Check the date and time on this device."
            e is javax.net.ssl.SSLException -> "Couldn't connect securely. Check the date and time on this device, and the internet."
            m.contains("age", ignoreCase = true) && m.contains("restrict", ignoreCase = true) -> "This video is age-restricted."
            m.contains("private", ignoreCase = true) -> "This video is private."
            m.contains("members", ignoreCase = true) -> "This video is for channel members only."
            m.contains("not available", ignoreCase = true) || m.contains("unavailable", ignoreCase = true) -> "This video isn't available."
            else -> m.take(120)
        }
    }
}

/** Choosing a picture size, and naming sizes the way YouTube does ("1080p60 HD"). */
object Quality {
    /** YouTube's size steps, smallest first. */
    val STEPS = listOf(144, 240, 360, 480, 720, 1080, 1440, 2160, 4320)

    /**
     * The step a picture belongs to: its height, or for upright video (Shorts) its short side,
     * rounded up to a standard size. 1920 x 800 is 1080p; a 1080 x 1920 Short is 1080p.
     */
    fun step(height: Int, upright: Boolean = false): Int {
        val side = if (upright) (height * 9 + 8) / 16 else height
        return STEPS.firstOrNull { it >= side - 12 } ?: STEPS.last()
    }

    /** "1080p60", "720p", "2160p60". */
    fun label(height: Int, fps: Int, upright: Boolean = false): String =
        "${step(height, upright)}p" + if (fps > 30) "$fps" else ""

    /** "8K", "4K", "HD" (1080p and up), or nothing. */
    fun badge(step: Int): String = when {
        step >= 4320 -> "8K"
        step >= 2160 -> "4K"
        step >= 1080 -> "HD"
        else -> ""
    }

    /** "2160p60 4K", "1080p HD", "720p60", "2160p60 HDR", as in YouTube's quality list. */
    fun full(height: Int, fps: Int, upright: Boolean = false, hdr: Boolean = false): String {
        val b = if (hdr) "HDR" else badge(step(height, upright))
        return label(height, fps, upright) + if (b.isBlank()) "" else " $b"
    }

    /** HDR streams: VP9 profile 2, or 10-bit AV1. */
    fun isHdr(codec: String): Boolean {
        val c = codec.lowercase()
        return c.startsWith("vp09.02") || (c.startsWith("av01") && c.split('.').getOrNull(3) == "10")
    }

    /** Codec preference at the same size and frame rate: AV1, then VP9, then H.264. */
    fun codecRank(codec: String): Int {
        val c = codec.lowercase()
        return when {
            c.startsWith("av01") -> 3
            c.startsWith("vp9") || c.startsWith("vp09") -> 2
            c.startsWith("avc") -> 1
            else -> 0
        }
    }

    /**
     * The best source at or under [cap] (a step, e.g. 1080) the device can play: the biggest
     * size, then the higher frame rate (60 over 30), then [rank] (codec, HDR); else the
     * smallest one it can play.
     */
    fun pick(
        sources: List<VideoSource>,
        cap: Int,
        upright: Boolean = false,
        rank: (VideoSource) -> Int = { 0 },
        canPlay: (VideoSource) -> Boolean = { true },
    ): VideoSource? {
        val ok = sources.filter(canPlay)
        return ok.filter { step(it.height, upright) <= cap }
            .maxWithOrNull(compareBy<VideoSource>({ step(it.height, upright) }, { it.fps }, { rank(it) }, { it.height }))
            ?: ok.minWithOrNull(compareBy<VideoSource>({ it.height }, { -rank(it) }))
    }
}
