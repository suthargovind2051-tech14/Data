package com.keval.music.core.radio

import com.keval.music.core.Track
import com.keval.music.core.yt.YtWeb
import com.keval.music.core.yt.YtWebException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/** One page of a radio: its songs in YouTube Music's order, and the key to the next page. */
data class RadioPage(val songs: List<Track>, val next: String?)

/**
 * YouTube Music's own radio for a song: the "Up next" queue its app plays after the song you
 * start, worked out by YouTube from what millions of people play together. Signed in to YouTube
 * Music in the app ([account]), the radio is personalised to you, the same as in the YouTube
 * Music app; signed out (or if that fails), it's the general radio. Calls block; run them off
 * the main thread.
 */
class YtmRadio(
    private val http: OkHttpClient,
    /** The signed-in YouTube Music account, or null for the general radio. */
    private val account: () -> YtWeb? = { null },
    private val base: String = "https://music.youtube.com",
    private val gl: String = "IN",
    private val hl: String = "en",
) {
    @Volatile private var visitor: String? = null

    /** The radio for [videoId]: its first page (about 50 songs, the song itself first). */
    fun start(videoId: String): RadioPage = RadioParse.page(post(buildJsonObject {
        put("videoId", videoId)
        put("playlistId", "RDAMVM$videoId")
        put("isAudioOnly", true)
        put("enablePersistentPlaylistPanel", true)
        put("tunerSettingValue", "AUTOMIX_SETTING_NORMAL")
    }))

    /** The next page of a radio (about 50 more songs). */
    fun more(token: String): RadioPage = RadioParse.page(post(buildJsonObject {
        put("continuation", token)
        put("isAudioOnly", true)
        put("enablePersistentPlaylistPanel", true)
    }))

    private fun post(body: JsonObject): JsonObject {
        val web = account()?.takeIf { it.signedIn }
        if (web != null) {
            try {
                return web.post("next", body)
            } catch (e: YtWebException) {
                // Signed out elsewhere, or YouTube refused this once: the general radio still plays.
            } catch (e: IOException) {
            }
        }
        return anonymous(body)
    }

    private fun anonymous(body: JsonObject): JsonObject {
        val full = buildJsonObject {
            putJsonObject("context") {
                putJsonObject("client") {
                    put("clientName", CLIENT)
                    put("clientVersion", VERSION)
                    put("hl", hl)
                    put("gl", gl)
                    visitor?.let { put("visitorData", it) }
                }
            }
            body.forEach { (k, v) -> put(k, v) }
        }
        val req = Request.Builder().url("$base/youtubei/v1/next?prettyPrint=false")
            .post(full.toString().toRequestBody(JSON_TYPE))
            .header("Origin", base)
            .header("Referer", "$base/")
            .header("User-Agent", USER_AGENT)
            .header("X-Youtube-Client-Name", "67")
            .header("X-Youtube-Client-Version", VERSION)
            .apply { visitor?.let { header("X-Goog-Visitor-Id", it) } }
            .build()
        http.newCall(req).execute().use { res ->
            val text = res.body?.string().orEmpty()
            if (!res.isSuccessful) throw IOException("YouTube Music radio answered ${res.code}")
            val o = runCatching { json.parseToJsonElement(text) as JsonObject }.getOrElse { throw IOException("YouTube Music sent something unexpected") }
            (((o["responseContext"] as? JsonObject)?.get("visitorData")) as? JsonPrimitive)?.contentOrNull?.let { visitor = it }
            return o
        }
    }

    companion object {
        const val CLIENT = "WEB_REMIX"
        const val VERSION = "1.20251103.01.00"
        const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        private val JSON_TYPE = "application/json".toMediaType()
        private val json = Json { ignoreUnknownKeys = true }
    }
}

