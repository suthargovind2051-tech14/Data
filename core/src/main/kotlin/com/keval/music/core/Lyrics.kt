package com.keval.music.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import kotlin.math.abs

data class LyricLine(val timeMs: Long, val text: String)

data class Lyrics(
    val synced: List<LyricLine> = emptyList(),
    val plain: String = "",
    val instrumental: Boolean = false,
) {
    val isSynced get() = synced.isNotEmpty()
    val isEmpty get() = synced.isEmpty() && plain.isBlank() && !instrumental

    /** Index of the line being sung at [positionMs], or -1 before the first line. */
    fun lineAt(positionMs: Long): Int {
        var lo = 0
        var hi = synced.lastIndex
        var ans = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (synced[mid].timeMs <= positionMs) { ans = mid; lo = mid + 1 } else hi = mid - 1
        }
        return ans
    }
}

/** Parses LRC: `[mm:ss.xx] words`, several timestamps per line, and an `[offset:±ms]` tag. */
object LrcParser {
    private val TIME = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val OFFSET = Regex("""\[offset:\s*([+-]?\d+)\s*]""", RegexOption.IGNORE_CASE)

    fun parse(lrc: String): List<LyricLine> {
        val offset = OFFSET.find(lrc)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val out = mutableListOf<LyricLine>()
        lrc.lineSequence().forEach { raw ->
            val stamps = TIME.findAll(raw).toList()
            if (stamps.isEmpty()) return@forEach
            val text = raw.substring(stamps.last().range.last + 1).trim()
            stamps.forEach { m ->
                val (min, sec, frac) = m.destructured
                val fracMs = when (frac.length) { 0 -> 0L; 1 -> frac.toLong() * 100; 2 -> frac.toLong() * 10; else -> frac.take(3).toLong() }
                val ms = min.toLong() * 60_000 + sec.toLong() * 1000 + fracMs - offset
                out += LyricLine(ms.coerceAtLeast(0), text)
            }
        }
        return out.sortedBy { it.timeMs }
    }
}

/** Free, key-less lyrics from lrclib.net. Blocking; call off the main thread. */
class LyricsApi(
    private val http: OkHttpClient = YouTubeApi.defaultClient(),
    private val base: String = "https://lrclib.net/api/",
    /** Optional diagnostics sink (the app forwards it to logcat). */
    private val log: (String) -> Unit = {},
) {
    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    private data class Result(
        val trackName: String? = null,
        val artistName: String? = null,
        val duration: Double? = null,
        val instrumental: Boolean = false,
        val plainLyrics: String? = null,
        val syncedLyrics: String? = null,
    )

    fun fetch(track: Track): Lyrics? {
        val title = cleanTitle(track.title)
        val artist = track.artist.substringBefore(",").substringBefore(" & ").substringBefore(" x ").trim()
        if (artist.isNotBlank()) {
            val url = (base + "get").toHttpUrl().newBuilder()
                .addQueryParameter("track_name", title)
                .addQueryParameter("artist_name", artist)
                .apply { if (track.durationSec > 0) addQueryParameter("duration", track.durationSec.toString()) }
                .build()
            get(url.toString())?.let { body ->
                runCatching { json.decodeFromString(Result.serializer(), body) }.getOrNull()?.let { r -> toLyrics(r)?.let { return it } }
            }
        }
        val search = (base + "search").toHttpUrl().newBuilder()
            .addQueryParameter("q", listOf(artist, title).filter { it.isNotBlank() }.joinToString(" "))
            .build()
        val body = get(search.toString()) ?: return null
        val results = runCatching { json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(Result.serializer()), body) }
            .getOrNull().orEmpty()
        val best = results
            .filter { !it.syncedLyrics.isNullOrBlank() || !it.plainLyrics.isNullOrBlank() || it.instrumental }
            .filter { matches(it.trackName, title) && (artist.isBlank() || matches(it.artistName, artist)) }
            .sortedWith(
                compareBy<Result> { if (it.syncedLyrics.isNullOrBlank()) 1 else 0 }
                    .thenBy { r -> if (track.durationSec > 0 && r.duration != null) abs(r.duration - track.durationSec) else 0.0 },
            )
            .firstOrNull { track.durationSec <= 0 || it.duration == null || abs(it.duration - track.durationSec) < 15 }
        return best?.let(::toLyrics)
    }

    private fun toLyrics(r: Result): Lyrics? {
        val l = Lyrics(LrcParser.parse(r.syncedLyrics.orEmpty()), r.plainLyrics.orEmpty().trim(), r.instrumental)
        // Junk/placeholder entries exist in the public database; real lyrics have a few lines.
        val substantial = l.instrumental || l.synced.count { it.text.isNotBlank() } >= 3 || l.plain.length >= 40
        return if (l.isEmpty || !substantial) null else l
    }

    /** Loose match: one normalised name contains the other ("Never Gonna Give You Up" ≈ "never gonna give you up"). */
    private fun matches(candidate: String?, wanted: String): Boolean {
        val a = normalize(candidate.orEmpty())
        val b = normalize(wanted)
        if (a.isEmpty() || b.isEmpty()) return false
        return a.contains(b) || b.contains(a)
    }

    private fun normalize(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    private fun get(url: String): String? {
        val req = Request.Builder().url(url)
            .header("User-Agent", "VibeMusic/1.0 (https://github.com/AiClaudeUsers/Keval_AI_Repo)")
            .build()
        return try {
            http.newCall(req).execute().use {
                log("GET $url -> ${it.code}")
                if (it.isSuccessful) it.body?.string() else null
            }
        } catch (e: java.io.IOException) {
            log("GET $url failed: $e")
            null
        }
    }

    companion object {
        /** Strips "(feat. X)", "[Remastered]", "| Album" and similar so the lookup matches. */
        fun cleanTitle(title: String): String = title
            .replace(Regex("""\s*[(\[][^)\]]*[)\]]"""), "")
            .replace(Regex("""\s+(feat\.?|ft\.?|featuring)\s+.*$""", RegexOption.IGNORE_CASE), "")
            .substringBefore(" | ")
            .trim()
    }
}
