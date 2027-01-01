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

/** The letters words are written in. */
enum class Script {
    HINDI, ENGLISH, /** Punjabi, Gujarati, Bengali and the other Indian ones: they can be shown in Hindi letters. */ INDIAN, /** Leaves vowels out, so it can't be shown in others. */ URDU, OTHER;

    companion object {
        fun of(text: String): Script {
            var hindi = 0; var latin = 0; var indian = 0; var urdu = 0; var other = 0
            text.codePoints().forEach { c ->
                if (Character.isLetter(c)) when (c) {
                    in 0x0900..0x097F -> hindi++
                    in 0x0980..0x0DFF -> indian++
                    in 0x0600..0x077F, in 0xFB50..0xFDFF, in 0xFE70..0xFEFF -> urdu++
                    in 0x41..0x24F -> latin++
                    else -> other++
                }
            }
            val most = maxOf(hindi, latin, indian, maxOf(urdu, other))
            return when { most == 0 -> OTHER; most == hindi -> HINDI; most == indian -> INDIAN; most == urdu -> URDU; most == latin -> ENGLISH; else -> OTHER }
        }
    }
}

val Lyrics.text: String get() = if (isSynced) synced.joinToString("\n") { it.text } else plain
val Lyrics.script: Script get() = Script.of(text)

/** Which letters the words are shown in: the same words, only written differently. */
enum class Letters(val word: String) {
    HINDI("हिन्दी"), ENGLISH("English");

    /** The version of a song to show, in these letters where that can be done. */
    fun best(all: List<Lyrics>): Lyrics? {
        val order = if (this == HINDI) listOf(Script.HINDI, Script.INDIAN, Script.ENGLISH, Script.URDU, Script.OTHER) else listOf(Script.ENGLISH, Script.HINDI, Script.INDIAN, Script.URDU, Script.OTHER)
        val ready = all.map { it to it.script }
        // Any Indian letters can become English ones, so there words in time with the song come first.
        fun rank(p: Pair<Lyrics, Script>): Int {
            val at = order.indexOf(p.second); val still = if (p.first.isSynced) 0 else 1
            return if (this == ENGLISH && at < 3) still * 10 + at else if (this == HINDI && at < 2) still * 2 + at else 100 + at * 2 + still
        }
        val (l, script) = ready.filter { !it.first.instrumental || it.first.text.isNotBlank() }.minByOrNull(::rank) ?: return all.firstOrNull()
        return write(if (l.isSynced) l else timed(l, all), script)
    }

    /** Words without times take them from another version with the same number of lines. */
    private fun timed(l: Lyrics, all: List<Lyrics>): Lyrics {
        val lines = l.plain.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val with = all.firstOrNull { o -> o.isSynced && o.synced.count { it.text.isNotBlank() } == lines.size } ?: return l
        var i = 0
        return l.copy(synced = with.synced.map { if (it.text.isBlank()) it else it.copy(text = lines[i++]) })
    }

    private fun write(l: Lyrics, script: Script): Lyrics {
        val to = when {
            this == HINDI && script == Script.INDIAN -> Transliterate.Target.HINDI
            this == ENGLISH && (script == Script.HINDI || script == Script.INDIAN) -> Transliterate.Target.ENGLISH
            else -> return l
        }
        return l.copy(synced = l.synced.map { it.copy(text = Transliterate.convert(it.text, to)) }, plain = Transliterate.convert(l.plain, to))
    }

    companion object {
        fun of(n: Int) = entries.getOrElse(n) { HINDI }
        /** There's something to switch: the song's words can be shown in both. */
        fun both(all: List<Lyrics>): Boolean = all.any { l -> l.script.let { it == Script.HINDI || it == Script.INDIAN } }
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

    fun fetch(track: Track): Lyrics? = all(track).firstOrNull()

    /**
     * Every version of a song's words, the likeliest first: the same song in Hindi, English or
     * other letters has an entry of its own. [Letters.best] picks among them.
     */
    fun all(track: Track): List<Lyrics> {
        val title = cleanTitle(track.title)
        val artist = track.artist.substringBefore(",").substringBefore(" & ").substringBefore(" x ").trim()
        val first = if (artist.isBlank()) null else {
            val url = (base + "get").toHttpUrl().newBuilder()
                .addQueryParameter("track_name", title)
                .addQueryParameter("artist_name", artist)
                .apply { if (track.durationSec > 0) addQueryParameter("duration", track.durationSec.toString()) }
                .build()
            get(url.toString())?.let { body -> runCatching { json.decodeFromString(Result.serializer(), body) }.getOrNull() }
        }
        val search = (base + "search").toHttpUrl().newBuilder()
            .addQueryParameter("q", listOf(artist, title).filter { it.isNotBlank() }.joinToString(" "))
            .build()
        val results = get(search.toString())?.let { body -> runCatching { json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(Result.serializer()), body) }.getOrNull() }.orEmpty()
        fun off(r: Result) = if (track.durationSec > 0 && r.duration != null) abs(r.duration - track.durationSec) else 0.0
        val fit = results
            .filter { !it.syncedLyrics.isNullOrBlank() || !it.plainLyrics.isNullOrBlank() || it.instrumental }
            .filter { matches(it.trackName, title) && (artist.isBlank() || matches(it.artistName, artist)) }
            .filter { off(it) < 15 }
            .sortedWith(compareBy<Result> { if (it.syncedLyrics.isNullOrBlank()) 1 else 0 }.thenBy(::off))
        // Another recording's times don't fit this one: with exact matches about, the rest give only their words.
        val near = (listOfNotNull(first) + fit).any { !it.syncedLyrics.isNullOrBlank() && off(it) <= 3 }
        return (listOfNotNull(first) + fit).mapNotNull { r ->
            toLyrics(if (near && off(r) > 3) r.copy(syncedLyrics = null, plainLyrics = r.plainLyrics?.ifBlank { null } ?: LrcParser.parse(r.syncedLyrics.orEmpty()).joinToString("\n") { it.text }) else r)
        }.distinctBy { l -> if (l.isSynced) l.synced.joinToString("|") { it.text } else l.plain }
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
            .header("User-Agent", "Duet/1.0")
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
