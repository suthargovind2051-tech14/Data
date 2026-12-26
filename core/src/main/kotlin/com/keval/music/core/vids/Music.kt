package com.keval.music.core.vids

import com.keval.music.core.Track
import com.keval.music.core.yt.YtParse
import com.keval.music.core.yt.YtSite
import com.keval.music.core.yt.YtWeb
import com.keval.music.core.yt.YtWebException
import com.keval.music.core.yt.obj
import com.keval.music.core.yt.str
import com.keval.music.core.radio.YtmRadio
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.add
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/** One thing on the Music side. */
sealed interface MusicItem {
    val key: String
    val title: String
    val sub: String
    val art: String

    /** A song or music video. It's a [Video] like any other, so the player, history and likes are shared. */
    data class Song(
        val video: Video, val album: String = "", val made: Made = Made.SONG,
        /** Where a search shows it. */
        val place: Place = Place.LIST,
        /** "Remix", "Live" or "Cover", when it's another version than the usual one. */
        val label: String = "",
        /** "9.9M plays", where YouTube Music says so. */
        val plays: String = "",
    ) : MusicItem {
        override val key get() = "s" + video.id
        override val title get() = video.title
        override val sub get() = video.channel
        override val art get() = video.image
    }

    /** An album, playlist, artist or mood: something that opens. */
    data class Group(val id: String, override val title: String, override val sub: String = "", override val art: String = "", val params: String = "") : MusicItem {
        override val key get() = "g$id$params"
        val kind: Kind get() = when {
            id.startsWith("MPRE") -> Kind.ALBUM
            id.removePrefix(MusicCatalog.MAIN).startsWith("VL") -> Kind.PLAYLIST
            id.startsWith("UC") || id.startsWith("MPLAUC") -> Kind.ARTIST
            id.startsWith("MPSP") -> Kind.PODCAST
            else -> Kind.PAGE
        }
    }

    enum class Kind { ALBUM, PLAYLIST, ARTIST, PODCAST, PAGE }

    /** What a song really is: the released song, its official music video, something people put on YouTube, or a podcast's episode. */
    enum class Made { SONG, VIDEO, UPLOAD, EPISODE }

    /** The best match on top of a search, "More from YouTube" in the same card, or the list below. */
    enum class Place { CARD, MORE, LIST }
}

/** A titled row or list on a page. [rows]: songs in a list rather than cards. */
data class MusicShelf(
    val title: String, val items: List<MusicItem>, val rows: Boolean = false,
    /** The page with all of it, when YouTube Music has more than it shows here. */
    val more: MusicItem.Group? = null,
) {
    val songs: List<Video> get() = items.mapNotNull { (it as? MusicItem.Song)?.video }
}

data class MusicPage(
    val shelves: List<MusicShelf>,
    val title: String = "",
    val sub: String = "",
    val about: String = "",
    val art: String = "",
    /** The moods above Home. */
    val moods: List<MusicItem.Group> = emptyList(),
    val next: String? = null,
    /** "Did you mean": how YouTube Music would write what was searched for. */
    val meant: String = "",
) {
    val songs: List<Video> get() = shelves.flatMap { it.songs }.distinctBy { it.id }
    val empty: Boolean get() = shelves.all { it.items.isEmpty() }
}

enum class MusicFilter(val label: String, internal val params: String?) {
    ALL("All", null), SONGS("Songs", "EgWKAQIIAWoKEAkQBRAKEAMQBA=="), VIDEOS("Videos", "EgWKAQIQAWoKEAkQChAFEAMQBA=="),
    ARTISTS("Artists", "EgWKAQIgAWoKEAkQChAFEAMQBA=="), PLAYLISTS("Community playlists", "EgeKAQQoAEABagoQAxAEEAoQCRAF"),
    ALBUMS("Albums", "EgWKAQIYAWoKEAkQChAFEAMQBA=="),
}

/**
 * YouTube Music's own pages: home, moods, explore, charts, albums, playlists, artists, search and
 * the radio that follows a song. Signed in ([account]) they're made for you; signed out, or when
 * YouTube turns the account away, they're everyone's. Calls block; run them off the main thread.
 */