/** Reads YouTube Music's radio answers (the first page, and the pages after it). */
object RadioParse {
    fun page(r: JsonObject): RadioPage {
        val panel = find(r, "playlistPanelContinuation") ?: find(r, "playlistPanelRenderer") ?: return RadioPage(emptyList(), null)
        val songs = (panel["contents"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.let(::item) }
        val next = (panel["continuations"] as? JsonArray).orEmpty().firstNotNullOfOrNull { c ->
            val o = c as? JsonObject ?: return@firstNotNullOfOrNull null
            ((o["nextRadioContinuationData"] ?: o["nextContinuationData"]) as? JsonObject)?.str("continuation")
        }
        return RadioPage(songs.distinctBy { it.videoId }, next)
    }

    /** One queue item. A song that also has a video gives both: the song (audio) version wins. */
    fun item(o: JsonObject): Track? {
        (o["playlistPanelVideoRenderer"] as? JsonObject)?.let { return song(it) }
        val wrap = o["playlistPanelVideoWrapperRenderer"] as? JsonObject ?: return null
        val versions = buildList {
            ((wrap["primaryRenderer"] as? JsonObject)?.get("playlistPanelVideoRenderer") as? JsonObject)?.let { add(it) }
            (wrap["counterpart"] as? JsonArray).orEmpty().forEach { c ->
                (((c as? JsonObject)?.get("counterpartRenderer") as? JsonObject)?.get("playlistPanelVideoRenderer") as? JsonObject)?.let { add(it) }
            }
        }
        val best = versions.firstOrNull { type(it) == SONG } ?: versions.firstOrNull() ?: return null
        val clip = if (type(best) == SONG) versions.firstOrNull { type(it) != SONG }?.str("videoId")?.takeIf { it.length == 11 }.orEmpty() else ""
        return song(best)?.copy(clip = clip)
    }

    private fun song(r: JsonObject): Track? {
        val id = r.str("videoId")?.takeIf { it.length == 11 } ?: return null
        val rawTitle = text(r["title"])
        if (rawTitle.isBlank()) return null
        val byline = text(r["longBylineText"]).ifBlank { text(r["shortBylineText"]) }
        val parts = byline.split(" • ").map { it.trim() }
        val channel = parts.firstOrNull().orEmpty()
        val isSong = type(r) == SONG
        val (title, artist) = if (isSong) rawTitle.trim() to channel else TitleClean.split(rawTitle, channel)
        val seconds = TitleClean.seconds(text(r["lengthText"]))
        // Songs have square album art; videos use YouTube's own still from the video.
        val art = if (isSong) thumb(r) else ""
        return Track(id, title, artist, seconds, art = art)
    }

    private fun thumb(r: JsonObject): String =
        (((r["thumbnail"] as? JsonObject)?.get("thumbnails") as? JsonArray).orEmpty().lastOrNull() as? JsonObject)?.str("url").orEmpty()

    private const val SONG = "MUSIC_VIDEO_TYPE_ATV"
    /** "MUSIC_VIDEO_TYPE_ATV" for a song; OMV (official video) or UGC (an upload) for videos. */
    private fun type(r: JsonObject): String? = r["navigationEndpoint"]?.let { findString(it, "musicVideoType") }

    fun text(e: JsonElement?): String = when (e) {
        is JsonObject -> (e["runs"] as? JsonArray)?.joinToString("") { (it as? JsonObject)?.str("text").orEmpty() } ?: e.str("simpleText").orEmpty()
        else -> ""
    }

    private fun find(root: JsonElement, key: String): JsonObject? {
        when (root) {
            is JsonObject -> {
                (root[key] as? JsonObject)?.let { return it }
                for (v in root.values) find(v, key)?.let { return it }
            }
            is JsonArray -> for (v in root) find(v, key)?.let { return it }
            else -> {}
        }
        return null
    }

    private fun findString(root: JsonElement, key: String): String? {
        when (root) {
            is JsonObject -> {
                (root[key] as? JsonPrimitive)?.contentOrNull?.let { return it }
                for (v in root.values) findString(v, key)?.let { return it }
            }
            is JsonArray -> for (v in root) findString(v, key)?.let { return it }
            else -> {}
        }
        return null
    }

    private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull
}
