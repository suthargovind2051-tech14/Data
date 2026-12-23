package com.keval.music.core

import java.net.URI
import java.net.URLDecoder

/** Understands every common shape of YouTube / YouTube Music link. */
object YouTubeLinks {
    private val VIDEO_ID = Regex("^[A-Za-z0-9_-]{11}$")
    private val PLAYLIST_ID = Regex("^[A-Za-z0-9_-]{10,64}$")
    private val URL_IN_TEXT = Regex("""https?://\S+""")
    private val YOUTUBE_HOSTS = setOf(
        "youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com",
        "youtu.be", "www.youtu.be", "youtube-nocookie.com", "www.youtube-nocookie.com",
    )

    data class Parsed(val videoId: String?, val playlistId: String?)

    /** Finds the first YouTube link in arbitrary shared text ("Check this out https://youtu.be/..."). */
    fun findLink(text: String): String? =
        URL_IN_TEXT.findAll(text).map { it.value.trimEnd('.', ',', ')', '!', '?') }
            .firstOrNull { parse(it) != null }

    fun looksLikeLink(text: String): Boolean = findLink(text.trim()) != null

    fun parse(input: String): Parsed? {
        val raw = input.trim()
        val uri = try {
            URI(if (raw.startsWith("http")) raw else "https://$raw")
        } catch (e: Exception) {
            return null
        }
        val host = uri.host?.lowercase() ?: return null
        if (host !in YOUTUBE_HOSTS) return null
        val query = parseQuery(uri.rawQuery)
        val segments = uri.path.orEmpty().split('/').filter { it.isNotEmpty() }

        val playlistId = query["list"]?.takeIf { PLAYLIST_ID.matches(it) }
        val videoId: String? = when {
            host.endsWith("youtu.be") -> segments.firstOrNull()
            segments.firstOrNull() == "watch" -> query["v"]
            segments.firstOrNull() in setOf("shorts", "embed", "live", "v", "e") -> segments.getOrNull(1)
            else -> query["v"]
        }?.takeIf { VIDEO_ID.matches(it) }

        if (videoId == null && playlistId == null) return null
        return Parsed(videoId, playlistId)
    }

    fun videoId(input: String): String? = parse(input)?.videoId

    private fun links(text: String) = URL_IN_TEXT.findAll(text).map { it.value.trimEnd('.', ',', ')', '!', '?') }

    /**
     * Every playlist linked in the text (YouTube or YouTube Music, several at once). With
     * [withSongs] false, a song played from a playlist (watch?v=…&list=…) counts as the song.
     */
    fun playlistIds(text: String, withSongs: Boolean = true): List<String> = links(text)
        .mapNotNull { parse(it) }.filter { withSongs || it.videoId == null }
        .mapNotNull { it.playlistId }.distinct().toList()

    /** A link to your own liked songs or Watch later, which are private on YouTube. */
    fun isPrivateList(text: String): Boolean = links(text).any { link ->
        val uri = runCatching { URI(link) }.getOrNull() ?: return@any false
        uri.host?.lowercase() in YOUTUBE_HOSTS && parseQuery(uri.rawQuery)["list"] in setOf("LM", "LL", "WL")
    }

    private val HANDLE = Regex("""^@[A-Za-z0-9._-]{3,30}$""")

    /**
     * A YouTube channel in the text, as a youtube.com address: a youtube.com/@handle,
     * /channel/ID, /c/ or /user/ link (YouTube Music channel links too), or a bare @handle.
     */
    fun channel(text: String): String? {
        val t = text.trim()
        if (HANDLE.matches(t)) return "https://www.youtube.com/$t"
        for (link in links(text)) {
            val uri = runCatching { URI(link) }.getOrNull() ?: continue
            if (uri.host?.lowercase() !in YOUTUBE_HOSTS) continue
            val seg = uri.path.orEmpty().split('/').filter { it.isNotEmpty() }
            val first = seg.firstOrNull() ?: continue
            when {
                first.startsWith("@") && HANDLE.matches(first) -> return "https://www.youtube.com/$first"
                first in setOf("channel", "c", "user") && seg.size >= 2 -> return "https://www.youtube.com/$first/${seg[1]}"
            }
        }
        return null
    }

    /** Start time from `t=` / `start=` (e.g. 90, 1m30s), in seconds. */
    fun startSeconds(input: String): Long {
        val uri = try { URI(input.trim()) } catch (e: Exception) { return 0 }
        val t = parseQuery(uri.rawQuery).let { it["t"] ?: it["start"] } ?: return 0
        t.toLongOrNull()?.let { return it }
        val m = Regex("""(?:(\d+)h)?(?:(\d+)m)?(?:(\d+)s)?""").matchEntire(t) ?: return 0
        val (h, min, s) = m.destructured
        return (h.toLongOrNull() ?: 0) * 3600 + (min.toLongOrNull() ?: 0) * 60 + (s.toLongOrNull() ?: 0)
    }

    private fun parseQuery(raw: String?): Map<String, String> {
        if (raw.isNullOrEmpty()) return emptyMap()
        return raw.split('&').mapNotNull { part ->
            val i = part.indexOf('=')
            if (i <= 0) null
            else URLDecoder.decode(part.substring(0, i), "UTF-8") to
                URLDecoder.decode(part.substring(i + 1), "UTF-8")
        }.toMap()
    }
}