open class MusicCatalog(
    private val http: OkHttpClient,
    private val account: () -> YtWeb? = { null },
    private val gl: String = "IN",
    private val hl: String = "en",
    private val base: String = YtSite.MUSIC.origin,
    /** Private mode: searches are asked as nobody, so they don't get into your search history. */
    private val quiet: () -> Boolean = { false },
) {
    private val radio = YtmRadio(http, account, base, gl, hl)
    @Volatile private var visitor: String? = null

    open fun home(mood: MusicItem.Group? = null): MusicPage = open(mood ?: MusicItem.Group(HOME, ""))
    open fun explore(): MusicPage = browse(EXPLORE, "")

    /** Whatever [g] opens: an album's songs, an artist's page, a mood's playlists. */
    open fun open(g: MusicItem.Group): MusicPage {
        val page = browse(g.id, g.params)
        // A show's episodes don't say whose they are.
        if (g.kind == MusicItem.Kind.PODCAST) return page.copy(shelves = page.shelves.map { s -> s.copy(items = s.items.map { i -> if (i is MusicItem.Song && i.video.channel.isBlank()) i.copy(video = i.video.copy(channel = page.title.ifBlank { g.title })) else i }) })
        // An album's rows have no pictures or singers of their own.
        if (g.kind != MusicItem.Kind.ALBUM) return page
        val art = page.art.ifBlank { g.art }
        val by = page.sub.ifBlank { g.sub }
        return page.copy(art = art, shelves = page.shelves.map { s ->
            if (!s.rows) s else s.copy(items = s.items.map { i ->
                if (i is MusicItem.Song) i.copy(video = i.video.copy(thumb = art, channel = i.video.channel.takeIf { it.isNotBlank() && !it.first().isDigit() } ?: by), album = page.title) else i
            })
        })
    }

    open fun more(token: String): MusicPage {
        val t = token.removePrefix(MAIN)
        return MusicParse.page(ask("browse", JsonObject(emptyMap()), "&ctoken=$t&continuation=$t&type=next"))
    }

    /** The music video YouTube Music has beside the song [videoId], by its id; blank when there's none. */
    open fun clip(videoId: String): String = radio.start(videoId).songs.firstOrNull { it.videoId == videoId }?.clip.orEmpty()

    /** What YouTube Music suggests for [text]: your past searches there first, when signed in. */
    open fun suggestions(text: String): List<String> = MusicParse.suggestions(ask("music/get_search_suggestions", buildJsonObject { put("input", text) }))

    open fun search(query: String, filter: MusicFilter = MusicFilter.ALL): MusicPage =
        MusicParse.page(ask("search", buildJsonObject { put("query", query); filter.params?.let { put("params", it) } }))

    /** The same search as nobody: the whole country's answer, not one bent by what you heard before. */
    open fun searchPlain(query: String): MusicPage = MusicParse.page(anonymous("search", buildJsonObject { put("query", query) }, ""))

    /** The search as YouTube Music's app on a phone gets it: its cards, its order, its labels. */
    open fun searchPhone(query: String): MusicPage {
        val body = buildJsonObject {
            putJsonObject("context") { putJsonObject("client") { put("clientName", "ANDROID_MUSIC"); put("clientVersion", PHONE); put("osName", "Android"); put("osVersion", "16"); put("androidSdkVersion", 36); put("platform", "MOBILE"); put("hl", hl); put("gl", gl) } }
            put("query", query)
        }
        val req = Request.Builder().url("$base/youtubei/v1/search?prettyPrint=false").post(body.toString().toRequestBody("application/json".toMediaType()))
            .header("User-Agent", "com.google.android.apps.youtube.music/$PHONE (Linux; U; Android 16) gzip").build()
        http.newCall(req).execute().use { res ->
            if (!res.isSuccessful) throw IOException("YouTube Music: ${res.code}")
            return MusicParse.phone(Json.parseToJsonElement(res.body?.string().orEmpty()) as? JsonObject ?: throw IOException("YouTube Music sent something unexpected."))
        }
    }

    /** Shows and episodes. */
    open fun podcasts(): MusicPage = MusicParse.page(ask("browse", buildJsonObject { put("browseId", PODCASTS) }), podcasts = true)

    open fun searchMore(token: String): MusicPage = MusicParse.page(ask("search", JsonObject(emptyMap()), "&ctoken=$token&continuation=$token&type=next"))

    /** The songs that follow [videoId], the song itself first. */
    open fun radio(videoId: String): List<Video> = radio.start(videoId).songs.map { it.toVideo() }

    /** What goes with a song: others like it, playlists it's in and its singers. */
    open fun related(videoId: String): List<MusicShelf> = tab(videoId, "MPTR")?.let { MusicParse.page(it).shelves.filter { s -> s.title.isNotBlank() } }.orEmpty()

    /** The words of a song as YouTube Music has them, or null. */
    open fun words(videoId: String): String? =
        tab(videoId, "MPLY")?.let { YtParse.firstObject(it, "musicDescriptionShelfRenderer") }?.let { YtParse.text(it["description"]) }?.takeIf { it.isNotBlank() }

    private fun tab(videoId: String, kind: String): JsonObject? {
        val next = ask("next", buildJsonObject { put("videoId", videoId); put("isAudioOnly", true) })
        var id: String? = null
        YtParse.walk(next) { k, v -> if (id == null && k == "browseId") (v as? kotlinx.serialization.json.JsonPrimitive)?.content?.takeIf { it.startsWith(kind) }?.let { id = it }; id == null }
        return id?.let { ask("browse", buildJsonObject { put("browseId", it) }) }
    }

    /** Your own library: playlists, albums and artists. Empty when signed out. */
    open fun library(): List<MusicShelf> {
        if (account()?.signedIn != true) return emptyList()
        return LIBRARY.mapNotNull { (id, title) ->
            val items = runCatching { MusicParse.page(account()!!.post("browse", buildJsonObject { put("browseId", id) })) }.getOrNull()?.shelves?.flatMap { it.items }?.filter { it is MusicItem.Song || (it as MusicItem.Group).kind != MusicItem.Kind.PAGE }.orEmpty()
            // YouTube Music hands these out in pages; the first one shows here and the rest behind "More".
            if (items.isEmpty()) null else MusicShelf(title, items.distinctBy { it.key }, rows = items.first() is MusicItem.Song, more = MusicItem.Group(id, title).takeIf { items.size >= 20 })
        }
    }

    private fun browse(id: String, params: String): MusicPage =
        MusicParse.page(podcasts = id.startsWith("MPSP") || id == PODCASTS, r = ask("browse", buildJsonObject {
            put("browseId", id.removePrefix(MAIN))
            if (params.isNotBlank()) put("params", params)
            // The charts of this country, whatever network the phone is on.
            if (id == CHARTS) putJsonObject("formData") { putJsonArray("selectedValues") { add(gl) } }
        }))

    private fun ask(endpoint: String, body: JsonObject, query: String = ""): JsonObject {
        val web = account()?.takeIf { it.signedIn && !(quiet() && (endpoint == "search" || endpoint.endsWith("suggestions"))) }
        if (web != null) {
            try { return web.post(endpoint, body, query) } catch (e: YtWebException) { /* everyone's page still opens */ }
        }
        return anonymous(endpoint, body, query)
    }

    private fun anonymous(endpoint: String, body: JsonObject, query: String): JsonObject {
        val full = buildJsonObject {
            putJsonObject("context") {
                putJsonObject("client") {
                    put("clientName", YtSite.MUSIC.clientName); put("clientVersion", YtSite.MUSIC.clientVersion); put("hl", hl); put("gl", gl)
                    visitor?.let { put("visitorData", it) }
                }
            }
            body.forEach { (k, v) -> put(k, v) }
        }
        val req = Request.Builder().url("$base/youtubei/v1/$endpoint?prettyPrint=false$query")
            .post(full.toString().toRequestBody("application/json".toMediaType()))
            .header("Origin", YtSite.MUSIC.origin).header("Referer", YtSite.MUSIC.origin + "/").header("User-Agent", AGENT).build()
        http.newCall(req).execute().use { res ->
            val text = res.body?.string().orEmpty()
            if (!res.isSuccessful) throw IOException("YouTube Music: ${res.code}")
            val o = runCatching { Json.parseToJsonElement(text) as JsonObject }.getOrElse { throw IOException("YouTube Music sent something unexpected.") }
            o.obj("responseContext")?.str("visitorData")?.let { visitor = it }
            return o
        }
    }

    companion object {
        const val HOME = "FEmusic_home"
        const val CHARTS = "FEmusic_charts"
        const val EXPLORE = "FEmusic_explore"
        private const val PHONE = "8.45.52"
        const val PODCASTS = "FEmusic_non_music_audio"
        /** Your liked songs, as a playlist. */
        val LIKED = MusicItem.Group("VLLM", "Liked songs")
        /** Versions up to 1.0.120 marked some lists with this; a car may still ask for one. */
        internal const val MAIN = "main:"
        private val LIBRARY = listOf("FEmusic_liked_playlists" to "Playlists", "FEmusic_liked_videos" to "Songs", "FEmusic_liked_albums" to "Albums", "FEmusic_library_corpus_track_artists" to "Artists")
        private const val AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36"
        /** A radio's id: the list that goes on after a song. */
        const val RADIO = "RDAMVM"
    }
}

