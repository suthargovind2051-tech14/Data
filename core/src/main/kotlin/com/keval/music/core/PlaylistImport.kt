package com.keval.music.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/** A playlist on the person's YouTube / YouTube Music account. */
data class AccountPlaylist(val id: String, val title: String, val count: Int, val art: String = "")

/**
 * The person's own YouTube playlists (private ones too), read with their Google sign-in (an
 * OAuth token with the youtube.readonly scope). Calls are blocking; run them off the main thread.
 */
class YouTubeAccountApi(
    private val http: OkHttpClient = YouTubeApi.defaultClient(),
    private val apiBase: String = "https://www.googleapis.com/youtube/v3/",
) {
    private val json = Json { ignoreUnknownKeys = true }

    class AccessException(message: String, val reason: String?) : IOException(message)

    /** Their playlists, with their liked songs first. */
    fun myPlaylists(token: String): List<AccountPlaylist> {
        val out = ArrayList<AccountPlaylist>()
        // "Liked videos" (LL): YouTube Music's likes live there too.
        runCatching {
            val ch = json.decodeFromString(Channels.serializer(), get(url("channels") { add("part", "contentDetails"); add("mine", "true") }, token))
            ch.items.firstOrNull()?.contentDetails?.relatedPlaylists?.likes?.takeIf { it.isNotBlank() }?.let { likes ->
                val n = runCatching {
                    json.decodeFromString(Items.serializer(), get(url("playlistItems") { add("part", "id"); add("maxResults", "1"); add("playlistId", likes) }, token)).pageInfo?.totalResults ?: 0
                }.getOrDefault(0)
                out += AccountPlaylist(likes, "Liked songs on YouTube", n)
            }
        }
        var page: String? = null
        do {
            val u = url("playlists") {
                add("part", "snippet,contentDetails"); add("mine", "true"); add("maxResults", "50")
                page?.let { add("pageToken", it) }
            }
            val r = json.decodeFromString(Playlists.serializer(), get(u, token))
            out += r.items.map {
                AccountPlaylist(
                    it.id, TrackText.decodeHtml(it.snippet?.title.orEmpty()).ifBlank { "Untitled playlist" },
                    it.contentDetails?.itemCount ?: 0, it.snippet?.thumbnails?.medium?.url.orEmpty(),
                )
            }
            page = r.nextPageToken
        } while (page != null && out.size < 500)
        return out
    }

    /** The songs of one of their playlists, in order (up to [limit]). Deleted and private videos are left out. */
    fun songs(token: String, playlistId: String, limit: Int = 1000): List<Track> {
        val ids = ArrayList<String>()
        var page: String? = null
        do {
            val u = url("playlistItems") {
                add("part", "contentDetails"); add("maxResults", "50"); add("playlistId", playlistId)
                page?.let { add("pageToken", it) }
            }
            val r = json.decodeFromString(Items.serializer(), get(u, token))
            ids += r.items.mapNotNull { it.contentDetails?.videoId }
            page = r.nextPageToken
        } while (page != null && ids.size < limit)
        return ids.distinct().take(limit).chunked(50).flatMap { chunk ->
            val r = json.decodeFromString(Videos.serializer(), get(url("videos") { add("part", "snippet,contentDetails"); add("id", chunk.joinToString(",")) }, token))
            val byId = r.items.associateBy { it.id }
            chunk.mapNotNull { id ->
                val v = byId[id] ?: return@mapNotNull null
                val (title, artist) = TrackText.split(TrackText.decodeHtml(v.snippet?.title.orEmpty()), v.snippet?.channelTitle.orEmpty())
                Track(id, title, artist, Iso8601Duration.toSeconds(v.contentDetails?.duration))
            }
        }
    }

    private fun url(path: String, params: HttpUrl.Builder.() -> Unit): HttpUrl =
        (apiBase + path).toHttpUrl().newBuilder().apply(params).build()

    private fun HttpUrl.Builder.add(k: String, v: String) { addQueryParameter(k, v) }

    private fun get(url: HttpUrl, token: String): String {
        val req = Request.Builder().url(url).header("Authorization", "Bearer $token").build()
        http.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (resp.isSuccessful) return body
            throw errorFor(resp.code, body)
        }
    }

    private fun errorFor(code: Int, body: String): AccessException {
        val err = runCatching { json.decodeFromString(Error.serializer(), body).error }.getOrNull()
        val reason = err?.errors?.firstOrNull()?.reason ?: err?.status
        val detail = err?.message.orEmpty()
        val message = when {
            code == 401 -> "Your YouTube sign in has expired. Connect again."
            reason == "accessNotConfigured" || reason == "SERVICE_DISABLED" || detail.contains("has not been used in project", true) ->
                "YouTube access isn't switched on for Vibe Music yet (YouTube Data API v3 in Google Cloud)."
            reason == "insufficientPermissions" || reason == "ACCESS_TOKEN_SCOPE_INSUFFICIENT" ->
                "Vibe Music wasn't allowed to see your YouTube playlists. Connect again and allow it."
            reason == "quotaExceeded" -> "YouTube's daily limit for Vibe Music is used up. Try again tomorrow."
            reason == "channelNotFound" || (code == 404 && detail.contains("channel", true)) ->
                "This Google account has no YouTube channel yet, so it has no playlists."
            code == 404 -> "That playlist is gone or private."
            detail.isNotBlank() -> detail
            else -> "YouTube error ($code)."
        }
        return AccessException(message, reason)
    }

    @Serializable private data class Channels(val items: List<Channel> = emptyList())
    @Serializable private data class Channel(val contentDetails: ChannelDetails? = null)
    @Serializable private data class ChannelDetails(val relatedPlaylists: Related? = null)
    @Serializable private data class Related(val likes: String? = null)
    @Serializable private data class Playlists(val items: List<PlaylistItem> = emptyList(), val nextPageToken: String? = null)
    @Serializable private data class PlaylistItem(val id: String, val snippet: Snippet? = null, val contentDetails: Count? = null)
    @Serializable private data class Count(val itemCount: Int = 0)
    @Serializable private data class Snippet(val title: String = "", val channelTitle: String = "", val thumbnails: Thumbs? = null)
    @Serializable private data class Thumbs(val medium: Thumb? = null)
    @Serializable private data class Thumb(val url: String = "")
    @Serializable private data class Items(val items: List<Item> = emptyList(), val nextPageToken: String? = null, val pageInfo: PageInfo? = null)
    @Serializable private data class PageInfo(val totalResults: Int = 0)
    @Serializable private data class Item(val contentDetails: ItemDetails? = null)
    @Serializable private data class ItemDetails(val videoId: String? = null, val duration: String? = null)
    @Serializable private data class Videos(val items: List<Video> = emptyList())
    @Serializable private data class Video(val id: String, val snippet: Snippet? = null, val contentDetails: ItemDetails? = null)
    @Serializable private data class Error(val error: ErrorBody? = null)
    @Serializable private data class ErrorBody(val message: String = "", val status: String? = null, val errors: List<ErrorItem> = emptyList())
    @Serializable private data class ErrorItem(val reason: String? = null)
}