fun Track.toVideo() = Video(videoId, title, artist, thumb = Track.sized(art, 544), durationSec = durationSec, clip = clip)

object MusicParse {
    fun suggestions(r: JsonObject): List<String> =
        (YtParse.all(r, "historySuggestionRenderer") + YtParse.all(r, "searchSuggestionRenderer"))
            .map { YtParse.text((it as? JsonObject)?.get("suggestion")).trim() }.filter { it.isNotBlank() }.distinct()

    fun page(r: JsonObject, podcasts: Boolean = false): MusicPage {
        val shelves = ArrayList<MusicShelf>()
        var title = ""; var sub = ""; var about = ""; var art = ""
        val moods = ArrayList<MusicItem.Group>()
        fun list(o: JsonObject, key: String = "contents") = (o[key] as? JsonArray).orEmpty().mapNotNull { e ->
            (e as? JsonObject)?.entries?.firstOrNull { it.key != "trackingParams" }?.let { (k, v) -> (v as? JsonObject)?.let { item(k, it, podcasts) } }
        }.distinctBy { it.key }
        var meant = ""
        YtParse.walk(r) { key, value ->
            val o = value as? JsonObject ?: return@walk true
            when (key) {
                "didYouMeanRenderer", "showingResultsForRenderer" -> { meant = YtParse.text(o["correctedQuery"]).trim(); false }
                "musicCarouselShelfRenderer" -> {
                    val name = o.obj("header")?.let { h -> h.values.firstNotNullOfOrNull { (it as? JsonObject)?.get("title") } }.let(YtParse::text)
                    val button = o.obj("header")?.values?.firstNotNullOfOrNull { (it as? JsonObject)?.obj("moreContentButton") }
                    list(o).takeIf { it.isNotEmpty() }?.let { shelves += MusicShelf(name, it, rows = it.count { i -> i is MusicItem.Song } * 2 > it.size && "musicResponsiveListItemRenderer" in o["contents"].toString().take(400), more = rest(button, name)) }
                    false
                }
                "musicShelfRenderer", "musicPlaylistShelfRenderer", "musicShelfContinuation", "musicPlaylistShelfContinuation" -> {
                    list(o).takeIf { it.isNotEmpty() }?.let { shelves += MusicShelf(YtParse.text(o["title"]), it, rows = true, more = rest(o.obj("bottomEndpoint"), YtParse.text(o["title"]))) }; false
                }
                "gridRenderer", "gridContinuation" -> {
                    val name = YtParse.firstObject(o.obj("header") ?: JsonObject(emptyMap()), "title").let(YtParse::text)
                    list(o, "items").takeIf { it.isNotEmpty() }?.let { shelves += MusicShelf(name, it) }; false
                }
                // The best match on top of a search, and the songs beside it.
                "musicCardShelfRenderer" -> {
                    val top = card(o)
                    // "More from YouTube" belongs to a song; with a singer on top the rest are that singer's songs.
                    val more = list(o).map { when {
                        it !is MusicItem.Song -> it
                        top is MusicItem.Song -> it.copy(place = MusicItem.Place.MORE, label = version(it.title))
                        // Beside a singer their songs come without a name.
                        top is MusicItem.Group && top.kind == MusicItem.Kind.ARTIST && it.video.channel.isBlank() -> it.copy(video = it.video.copy(channel = top.title))
                        else -> it
                    } }
                    shelves += MusicShelf("Top result", (listOfNotNull(top) + more).distinctBy { it.key }, rows = true); false
                }
                "itemSectionRenderer" -> {
                    val loose = list(o)
                    if (loose.isEmpty()) true else {
                        // Newer searches put every result in a section of its own.
                        val last = shelves.lastOrNull()
                        if (last != null && last.title.isEmpty() && last.rows) shelves[shelves.lastIndex] = last.copy(items = (last.items + loose).distinctBy { it.key })
                        else shelves += MusicShelf("", loose, rows = true)
                        false
                    }
                }
                "chipCloudChipRenderer" -> {
                    val b = o.obj("navigationEndpoint")?.obj("browseEndpoint")
                    val name = YtParse.text(o["text"])
                    // Podcasts aren't music.
                    if (b?.str("params") != null && name != "Podcasts") moods += MusicItem.Group(b.str("browseId") ?: MusicCatalog.HOME, name, params = b.str("params")!!)
                    false
                }
                "musicResponsiveHeaderRenderer", "musicImmersiveHeaderRenderer", "musicDetailHeaderRenderer", "musicHeaderRenderer", "musicVisualHeaderRenderer" -> {
                    if (title.isEmpty()) {
                        title = YtParse.text(o["title"])
                        sub = YtParse.text(o["straplineTextOne"]).ifBlank { YtParse.text(o["subtitle"]).split(" • ").filter { it !in KINDS && !COUNT.containsMatchIn(it) }.joinToString(" • ") }
                        about = YtParse.text(o["secondSubtitle"])
                        art = picture(o["thumbnail"], 720)
                    }
                    false
                }
                else -> true
            }
        }
        return MusicPage(shelves, title, sub, about, art, moods, YtParse.continuation(r), meant)
    }

    /** The phone app's answer to a search: other names for the same things. */
    fun phone(r: JsonObject): MusicPage {
        val items = ArrayList<MusicItem>(); var meant = ""
        fun words(e: JsonElement?): String = (e as? kotlinx.serialization.json.JsonPrimitive)?.content ?: (e as? JsonObject)?.str("content") ?: YtParse.text(e)
        fun one(o: JsonObject, place: MusicItem.Place): MusicItem? {
            val title = words(o["title"]).ifBlank { return null }
            val sub = words(o["subtitle"]); val parts = sub.split(" • ").map { it.trim() }
            val art = picture((o["thumbnail"] as? JsonObject)?.get("image"))
            val tap = o.obj("onTap") ?: return null
            val watch = YtParse.firstObject(tap, "watchEndpoint")?.str("videoId")
            val id = watch ?: if ("Episode" in parts) o.obj("nowPlayingItem")?.str("videoId") else null
            if (id == null) return group(YtParse.firstObject(tap, "browseEndpoint"), title, sub, art)
            val made = if ("Episode" in parts) MusicItem.Made.EPISODE else made(tap, parts.first())
            val by = parts.filter { it !in KINDS && it != "Episode" && it.isNotBlank() && !TIME.matches(it) && !PLAYS.matches(it) && !DATE.containsMatchIn(it) }.firstOrNull().orEmpty()
            val badge = words(o.obj("subcategoryBadge")?.get("textContent")).lowercase().replaceFirstChar { it.uppercase() }
            return MusicItem.Song(Video(id, title, by, thumb = art, durationSec = YtParse.seconds(parts.lastOrNull { TIME.matches(it) }.orEmpty())), made = made, place = place, label = if (place == MusicItem.Place.MORE) badge.ifBlank { version(title) } else "", plays = parts.lastOrNull { PLAYS.matches(it) }.orEmpty())
        }
        YtParse.walk(r) { key, value ->
            val o = value as? JsonObject ?: return@walk true
            when (key) {
                "didYouMeanRenderer", "showingResultsForRenderer" -> { meant = YtParse.text(o["correctedQuery"]).trim(); false }
                "musicTopResultCardShelfModel" -> {
                    val all = (o.obj("shelfData")?.get("cardItems") as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
                    val top = all.firstNotNullOfOrNull { it.obj("headerData") }?.let { one(it, MusicItem.Place.CARD) }
                    top?.let { items += it }
                    all.mapNotNull { it.obj("listItemData") }.forEach { d ->
                        one(d, if (top is MusicItem.Song) MusicItem.Place.MORE else MusicItem.Place.LIST)?.let { i ->
                            // Beside a singer their songs come without a name.
                            items += if (i is MusicItem.Song && i.video.channel.isBlank() && top is MusicItem.Group && top.kind == MusicItem.Kind.ARTIST) i.copy(video = i.video.copy(channel = top.title)) else i
                        }
                    }
                    false
                }
                "musicListItemWrapperModel" -> { o.obj("musicListItemData")?.let { one(it, MusicItem.Place.LIST) }?.let { items += it }; false }
                // Older ways of saying the same, and the way to more of it.
                "musicResponsiveListItemRenderer", "menuEndpoint", "menuRenderer" -> false
                else -> true
            }
        }
        return MusicPage(if (items.isEmpty()) emptyList() else listOf(MusicShelf("", items.distinctBy { it.key }, rows = true)), meant = meant)
    }

    /** Where "More" beside a row leads. */
    private fun rest(e: JsonObject?, title: String): MusicItem.Group? {
        val b = e?.let { YtParse.firstObject(it, "browseEndpoint") ?: it.obj("browseEndpoint") } ?: return null
        val id = b.str("browseId") ?: return null
        return MusicItem.Group(id, title, params = b.str("params").orEmpty())
    }

    private fun picture(e: JsonElement?, px: Int = 544): String = Track.sized(YtParse.thumb(e), px)

    private fun item(key: String, o: JsonObject, podcasts: Boolean = false): MusicItem? = when (key) {
        "musicTwoRowItemRenderer" -> two(o, podcasts)
        "musicMultiRowListItemRenderer" -> if (podcasts) episode(o) else null
        "musicResponsiveListItemRenderer" -> row(o)
        "musicNavigationButtonRenderer" -> o.obj("clickCommand")?.obj("browseEndpoint")?.let { b ->
            val id = b.str("browseId").orEmpty()
            YtParse.text(o["buttonText"]).takeIf { it.isNotBlank() && id.isNotBlank() }?.let { MusicItem.Group(id, it, params = b.str("params").orEmpty()) }
        }
        else -> null
    }

    private fun group(b: JsonObject?, title: String, sub: String, art: String): MusicItem.Group? {
        val id = b?.str("browseId") ?: return null
        // Podcasts, episodes and people's profiles aren't music.
        val type = YtParse.firstString(b, "pageType").orEmpty()
        if (title.isBlank() || "PODCAST" in type || "USER_CHANNEL" in type || "NON_MUSIC" in type || id.startsWith("MPSP") || id.startsWith("MPED")) return null
        return MusicItem.Group(id, title, sub, art, if (id.startsWith("FE")) b.str("params").orEmpty() else "")
    }

    /** An episode of a podcast. */
    private fun episode(o: JsonObject): MusicItem? {
        val id = o.obj("onTap")?.obj("watchEndpoint")?.str("videoId") ?: YtParse.firstObject(o, "watchEndpoint")?.str("videoId") ?: return null
        val title = YtParse.text(o["title"]).ifBlank { return null }
        val said = YtParse.text(o["subtitle"]).split(" • ").map { it.trim() }.filter { it.isNotBlank() }
        val long = o.obj("playbackProgress")?.obj("musicPlaybackProgressRenderer")?.get("durationText").let(YtParse::text).replace("•", "").trim()
        return MusicItem.Song(Video(id, title, "", thumb = picture(o["thumbnail"]), durationSec = spoken(long)), made = MusicItem.Made.EPISODE, plays = (said + long).filter { it.isNotBlank() }.joinToString(" · "))
    }

    /** "1 hr 12 min" in seconds. */
    internal fun spoken(t: String): Long = Regex("(\\d+)\\s*(hr|h|min|m|sec|s)\\b").findAll(t).sumOf { m -> m.groupValues[1].toLong() * when (m.groupValues[2]) { "hr", "h" -> 3_600L; "min", "m" -> 60L; else -> 1L } }

    private fun two(o: JsonObject, podcasts: Boolean = false): MusicItem? {
        val title = YtParse.text(o["title"])
        val sub = YtParse.text(o["subtitle"])
        val art = picture(o["thumbnailRenderer"])
        val nav = o.obj("navigationEndpoint")
        if (podcasts) nav?.obj("browseEndpoint")?.str("browseId")?.takeIf { it.startsWith("MPSP") && title.isNotBlank() }?.let { return MusicItem.Group(it, title, sub, art) }
        val id = nav?.obj("watchEndpoint")?.str("videoId") ?: return group(nav?.obj("browseEndpoint"), title, sub, art)
        val parts = sub.split(" • ").filter { it.isNotBlank() && it !in KINDS && !COUNT.containsMatchIn(it) }
        return MusicItem.Song(Video(id, title, parts.firstOrNull().orEmpty(), thumb = art))
    }

    private fun row(o: JsonObject): MusicItem? {
        val cols = (o["flexColumns"] as? JsonArray).orEmpty().map { YtParse.text((it as? JsonObject)?.obj("musicResponsiveListItemFlexColumnRenderer")?.get("text")) }
        val art = picture(o["thumbnail"])
        // Official music videos often stand there as a podcast's episode.
        val under = cols.getOrNull(1).orEmpty().split(" • ")
        if ("Episode" in under) {
            val id = YtParse.firstObject(o.obj("overlay") ?: o, "watchEndpoint")?.str("videoId") ?: o.obj("playlistItemData")?.str("videoId") ?: return null
            return MusicItem.Song(Video(id, cols.first().ifBlank { return null }, under.drop(1).lastOrNull { !DATE.containsMatchIn(it) }.orEmpty(), thumb = art), made = MusicItem.Made.EPISODE)
        }
        o.obj("navigationEndpoint")?.obj("browseEndpoint")?.let { return group(it, cols.firstOrNull().orEmpty(), cols.getOrNull(1).orEmpty(), art) }
        val s = YtParse.songs(buildJsonObject { put("musicResponsiveListItemRenderer", o) }).firstOrNull() ?: return null
        if (s.title.isBlank()) return null
        // The singer's column may start with what kind of thing it is.
        val by = s.artists.filter { it !in KINDS }.joinToString(", ").ifBlank { cols.getOrNull(1).orEmpty().split(" • ").firstOrNull { it.isNotBlank() && it !in KINDS && !COUNT.containsMatchIn(it) }.orEmpty() }
        val said = cols.getOrNull(1).orEmpty().substringBefore(" • ")
        return MusicItem.Song(Video(s.id, s.title, by, thumb = art, durationSec = s.seconds), s.album, made(o, said), plays = cols.drop(1).flatMap { it.split(" • ") }.lastOrNull { PLAYS.matches(it.trim()) }?.trim().orEmpty())
    }

    private fun card(o: JsonObject): MusicItem? {
        val title = YtParse.text(o["title"])
        val sub = YtParse.text(o["subtitle"])
        val art = picture(o["thumbnail"])
        val link = (o.obj("title")?.get("runs") as? JsonArray)?.firstOrNull() as? JsonObject
        val nav = link?.obj("navigationEndpoint") ?: return null
        val parts = sub.split(" • ")
        // An official song sometimes stands there as a podcast's episode; its Play button knows the video.
        val play = if (parts.first() == "Episode") YtParse.firstObject(o["buttons"] ?: JsonObject(emptyMap()), "watchEndpoint") else null
        if (play?.str("videoId") != null) return MusicItem.Song(Video(play.str("videoId")!!, title, parts.last(), thumb = art), made = MusicItem.Made.UPLOAD, place = MusicItem.Place.CARD)
        val id = nav.obj("watchEndpoint")?.str("videoId") ?: return group(nav.obj("browseEndpoint"), title, sub, art)
        return MusicItem.Song(Video(id, title, parts.firstOrNull { it.isNotBlank() && it !in KINDS && !COUNT.containsMatchIn(it) }.orEmpty(), thumb = art, durationSec = YtParse.seconds(parts.lastOrNull { TIME.matches(it) }.orEmpty())), made = made(nav, parts.first()), place = MusicItem.Place.CARD, plays = parts.lastOrNull { PLAYS.matches(it.trim()) }?.trim().orEmpty())
    }

    private fun made(o: JsonObject, said: String): MusicItem.Made {
        var type = ""
        YtParse.walk(o) { k, v -> if (type.isEmpty() && k == "musicVideoType") type = (v as? kotlinx.serialization.json.JsonPrimitive)?.content.orEmpty(); type.isEmpty() }
        return when {
            type.endsWith("_ATV") -> MusicItem.Made.SONG
            type.endsWith("_OMV") || type.endsWith("_OFFICIAL_SOURCE_MUSIC") -> MusicItem.Made.VIDEO
            type.endsWith("_UGC") || said == "Video" -> MusicItem.Made.UPLOAD
            else -> MusicItem.Made.SONG
        }
    }

    private val COVER = Regex("(?i)\\b(cover|acoustic|female version|male version|karaoke|instrumental|tribute)\\b")
    private val LIVE = Regex("(?i)\\b(live|unplugged|concert)\\b")
    private val REMIX = Regex("(?i)\\b(remix|slowed|reverb|lo-?fi|mashup|sped up|bass boosted|8d|dj)\\b")
    fun version(title: String): String = when { REMIX.containsMatchIn(title) -> "Remix"; LIVE.containsMatchIn(title) -> "Live"; COVER.containsMatchIn(title) -> "Cover"; else -> "" }

    private val ASIDE = Regex("\\([^)]*\\)|\\[[^]]*]")
    private fun name(title: String) = title.replace(ASIDE, " ").lowercase().filter { it.isLetterOrDigit() }

    /**
     * What YouTube Music's own app shows for [query], from its own answer [phone]. When a video, an
     * episode, an album or another singer stands in its card, the song that was asked for takes it:
     * of all the songs with that name the one people play, never just the one spelt the same.
     * [others] are more answers ("Songs", the website's) to find it in and to know the plays from.
     * [meant] is the query as YouTube Music would write it.
     */
    fun found(phone: List<MusicItem>, query: String, meant: String = "", others: List<MusicItem> = emptyList()): List<MusicItem> {
        val l = phone.distinctBy { it.key }.ifEmpty { others.distinctBy { it.key } }
        val top = l.firstOrNull() ?: return l
        val asked = listOf(query, meant).filter { it.isNotBlank() }
        // Somebody looking for a singer gets the singer.
        if (top is MusicItem.Group && top.kind == MusicItem.Kind.ARTIST && asked.any { name(it) == name(top.title) }) return l
        val same = l + others
        fun plays(s: MusicItem.Song) = same.filterIsInstance<MusicItem.Song>().filter { it.key == s.key }.maxOf { count(it.plays) }
        val card = (top as? MusicItem.Song)?.takeIf { it.place == MusicItem.Place.CARD }
        val named = same.filterIsInstance<MusicItem.Song>().filter { fits(it, asked) }.distinctBy { it.key }
        val most = named.maxByOrNull(::plays)
        val pick = when {
            // YouTube Music's own pick, unless hardly anybody plays it and everybody the other.
            card?.made == MusicItem.Made.SONG -> if (most != null && most.key != card.key && fits(card, asked) && plays(card).let { it > 0 && plays(most) > it * 1_000 }) most else return l
            // "... slowed", "... live": only one that people know, or YouTube Music's own order.
            asked.any { version(it).isNotEmpty() } -> most?.takeIf { plays(it) >= 1e5 }
            // The song of the video that stands there, by the same singer, as long as people play it.
            card != null && named.any { shares(it.video.channel, card.video.channel) } ->
                named.filter { shares(it.video.channel, card.video.channel) }.maxByOrNull(::plays)!!.takeIf { plays(it) * 20 >= plays(most!!) } ?: most
            else -> most?.takeIf { plays(it) >= 1e5 } ?: named.firstOrNull { n -> l.take(8).any { it.key == n.key } }
        } ?: return l
        val best = same.filterIsInstance<MusicItem.Song>().filter { it.key == pick.key }.let { a -> pick.copy(plays = a.firstOrNull { it.plays.isNotBlank() }?.plays.orEmpty(), video = pick.video.copy(durationSec = a.maxOf { it.video.durationSec })) }
        val rest = l.filter { it.key != pick.key }
        val under = rest.filter { it is MusicItem.Song && it.place == MusicItem.Place.MORE && name(it.title).contains(name(pick.title)) }
        val list = rest.filter { i -> under.none { it.key == i.key } && i !== top }.map { if (it is MusicItem.Song) it.copy(place = MusicItem.Place.LIST) else it }
        val was = listOf(top).filter { it.key != pick.key }.map { if (it is MusicItem.Song) it.copy(place = MusicItem.Place.LIST) else it }
        // An album or singer that stood there comes first, a video after the first line, as in the app.
        val lines = if (top is MusicItem.Group) was + list else list.take(1) + was + list.drop(1)
        return listOf(best.copy(place = MusicItem.Place.CARD, label = "")) + under + lines
    }

    /** The card already is a song, or the singer that was asked for: nothing more to look up. */
    fun sure(phone: List<MusicItem>, query: String, meant: String = ""): Boolean = when (val t = phone.firstOrNull()) {
        is MusicItem.Song -> t.place == MusicItem.Place.CARD && t.made == MusicItem.Made.SONG
        is MusicItem.Group -> t.kind == MusicItem.Kind.ARTIST && name(t.title) in listOf(name(query), name(meant))
        null -> false
    }

    private fun fits(s: MusicItem.Song, asked: List<String>) = s.made == MusicItem.Made.SONG && asked.any { q ->
        val t = name(s.title); val words = plain(q).filter { it.length > 1 }; val all = plain(s.title + " " + s.video.channel).toSet()
        t.isNotEmpty() && version(s.title) == version(q) && (t == name(q) || name(q).contains(t) && t.length > 2 && words.isNotEmpty() && words.all { it in all })
    }

    private fun plain(t: String) = t.lowercase().split(Regex("[^\\p{L}\\p{M}\\p{N}]+")).filter { it.isNotEmpty() }
    private fun shares(a: String, b: String): Boolean { val x = plain(a).filter { it.length > 2 }.toSet(); return plain(b).any { it.length > 2 && it in x } }
    /** "9.9M plays" as a number. */
    internal fun count(t: String): Double = Regex("([\\d.,]+)\\s*([KMB]?)").find(t)?.let { m -> (m.groupValues[1].replace(",", "").toDoubleOrNull() ?: 0.0) * when (m.groupValues[2]) { "K" -> 1e3; "M" -> 1e6; "B" -> 1e9; else -> 1.0 } } ?: 0.0

    private val PLAYS = Regex("[\\d.,]+[KMB]? (views|plays)")
    private val DATE = Regex("\\b(19|20)\\d{2}\\b|\\bago\\b")
    private val KINDS = setOf("Song", "Video", "Album", "EP", "Single", "Artist", "Playlist")
    private val TIME = Regex("\\d+(:\\d{2})+")
    private val COUNT = Regex("^[\\d.,]+[KMB]? (views|plays)$|^\\d+(:\\d{2})+$|^\\d{4}$")
}