/** A song on a Spotify playlist or album, before it's found on YouTube Music. */
data class OutsideSong(val title: String, val artist: String, val durationSec: Long = 0)

/** A Spotify playlist or album: its name, who made it, its cover and its songs. */
data class OutsideList(val name: String, val songs: List<OutsideSong>, val owner: String = "", val art: String = "")

/**
 * Public Spotify playlists, albums and songs by link, read from Spotify's embed page (no Spotify
 * account or developer key needed). Each song is then found on YouTube Music with [SongMatch].
 */
object SpotifyLinks {
    data class Ref(val type: String, val id: String) {
        /** How an imported playlist remembers where it came from ("sp:playlist:ID"). */
        val key: String get() = "sp:$type:$id"
    }

    private const val PREFIX = """(?:open\.spotify\.com/(?:intl-[a-z]{2}(?:-[a-zA-Z]{2})?/)?(?:embed/)?|spotify:)"""
    private val LINK = Regex(PREFIX + """(playlist|album)[/:]([A-Za-z0-9]{10,40})""")
    private val SONG = Regex(PREFIX + """track[/:]([A-Za-z0-9]{10,40})""")
    /** Spotify's short share links (they point at a playlist, album or song). */
    private val SHORT = Regex("""https?://(?:spotify\.link|spotify\.app\.link)/[A-Za-z0-9_-]+""")
    private val PROFILE = Regex(PREFIX + """user[/:][A-Za-z0-9._-]+""")
    private val LIKED = Regex(PREFIX + """collection(?:/tracks)?""")

    /** The playlist or album in pasted text: a open.spotify.com link or a spotify: uri. */
    fun find(text: String): Ref? = findAll(text).firstOrNull()

    /** Every playlist and album in the text (several pasted at once). */
    fun findAll(text: String): List<Ref> = LINK.findAll(text).map { Ref(it.groupValues[1], it.groupValues[2]) }.distinct().toList()

    /** A Spotify song link in the text. */
    fun song(text: String): Ref? = SONG.find(text)?.let { Ref("track", it.groupValues[1]) }

    /** Short share links (spotify.link/…) in the text; [resolveShort] says where they go. */
    fun shortLinks(text: String): List<String> = SHORT.findAll(text).map { it.value }.distinct().toList()

    /** A link to a Spotify profile (its playlists can't be read without signing in to Spotify). */
    fun isProfile(text: String) = PROFILE.containsMatchIn(text)

    /** A link to Liked Songs (private on Spotify). */
    fun isLiked(text: String) = LIKED.containsMatchIn(text) && LINK.find(text) == null

    /** Anything Spotify in the text worth answering: playlists and albums, short links, profiles. */
    fun mentions(text: String) = LINK.containsMatchIn(text) || SHORT.containsMatchIn(text) || isProfile(text) || isLiked(text)

    /** Where a short share link points (it redirects to open.spotify.com). */
    fun resolveShort(url: String, http: OkHttpClient = YouTubeApi.defaultClient()): Ref? {
        val req = Request.Builder().url(url).build()
        return http.newCall(req).execute().use { r ->
            val landed = r.request.url.toString()
            findAll(landed).firstOrNull() ?: song(landed) ?: r.body?.string().orEmpty().take(300_000).let { findAll(it).firstOrNull() ?: song(it) }
        }
    }

    fun embedUrl(ref: Ref) = "https://open.spotify.com/embed/${ref.type}/${ref.id}"

    /** Reads the list from the embed page's built-in data. Null when the page isn't one. */
    fun parseEmbed(html: String): OutsideList? {
        val data = Regex("""<script id="__NEXT_DATA__" type="application/json">(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)
            .find(html)?.groupValues?.get(1) ?: return null
        val root = runCatching { Json.parseToJsonElement(data).jsonObject }.getOrNull() ?: return null
        val entity = runCatching {
            root["props"]!!.jsonObject["pageProps"]!!.jsonObject["state"]!!.jsonObject["data"]!!.jsonObject["entity"]!!.jsonObject
        }.getOrNull() ?: return null
        val name = entity.str("name") ?: entity.str("title") ?: "Spotify playlist"
        val owner = entity.str("subtitle").orEmpty().replace('\u00A0', ' ')
        val art = runCatching {
            (entity["coverArt"] as? JsonObject)?.get("sources")?.jsonArray
                ?.mapNotNull { (it as? JsonObject)?.str("url") }?.lastOrNull()
        }.getOrNull().orEmpty()
        val list = entity["trackList"] as? JsonArray
        if (list == null) {
            // A song's page: the song itself.
            if (entity.str("type") == "track") {
                val ms = runCatching { entity["duration"]?.jsonPrimitive?.longOrNull }.getOrNull() ?: 0
                return OutsideList(name, listOf(OutsideSong(name, owner, ms / 1000)), owner, art)
            }
            return OutsideList(name, emptyList(), owner, art)
        }
        val songs = list.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val title = o.str("title")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val ms = runCatching { o["duration"]?.jsonPrimitive?.longOrNull }.getOrNull() ?: 0
            OutsideSong(title, o.str("subtitle").orEmpty().replace('\u00A0', ' '), ms / 1000)
        }
        return OutsideList(name, songs, owner, art)
    }

    /** Spotify's embed shows at most this many songs of a playlist. */
    const val EMBED_LIMIT = 100

    fun fetch(ref: Ref, http: OkHttpClient = YouTubeApi.defaultClient()): OutsideList {
        val req = Request.Builder().url(embedUrl(ref))
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36")
            .build()
        val html = http.newCall(req).execute().use { r ->
            if (r.code == 404) throw IOException("That Spotify ${ref.type} is private or doesn't exist.")
            if (!r.isSuccessful) throw IOException("Spotify didn't answer (${r.code}). Try again.")
            r.body?.string().orEmpty()
        }
        return parseEmbed(html) ?: throw IOException("Couldn't read that Spotify ${ref.type}.")
    }

    private fun JsonObject.str(k: String): String? = runCatching { this[k]?.jsonPrimitive?.contentOrNull }.getOrNull()
}

/** Picks the YouTube Music result that is really the song (same title, same artist, similar length). */
object SongMatch {
    fun query(song: OutsideSong) = "${song.title} ${song.artist.split(',').firstOrNull().orEmpty()}".trim()

    fun best(song: OutsideSong, results: List<Track>): Track? {
        if (results.isEmpty()) return null
        val want = TrackText.songKey(song.title).lowercase()
        val artists = song.artist.lowercase().split(',', '&').map { it.trim() }.filter { it.length >= 2 }
        fun score(t: Track): Int {
            var s = 0
            val key = TrackText.songKey(t.title).lowercase()
            if (want.isNotBlank() && (key == want)) s += 6
            else if (want.isNotBlank() && (key.contains(want) || want.contains(key) && key.length >= 3)) s += 3
            val by = (t.artist + " " + t.title).lowercase()
            if (artists.any { by.contains(it) }) s += 3
            if (song.durationSec > 0 && t.durationSec > 0) {
                val gap = kotlin.math.abs(song.durationSec - t.durationSec)
                s += when { gap <= 5 -> 3; gap <= 20 -> 1; gap > 90 -> -3; else -> 0 }
            }
            val lower = t.title.lowercase()
            if (listOf("cover", "karaoke", "reaction", "8d", "slowed", "reverb", "instrumental").any { lower.contains(it) && !song.title.lowercase().contains(it) }) s -= 4
            return s
        }
        val ranked = results.take(8).withIndex().maxByOrNull { (i, t) -> score(t) * 10 - i } ?: return null
        return ranked.value.takeIf { score(it) >= 3 } ?: results.first().takeIf { score(it) >= 0 }
    }
}
