package com.keval.music.core.yt

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.security.MessageDigest

/** Which YouTube: the main site (videos) or YouTube Music (songs). */
enum class YtSite(val origin: String, val clientName: String, val clientVersion: String, val clientNumber: Int) {
    YOUTUBE("https://www.youtube.com", "WEB", "2.20251106.01.00", 1),
    MUSIC("https://music.youtube.com", "WEB_REMIX", "1.20251103.01.00", 67),
}

/**
 * Signing requests with the cookies of a signed-in web session, the same way YouTube's own
 * website does (how free apps such as Metrolist, InnerTune and SimpMusic sync your account).
 */
object YtAuth {
    /** One cookie's value from a Cookie header ("a=1; b=2"). */
    fun cookie(cookies: String, name: String): String? = cookies.split(';').asSequence().map { it.trim() }
        .firstOrNull { it.startsWith("$name=") }?.substringAfter('=')?.takeIf { it.isNotBlank() }

    /** The cookie the signature is made from (SAPISID, or its secure twin). */
    fun sapisid(cookies: String): String? = cookie(cookies, "SAPISID") ?: cookie(cookies, "__Secure-3PAPISID")

    /** True when [cookies] are a signed-in Google session (not just a visitor's). */
    fun signedIn(cookies: String?): Boolean =
        cookies != null && sapisid(cookies) != null && (cookie(cookies, "SID") != null || cookie(cookies, "__Secure-3PSID") != null)

    /** The Authorization header: "SAPISIDHASH <time>_<sha1 of 'time SAPISID origin'>". */
    fun header(sapisid: String, origin: String, nowSec: Long): String {
        val digest = MessageDigest.getInstance("SHA-1").digest("$nowSec $sapisid $origin".toByteArray())
        return "SAPISIDHASH ${nowSec}_" + digest.joinToString("") { "%02x".format(it) }
    }
}

/** Who's signed in. */
data class WebAccount(val name: String, val handle: String = "", val photo: String = "", val channelId: String = "", val email: String = "")

/** A channel of the account that's signed in. [pageId]: how to act as it; blank for the account's own main channel. */
data class WebProfile(
    val name: String, val handle: String = "", val photo: String = "", val pageId: String = "",
    val selected: Boolean = false, val hasChannel: Boolean = true,
    /** The page that makes a browser act as this channel. */
    val signIn: String = "",
) {
    val main: Boolean get() = pageId.isBlank()
}

/** A video or song from your account (history, likes, a playlist...). */
data class WebVideo(
    val id: String,
    val title: String,
    val channel: String = "",
    val channelId: String = "",
    val seconds: Long = 0,
    val thumb: String = "",
    /** Its place in a playlist (to take it out again). */
    val setVideoId: String? = null,
    val views: String = "",
    val published: String = "",
    /** YouTube Music: the singers and the album. */
    val artists: List<String> = emptyList(),
    val album: String = "",
    /** The channel's picture. */
    val avatar: String = "",
    val live: Boolean = false,
    val short: Boolean = false,
    /** A premiere or stream that hasn't started. */
    val upcoming: Boolean = false,
    /** How much of it you watched, in percent, when YouTube shows that. */
    val watched: Int = -1,
)

/** Your watch history, and whether your account has it paused. */
data class WebHistory(val videos: List<WebVideo>, val paused: Boolean)

/** One of the topics YouTube shows above its home ("Music", "Live", ones picked for you). */
data class WebChip(val title: String, val token: String)

/** One thing in a list, in the place YouTube gives it. */
sealed interface WebItem {
    data class V(val video: WebVideo) : WebItem
    data class P(val playlist: WebPlaylist) : WebItem
    data class C(val channel: WebChannel) : WebItem
    /** A row of Shorts between the videos. */
    data class S(val shorts: List<WebVideo>) : WebItem
}

/** What to show in a search. */
enum class WebSearch(val params: String?) { ALL(null), VIDEOS("EgIQAQ%3D%3D"), CHANNELS("EgIQAg%3D%3D"), PLAYLISTS("EgIQAw%3D%3D") }

/** A page of one of YouTube's own lists; [next] opens the page after it. */
data class WebPage(
    val videos: List<WebVideo>,
    val next: String? = null,
    val shorts: List<WebVideo> = emptyList(),
    val chips: List<WebChip> = emptyList(),
    /** Everything on the page in YouTube's order: videos, Mixes, playlists, channels and rows of Shorts. */
    val items: List<WebItem> = videos.map { WebItem.V(it) },
)

/** What YouTube shows beside a video, for you. */
data class WebNext(val related: WebPage, val rating: String?, val autoplay: WebVideo?) {
    val autoplayId: String? get() = autoplay?.id
}

data class WebChannel(val id: String, val name: String, val avatar: String = "", val subscribers: String = "")

/** One of your playlists. [contains]: whether it already has the video asked about. */
data class WebPlaylist(val id: String, val title: String, val thumb: String = "", val count: Int = -1, val owner: String = "", val contains: Boolean? = null, /** The video it starts with, when YouTube says. */ val first: String = "") {
    /** A Mix: a list YouTube makes for you, which goes on as you watch. */
    val mix: Boolean get() = id.startsWith("RD")
}

/** The "this was watched" links YouTube hands its players for one viewing of a video. */
class WebViewing(val playback: String, val watchtime: String?, val key: String)

class YtWebException(
    val code: Int,
    message: String,
    /** What was asked and what came back, for a problem report ("account/account_menu: 401"). */
    val detail: String = "",
) : Exception(message) {
    /** The sign-in ran out (or was signed out elsewhere): sign in again. */
    val signedOut: Boolean get() = code == 401
}

/**
 * Your YouTube (or YouTube Music) account through YouTube's own web API, signed with the cookies
 * from the in-app Google sign-in: who you are, your watch history, likes, playlists, Watch later
 * and subscriptions, and changing them. Every call blocks; run them off the main thread.
 */
class YtWeb(
    private val http: OkHttpClient,
    val site: YtSite,
    private val cookies: () -> String?,
    private val clock: () -> Long = System::currentTimeMillis,
    private val hl: String = "en",
    private val gl: String = "IN",
    /** Where requests go (YouTube itself; a test server in tests). */
    private val base: String = site.origin,
    /** The channel of the account to act as; blank for its main one. Everything asked and told is then that channel's. */
    val page: String = "",
) {
    @Volatile var visitorData: String? = null
    /** How far this device's clock is from YouTube's. A wrong clock (common on car screens) spoils the signature. */
    @Volatile var clockOff: Long = 0
        private set

    val signedIn: Boolean get() = YtAuth.signedIn(cookies())

    // ---- Calls ---------------------------------------------------------------------------------

    /** Another of YouTube's own apps to call as (the TV app, the mobile site). */
    private data class Client(val name: String, val version: String, val number: Int, val ua: String)

    /** POSTs to /youtubei/v1/[endpoint] as you. */
    fun post(endpoint: String, body: JsonObject = JsonObject(emptyMap()), query: String = ""): JsonObject = post(endpoint, body, query, null)

    private fun post(endpoint: String, body: JsonObject, query: String, client: Client?): JsonObject {
        val before = clockOff
        return try {
            ask(endpoint, body, query, client)
        } catch (e: YtWebException) {
            // Turned away, and the clock turned out to be wrong: sign again with YouTube's time.
            if (!e.signedOut || kotlin.math.abs(clockOff - before) < CLOCK_MS) throw e
            ask(endpoint, body, query, client)
        }
    }

    private fun ask(endpoint: String, body: JsonObject, query: String, client: Client?): JsonObject {
        val c = cookies() ?: throw YtWebException(401, "Sign in to YouTube first.")
        val sapisid = YtAuth.sapisid(c) ?: throw YtWebException(401, "Sign in to YouTube again.")
        val name = client?.name ?: site.clientName
        val version = client?.version ?: site.clientVersion
        // The other apps are asked at www.youtube.com (a test server stays a test server).
        val origin = if (client != null) YtSite.YOUTUBE.origin else site.origin
        val url = if (client != null && base == site.origin) origin else base
        val full = buildJsonObject {
            putJsonObject("context") {
                putJsonObject("client") {
                    put("clientName", name)
                    put("clientVersion", version)
                    put("hl", hl)
                    put("gl", gl)
                    visitorData?.let { put("visitorData", it) }
                }
                putJsonObject("user") {
                    put("lockedSafetyMode", false)
                    if (page.isNotBlank()) put("onBehalfOfUser", page)
                }
            }
            body.forEach { (k, v) -> put(k, v) }
        }
        val req = Request.Builder().url("$url/youtubei/v1/$endpoint?prettyPrint=false$query")
            .post(full.toString().toRequestBody(JSON))
            .header("Cookie", c)
            .header("Authorization", YtAuth.header(sapisid, origin, (clock() + clockOff) / 1000))
            .header("Origin", origin)
            .header("X-Origin", origin)
            .header("Referer", "$origin/")
            .header("X-Goog-AuthUser", "0")
            .header("X-Youtube-Client-Name", (client?.number ?: site.clientNumber).toString())
            .header("X-Youtube-Client-Version", version)
            .header("User-Agent", client?.ua ?: USER_AGENT)
            .apply {
                visitorData?.let { header("X-Goog-Visitor-Id", it) }
                if (page.isNotBlank()) header("X-Goog-PageId", page)
            }
            .build()
        http.newCall(req).execute().use { res ->
            val text = res.body?.string().orEmpty()
            res.headers.getDate("Date")?.let { d -> (d.time - clock()).let { off -> clockOff = if (kotlin.math.abs(off) >= CLOCK_MS) off else 0 } }
            if (!res.isSuccessful) throw YtWebException(if (res.code == 401 || res.code == 403 && "SIGNIN" in text) 401 else res.code, explain(res.code), "$endpoint: ${res.code}")
            val o = runCatching { json.parseToJsonElement(text) as JsonObject }.getOrElse { throw YtWebException(502, "YouTube sent something unexpected. Try again.", "$endpoint: ${res.code}, not readable") }
            o.obj("responseContext")?.str("visitorData")?.let { visitorData = it }
            if (o.obj("responseContext")?.obj("mainAppWebResponseContext")?.get("loggedOut")?.let { (it as? JsonPrimitive)?.contentOrNull } == "true") {
                throw YtWebException(401, "Your YouTube sign-in ended. Sign in again.", "$endpoint: ${res.code}, YouTube sees a visitor")
            }
            return o
        }
    }

    private fun browse(browseId: String, params: String? = null): JsonObject =
        post("browse", buildJsonObject { put("browseId", browseId); params?.let { put("params", it) } })

    /** The next page of a list. */
    private fun more(token: String): JsonObject =
        if (site == YtSite.MUSIC) post("browse", JsonObject(emptyMap()), "&ctoken=$token&continuation=$token&type=next")
        else post("browse", buildJsonObject { put("continuation", token) })

    /** Every page of a list (up to [max] items). */
    private fun <T> pages(first: JsonObject, max: Int, read: (JsonElement) -> List<T>, key: (T) -> String): List<T> {
        val out = LinkedHashMap<String, T>()
        var page: JsonObject? = first
        var guard = 0
        while (page != null && out.size < max && guard++ < 40) {
            read(page).forEach { if (out.size < max) out.putIfAbsent(key(it), it) }
            val token = (if (site == YtSite.MUSIC) YtParse.continuation(page) else YtParse.nextPage(page)) ?: break
            page = runCatching { more(token) }.getOrNull()
        }
        return out.values.toList()
    }

    // ---- Who you are -------------------------------------------------------------------------

    fun account(): WebAccount {
        val r = post("account/account_menu")
        YtParse.account(r)?.let { return it }
        // Signed in, but without a name to show (a Google account that never opened a channel).
        if (YtParse.firstString(r["responseContext"] ?: JsonObject(emptyMap()), "loggedOut") == "false") return WebAccount("")
        throw YtWebException(401, "Sign in to YouTube again.", "account/account_menu: 200, no account in it")
    }

    /**
     * Every channel of the account that's signed in, the main one too. YouTube has several lists of
     * them, and not each has them all, so they're put together. [told] gets how each one answered:
     * only names of fields, never what's in them.
     */
    fun channels(told: (String) -> Unit = {}): List<WebProfile> {
        fun switcher(circumstance: String?) = post("account/accounts_list", buildJsonObject {
            put("requestType", "ACCOUNTS_LIST_REQUEST_TYPE_CHANNEL_SWITCHER")
            circumstance?.let { put("callCircumstance", it) }
        })
        var failure: Exception? = null
        val out = ArrayList<WebProfile>()
        for ((name, ask) in listOf<Pair<String, () -> JsonElement>>(
            "switcher" to { switcher("SWITCHING_USERS_FULL") },
            "menu" to { menuSwitcher() },
            "plain" to { switcher(null) },
        )) {
            // One list with another channel in it is enough.
            if (out.any { !it.main }) break
            try {
                val r = ask()
                val l = YtParse.profiles(r)
                told("$name: ${l.size} channels, ${l.count { !it.main }} besides the main one. ${YtParse.profileShape(r)}")
                out += l
            } catch (e: Exception) {
                told("$name: ${(e as? YtWebException)?.detail ?: e.javaClass.simpleName}")
                failure = e
            }
        }
        if (out.isEmpty()) failure?.let { throw it }
        return out.sortedBy { !it.main }.distinctBy { it.pageId }
    }

    /** The list behind "Switch account" in the website's menu. */
    private fun menuSwitcher(): JsonElement {
        val c = cookies() ?: throw YtWebException(401, "Sign in to YouTube first.")
        val req = Request.Builder().url("$base/getAccountSwitcherEndpoint").header("Cookie", c).header("User-Agent", USER_AGENT).header("Referer", site.origin + "/").header("X-Goog-AuthUser", "0")
        YtAuth.sapisid(c)?.let { req.header("Authorization", YtAuth.header(it, site.origin, (clock() + clockOff) / 1000)) }
        http.newCall(req.build()).execute().use { r ->
            if (!r.isSuccessful) throw YtWebException(r.code, explain(r.code), "menu: ${r.code}")
            // It starts with )]}' so that no page can run it as a script.
            val text = r.body?.string().orEmpty().let { it.substring(it.indexOf('{', it.indexOf(")]}'").let { at -> if (at < 0) 0 else at + 4 }).coerceAtLeast(0)) }
            return runCatching { json.parseToJsonElement(text) }.getOrElse { throw YtWebException(502, "YouTube sent something unexpected. Try again.", "menu: ${r.code}, not readable") }
        }
    }

    // ---- Lists ---------------------------------------------------------------------------------

    /** Your watch history (YouTube) or listening history (YouTube Music), newest first. */
    fun history(max: Int = 200): List<WebVideo> =
        if (site == YtSite.MUSIC) pages(browse("FEmusic_history"), max, YtParse::songs) { it.id }
        else pages(browse("FEhistory"), max, YtParse::videos) { it.id }

    /** Your YouTube watch history, newest first, and whether it's switched on. */
    fun watchHistory(max: Int = 200): WebHistory {
        val first = browse("FEhistory")
        return WebHistory(pages(first, max, { (YtParse.items(it)).flatMap { i -> when (i) { is WebItem.V -> listOf(i.video); is WebItem.S -> i.shorts; else -> emptyList() } } }) { it.id }, YtParse.historyPaused(first))
    }

    /** A playlist's videos or songs ("LL" Liked videos, "WL" Watch later, "LM" Liked music...). */
    fun playlistItems(playlistId: String, max: Int = 500): List<WebVideo> {
        val first = browse("VL" + playlistId.removePrefix("VL"))
        return if (site == YtSite.MUSIC) pages(first, max, YtParse::songs) { it.id } else pages(first, max, YtParse::videos) { it.id }
    }

    /** Videos you liked (YouTube) or Liked music (YouTube Music). */
    fun liked(max: Int = 500): List<WebVideo> = playlistItems(if (site == YtSite.MUSIC) "LM" else "LL", max)

    fun watchLater(max: Int = 500): List<WebVideo> = playlistItems("WL", max)

    /** Your playlists (made or saved), without Liked and Watch later. */
    fun playlists(): List<WebPlaylist> {
        if (site == YtSite.MUSIC) {
            val skip = setOf("LM", "SE", "WL", "LL")
            // The library page (as a grid or a list, whichever the account shows).
            val found = runCatching { pages(browse("FEmusic_liked_playlists"), 300, YtParse::musicPlaylists) { it.id } }
            val lists = found.getOrDefault(emptyList()).filter { it.id !in skip }
            if (lists.isNotEmpty()) return lists
            // Nothing read from it: the playlists you can save to (yours, always there).
            val own = runCatching { addToOptions(PROBE_VIDEO).filter { it.id !in skip }.map { it.copy(contains = null) } }.getOrDefault(emptyList())
            if (own.isNotEmpty() || found.isSuccess) return own
            throw found.exceptionOrNull()!!
        }
        val found = runCatching { pages(browse("FEplaylist_aggregation"), 300, YtParse::playlists) { it.id } }.getOrDefault(emptyList())
        if (found.isNotEmpty()) return found.filter { it.id !in setOf("LL", "WL") }
        return addToOptions(PROBE_VIDEO).filter { it.id !in setOf("LL", "WL") }.map { it.copy(contains = null) }
    }

    /** Your playlists with whether each already has [videoId] (for "Save to playlist"). */
    fun addToOptions(videoId: String): List<WebPlaylist> =
        YtParse.addToOptions(post("playlist/get_add_to_playlist", buildJsonObject { putJsonArray("videoIds") { add(videoId) } }))

    /** The channels you're subscribed to. */
    fun subscriptions(max: Int = 1000): List<WebChannel> = pages(browse("FEchannels"), max, YtParse::channels) { it.id }

    /** Your YouTube Music home: songs picked for you (for recommendations). */
    fun musicHome(max: Int = 120): List<WebVideo> = YtParse.songs(browse("FEmusic_home")).take(max)

    /** YouTube's home for you: its suggestions, the Shorts and topics it shows there. */
    fun home(): WebPage = page(browse("FEwhat_to_watch"))

    /** The newest videos of the channels you're subscribed to, as YouTube lists them. */
    fun subscriptionVideos(): WebPage = page(browse("FEsubscriptions"))

    /** Your watch history a page at a time, as far back as YouTube keeps it. */
    fun historyPage(): WebPage = page(browse("FEhistory"))

    /** A playlist a page at a time ("LL" Liked videos, "WL" Watch later). */
    fun playlistPage(playlistId: String): WebPage = page(browse("VL" + playlistId.removePrefix("VL")))

    /** The page after another one, or a topic's videos ([WebChip.token]). */
    fun nextPage(token: String): WebPage = page(more(token))

    private fun page(r: JsonObject): WebPage {
        val items = YtParse.items(r).filter { (it as? WebItem.V)?.video?.upcoming != true }
        return WebPage(YtParse.videos(r).filter { !it.upcoming }, YtParse.nextPage(r), YtParse.shorts(r), YtParse.chips(r), items)
    }

    /** YouTube's results for you, in its order. */
    fun search(query: String, kind: WebSearch = WebSearch.ALL): WebPage =
        page(post("search", buildJsonObject { put("query", query); kind.params?.let { put("params", it) } }))

    fun searchNext(token: String): WebPage = page(post("search", buildJsonObject { put("continuation", token) }))

    /** A list as YouTube plays it, around [videoId]: how a Mix is read, and how it goes on from its last video. */
    fun watchList(playlistId: String, videoId: String = ""): List<WebVideo> = YtParse.panel(
        post("next", buildJsonObject {
            if (videoId.isNotBlank()) put("videoId", videoId)
            put("playlistId", playlistId.removePrefix("VL"))
        }),
    )

    /** What YouTube suggests after [videoId] for you, how you rated it, and what it would play next. */
    fun next(videoId: String): WebNext {
        val r = post("next", buildJsonObject { put("videoId", videoId) })
        val side = YtParse.firstObject(r, "secondaryResults")?.let { page(it) } ?: WebPage(emptyList())
        val pick = YtParse.autoplay(r)
        return WebNext(side, YtParse.likeStatus(r), pick?.let { p -> side.videos.firstOrNull { it.id == p.id } ?: p })
    }

    /** More suggestions beside a video. */
    fun nextRelated(token: String): WebPage = page(post("next", buildJsonObject { put("continuation", token) }))

    /** The start of YouTube's Shorts for you. */
    fun shortsStart(): WebPage {
        val r = post("reel/reel_item_watch", buildJsonObject {
            put("inputType", "REEL_WATCH_INPUT_TYPE_SEEDLESS")
            put("params", "CA8%3D")
            put("disablePlayerResponse", true)
        })
        val token = r.str("sequenceContinuation") ?: YtParse.firstString(r, "sequenceParams") ?: throw YtWebException(502, "YouTube didn't send Shorts.")
        return shortsNext(token)
    }

    fun shortsNext(token: String): WebPage {
        val r = post("reel/reel_watch_sequence", buildJsonObject { put("sequenceParams", token) })
        val next = r.obj("continuationEndpoint")?.obj("continuationCommand")?.str("token") ?: r.str("continuation")
        return WebPage(emptyList(), next, YtParse.shorts(r))
    }

    /** YouTube's suggestions while you type, with your own past searches first (all of them for ""). */
    fun searchSuggestions(query: String): List<String> {
        val c = cookies() ?: return emptyList()
        val root = if (base == site.origin) "https://suggestqueries-clients6.youtube.com" else base
        val q = java.net.URLEncoder.encode(query, "UTF-8")
        val req = Request.Builder().url("$root/complete/search?client=youtube&gs_ri=youtube&ds=yt&hl=$hl&gl=$gl&q=$q")
            .header("Cookie", c).header("User-Agent", USER_AGENT).header("Referer", site.origin + "/").build()
        return http.newCall(req).execute().use { res -> if (res.isSuccessful) YtParse.suggestions(res.body?.string().orEmpty()) else emptyList() }
    }

    // ---- Changes -----------------------------------------------------------------------------

    fun like(videoId: String) { post("like/like", target(videoId)) }
    fun dislike(videoId: String) { post("like/dislike", target(videoId)) }
    fun removeRating(videoId: String) { post("like/removelike", target(videoId)) }

    /** How you rated a video: "LIKE", "DISLIKE" or "INDIFFERENT" (null when unknown). */
    fun rating(videoId: String): String? = YtParse.likeStatus(post("next", buildJsonObject { put("videoId", videoId) }))

    fun subscribe(channelId: String) { post("subscription/subscribe", buildJsonObject { putJsonArray("channelIds") { add(channelId) } }) }
    fun unsubscribe(channelId: String) { post("subscription/unsubscribe", buildJsonObject { putJsonArray("channelIds") { add(channelId) } }) }

    fun addToPlaylist(playlistId: String, videoId: String) {
        post("browse/edit_playlist", buildJsonObject {
            put("playlistId", playlistId.removePrefix("VL"))
            putJsonArray("actions") { add(buildJsonObject { put("action", "ACTION_ADD_VIDEO"); put("addedVideoId", videoId) }) }
        })
    }

    fun removeFromPlaylist(playlistId: String, videoId: String, setVideoId: String? = null) {
        post("browse/edit_playlist", buildJsonObject {
            put("playlistId", playlistId.removePrefix("VL"))
            putJsonArray("actions") {
                add(
                    buildJsonObject {
                        if (setVideoId != null) { put("action", "ACTION_REMOVE_VIDEO"); put("setVideoId", setVideoId); put("removedVideoId", videoId) }
                        else { put("action", "ACTION_REMOVE_VIDEO_BY_VIDEO_ID"); put("removedVideoId", videoId) }
                    },
                )
            }
        })
    }

    /** Makes a playlist ("PRIVATE", "UNLISTED" or "PUBLIC"); returns its id. */
    fun createPlaylist(title: String, privacy: String = "PRIVATE", videoIds: List<String> = emptyList()): String {
        val r = post("playlist/create", buildJsonObject {
            put("title", title.take(150))
            put("privacyStatus", privacy.uppercase())
            if (videoIds.isNotEmpty()) putJsonArray("videoIds") { videoIds.forEach { add(it) } }
        })
        return r.str("playlistId") ?: YtParse.firstString(r, "playlistId") ?: throw YtWebException(500, "YouTube didn't make the playlist.")
    }

    /**
     * Posts a comment on a video as you; returns its id. YouTube's page holds the key for this,
     * so it's read from the video's comments first.
     */
    fun comment(videoId: String, text: String): String {
        val params = createCommentParams(videoId) ?: throw YtWebException(400, "Comments are turned off on this video, or YouTube didn't allow commenting here.")
        val r = post("comment/create_comment", buildJsonObject { put("commentText", text); put("createCommentParams", params) })
        return YtParse.firstString(r, "commentId") ?: ""
    }

    /** Replies to a comment on a video (it must be among the first pages of comments). */
    fun reply(videoId: String, parentCommentId: String, text: String): String {
        val params = replyParams(videoId)[parentCommentId] ?: throw YtWebException(400, "Couldn't reply to that comment here. Try again from YouTube.")
        val r = post("comment/create_comment_reply", buildJsonObject { put("commentText", text); put("createReplyParams", params) })
        return YtParse.firstString(r, "commentId") ?: ""
    }

    private fun commentsPage(videoId: String): JsonObject? {
        val next = post("next", buildJsonObject { put("videoId", videoId) })
        val token = YtParse.commentsToken(next) ?: return null
        return post("next", buildJsonObject { put("continuation", token) })
    }

    private fun createCommentParams(videoId: String): String? =
        commentsPage(videoId)?.let { YtParse.firstString(YtParse.firstObject(it, "createCommentEndpoint") ?: return null, "createCommentParams") }

    private fun replyParams(videoId: String): Map<String, String> {
        val page = commentsPage(videoId) ?: return emptyMap()
        val out = HashMap<String, String>()
        YtParse.collectReplyParams(page, out)
        return out
    }

    /**
     * The "this was watched" links YouTube hands the player for [videoId], which the website's own
     * player calls as you watch. Null when YouTube doesn't hand them out (it sometimes keeps them
     * for its own pages); the app then has YouTube's page do it.
     */
    fun viewing(videoId: String): WebViewing? {
        val ask = buildJsonObject {
            put("videoId", videoId)
            putJsonObject("playbackContext") {
                putJsonObject("contentPlaybackContext") {
                    put("html5Preference", "HTML5_PREF_WANTS")
                    // YouTube Music's player names its version, by the day; without it it may give no links.
                    if (site == YtSite.MUSIC) put("signatureTimestamp", (clock() + clockOff) / 86_400_000L - 1)
                }
            }
            put("racyCheckOk", true)
            put("contentCheckOk", true)
        }
        // The website's own player first; YouTube's TV and mobile apps hand the links out more often.
        // A song is only ever played in YouTube Music: with their links it would count as a video on YouTube.
        val tracking = (if (site == YtSite.MUSIC) listOf(null) else listOf(null, TV, MOBILE)).firstNotNullOfOrNull { client ->
            runCatching { post("player", ask, "", client).obj("playbackTracking") }.getOrElse { e ->
                if (client == null && e is YtWebException && e.signedOut) throw e else null
            }
        } ?: return null
        val playback = tracking.obj("videostatsPlaybackUrl")?.str("baseUrl") ?: return null
        return WebViewing(playback, tracking.obj("videostatsWatchtimeUrl")?.str("baseUrl"), (1..16).map { CPN[random.nextInt(CPN.length)] }.joinToString(""))
    }

    /** The video began at [at] seconds: it goes into your history. */
    fun viewingStarted(v: WebViewing, at: Double = 0.0) = ping(v.playback, v, at, emptyMap())

    /** You watched from [from] to [to] seconds: what YouTube's suggestions learn from. [last]: you left the video. */
    fun viewingWatched(v: WebViewing, from: Double, to: Double, length: Long, last: Boolean = false) {
        val url = v.watchtime ?: return
        ping(url, v, to, buildMap {
            put("st", sec(from)); put("et", sec(to))
            if (length > 0) put("len", length.toString())
            put("state", if (last) "paused" else "playing")
            if (last) put("final", "1")
        })
    }

    private fun sec(s: Double) = String.format(java.util.Locale.US, "%.3f", s.coerceAtLeast(0.0))

    /**
     * Calls one of the links. What they already carry is replaced, not repeated: the link itself
     * says it's for a Short, or gives another length, and YouTube goes by the first it reads.
     */
    private fun ping(url: String, v: WebViewing, at: Double, extra: Map<String, String>) {
        val c = cookies() ?: throw YtWebException(401, "Sign in to YouTube first.")
        val b = url.toHttpUrl().newBuilder()
        // Which player this was: that's how YouTube tells a song in YouTube Music from a video.
        val who = if (site == YtSite.MUSIC) mapOf("c" to site.clientName, "cver" to site.clientVersion) else emptyMap()
        (mapOf("ver" to "2", "cpn" to v.key, "cmt" to sec(at), "el" to "detailpage") + who + extra).forEach { (k, x) -> b.setQueryParameter(k, x) }
        val req = Request.Builder().url(b.build()).header("Cookie", c).header("User-Agent", USER_AGENT).header("Referer", site.origin + "/").header("Origin", site.origin)
        if (page.isNotBlank()) {
            // Said as clearly as in every other call: this is the other channel's, not the main one's.
            req.header("X-Goog-PageId", page)
        }
        if (page.isNotBlank() || site == YtSite.MUSIC) {
            req.header("X-Goog-AuthUser", "0")
            YtAuth.sapisid(c)?.let { req.header("Authorization", YtAuth.header(it, site.origin, (clock() + clockOff) / 1000)) }
        }
        http.newCall(req.build()).execute().use { r ->
            if (!r.isSuccessful) throw YtWebException(r.code, explain(r.code), "watched: ${r.code}")
        }
    }

    /**
     * Clears your whole watch history on YouTube, with the key YouTube's own history page has for
     * its "Clear all watch history" button, then looks again to be sure. It can't be undone.
     */
    fun clearHistory(waitMs: Long = 1_500) {
        val page = browse("FEhistory")
        val before = YtParse.videos(page).map { it.id }.toSet() + YtParse.shorts(page).map { it.id }
        if (before.isEmpty()) return
        val token = YtParse.clearHistoryToken(page) ?: throw YtWebException(501, "YouTube didn't offer to clear your history here.")
        feedback(token)
        repeat(3) { i ->
            if (i > 0) Thread.sleep(waitMs)
            val now = browse("FEhistory")
            if ((YtParse.videos(now) + YtParse.shorts(now)).none { it.id in before }) return
        }
        throw YtWebException(502, "YouTube still shows your history. Check it on YouTube.")
    }

    /** Takes one video out of your YouTube history. False when it isn't found there. */
    fun removeFromHistory(videoId: String, maxPages: Int = 10): Boolean {
        var page: JsonObject? = browse("FEhistory")
        var n = 0
        while (page != null && n++ < maxPages) {
            val item = YtParse.item(page, videoId)
            if (item != null) {
                feedback(YtParse.removeHistoryToken(item) ?: return false)
                return true
            }
            page = YtParse.nextPage(page)?.let { more(it) }
        }
        return false
    }

    private fun feedback(token: String) {
        val r = post("feedback", buildJsonObject {
            putJsonArray("feedbackTokens") { add(token) }
            put("isFeedbackTokenUnencrypted", false)
            put("shouldMerge", false)
        })
        if (YtParse.firstString(r, "isProcessed") != "true") throw YtWebException(502, "YouTube didn't take that change.")
    }

    private fun target(videoId: String) = buildJsonObject { putJsonObject("target") { put("videoId", videoId) } }

    private fun explain(code: Int) = when (code) {
        401 -> "Your YouTube sign-in ended. Sign in again."
        403 -> "YouTube didn't allow that. Sign in again if it keeps happening."
        404 -> "That isn't on YouTube any more."
        429 -> "YouTube asked to slow down. Try again in a minute."
        else -> "Couldn't reach YouTube ($code). Check your connection."
    }

    companion object {
        private val JSON = "application/json".toMediaType()
        /** A clock this far off counts as wrong. */
        private const val CLOCK_MS = 90_000L
        private val json = Json { ignoreUnknownKeys = true }
        /** A desktop browser, like the website itself. */
        const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        private val TV = Client("TVHTML5", "7.20250923.13.00", 7, "Mozilla/5.0 (ChromiumStylePlatform) Cobalt/25.lts.30.1034943-gold (unlike Gecko), Unknown_TV_Unknown_0/Unknown (Unknown, Unknown)")
        private val MOBILE = Client("MWEB", "2.20251106.01.00", 2, "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36")
        /** Any public video, to ask for your playlist list when the library page doesn't give it. */
        private const val PROBE_VIDEO = "dQw4w9WgXcQ"
        private const val CPN = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
        private val random = java.security.SecureRandom()
    }
}

/**
 * Reading YouTube's web answers. The layouts move around, so items are found by name wherever
 * they sit (videoRenderer, the newer lockupViewModel, playlistVideoRenderer, YouTube Music's
 * list items...), in page order, rather than by a fixed path.
 */
object YtParse {
    fun account(r: JsonObject): WebAccount? {
        val h = firstObject(r, "activeAccountHeaderRenderer") ?: return null
        val name = text(h["accountName"]).ifBlank { return null }
        val channelId = all(r, "browseEndpoint").mapNotNull { (it as? JsonObject)?.str("browseId") }.firstOrNull { it.startsWith("UC") }.orEmpty()
        return WebAccount(name, text(h["channelHandle"]), thumb(h["accountPhoto"]), channelId, text(h["email"]))
    }

    private fun profileItems(r: JsonElement) = (all(r, "accountItemRenderer") + all(r, "accountItem")).mapNotNull { it as? JsonObject }.filter { "accountName" in it }

    /** The channels in YouTube's own channel switcher. */
    fun profiles(r: JsonElement): List<WebProfile> = profileItems(r).mapNotNull { a ->
        val name = text(a["accountName"]).ifBlank { return@mapNotNull null }
        fun flag(key: String) = (a[key] as? JsonPrimitive)?.contentOrNull?.toBooleanStrictOrNull()
        val signIn = firstString(a, "signinUrl").orEmpty()
        // The page id stands by itself, in the link that switches to it, or as the first half of "page||account" ("account||" is the main channel).
        val page = firstString(a, "pageId")
            ?: Regex("[?&]pageid=(\\d+)").find(signIn)?.groupValues?.get(1)
            ?: all(a, "datasyncIdToken").mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.firstOrNull()
                ?.split("||")?.takeIf { it.size == 2 && it[1].isNotBlank() }?.first().orEmpty()
        WebProfile(
            name, text(a["channelHandle"]), thumb(a["accountPhoto"]), page, flag("isSelected") == true, flag("hasChannel") != false,
            if (signIn.startsWith("/")) YtSite.YOUTUBE.origin + signIn else signIn,
        )
    }.distinctBy { it.pageId }

    /** The names of the fields around the channels, for a problem report. Nothing that's in them. */
    fun profileShape(r: JsonElement): String {
        val items = profileItems(r)
        if (items.isEmpty()) {
            val keys = LinkedHashSet<String>()
            walk(r) { k, _ -> if ("ccount" in k || "ontents" in k || k.endsWith("Renderer")) keys += k; true }
            return "Fields: " + keys.take(25).joinToString(" ")
        }
        return items.joinToString("; ") { a ->
            val keys = LinkedHashSet<String>()
            walk(a["serviceEndpoint"] ?: a["navigationEndpoint"] ?: JsonObject(emptyMap())) { k, _ -> keys += k; true }
            a.keys.joinToString(" ") + " > " + keys.take(20).joinToString(" ")
        }.take(1500)
    }

    /** Everything in a list, in page order: videos, Mixes, playlists, channels and rows of Shorts. */
    fun items(root: JsonElement): List<WebItem> {
        val out = ArrayList<WebItem>()
        walk(root) { key, value ->
            val o = value as? JsonObject ?: return@walk true
            when (key) {
                in VIDEO -> { classicVideo(o)?.let { out += WebItem.V(it) }; false }
                "lockupViewModel" -> {
                    if (o.str("contentType") == "LOCKUP_CONTENT_TYPE_VIDEO") lockupVideo(o)?.let { out += WebItem.V(it) }
                    else lockupList(o)?.let { out += WebItem.P(it) }
                    false
                }
                in LISTS -> { classicList(o)?.let { out += WebItem.P(it) }; false }
                "channelRenderer", "gridChannelRenderer" -> { channel(o)?.let { out += WebItem.C(it) }; false }
                "shortsLockupViewModel", "reelItemRenderer" -> {
                    val s = shorts(JsonObject(mapOf(key to value)))
                    val before = out.lastOrNull() as? WebItem.S
                    if (before != null) out[out.lastIndex] = WebItem.S(before.shorts + s) else if (s.isNotEmpty()) out += WebItem.S(s)
                    false
                }
                in ADS -> false
                else -> true
            }
        }
        return out.map { if (it is WebItem.S) WebItem.S(it.shorts.distinctBy { v -> v.id }) else it }.distinctBy {
            when (it) { is WebItem.V -> "v" + it.video.id; is WebItem.P -> "p" + it.playlist.id; is WebItem.C -> "c" + it.channel.id; is WebItem.S -> "s" + it.shorts.first().id }
        }
    }

    /** The list beside a video that plays from one (a Mix or a playlist). */
    fun panel(root: JsonElement): List<WebVideo> = all(root, "playlistPanelVideoRenderer").mapNotNull { (it as? JsonObject)?.let(::classicVideo) }.distinctBy { it.id }

    /** What YouTube plays by itself after a video. */
    fun autoplay(r: JsonElement): WebVideo? {
        val card = firstObject(r, "playerOverlayAutoplayRenderer")
        val id = firstObject(r, "autoplayVideo")?.let { firstObject(it, "watchEndpoint")?.str("videoId") } ?: card?.str("videoId") ?: return null
        if (card?.str("videoId") != id) return WebVideo(id, "", thumb = "https://i.ytimg.com/vi/$id/hqdefault.jpg")
        val by = card["byline"]
        return WebVideo(
            id, text(card["videoTitle"]), channel = text(by), channelId = by?.let { firstObject(it, "browseEndpoint")?.str("browseId") }.orEmpty(),
            seconds = seconds(all(card, "thumbnailOverlayTimeStatusRenderer").firstNotNullOfOrNull { text((it as? JsonObject)?.get("text")).ifBlank { null } }.orEmpty()),
            thumb = thumb(card["background"]).ifBlank { "https://i.ytimg.com/vi/$id/hqdefault.jpg" },
            views = text(card["shortViewCountText"]), published = text(card["publishedTimeText"]),
        )
    }

    /** Videos in page order: classic renderers and the newer lockups. */
    fun videos(root: JsonElement): List<WebVideo> {
        val out = ArrayList<WebVideo>()
        walk(root) { key, value ->
            val o = value as? JsonObject ?: return@walk true
            when (key) {
                in VIDEO -> { classicVideo(o)?.let(out::add); false }
                "lockupViewModel" -> {
                    if (o.str("contentType") == "LOCKUP_CONTENT_TYPE_VIDEO") lockupVideo(o)?.let(out::add)
                    false
                }
                in ADS -> false
                else -> true
            }
        }
        return out.distinctBy { it.id }
    }

    /** Shorts in page order (the shelf on Home, a channel's row, the Shorts player's list). */
    fun shorts(root: JsonElement): List<WebVideo> {
        val out = ArrayList<WebVideo>()
        fun add(id: String?, title: String, views: String, thumb: String) {
            if (id.isNullOrBlank()) return
            out += WebVideo(id, title, thumb = thumb.ifBlank { "https://i.ytimg.com/vi/$id/hqdefault.jpg" }, views = views, short = true)
        }
        walk(root) { key, value ->
            val o = value as? JsonObject ?: return@walk true
            when (key) {
                "shortsLockupViewModel" -> {
                    val id = firstObject(o, "reelWatchEndpoint")?.str("videoId") ?: o.str("entityId")?.substringAfterLast("item-", "")
                    val words = o.obj("overlayMetadata")
                    add(id, text(words?.get("primaryText")), text(words?.get("secondaryText")), thumb(o["thumbnailViewModel"] ?: o["thumbnail"]))
                    false
                }
                "reelItemRenderer" -> { add(o.str("videoId"), text(o["headline"]), text(o["viewCountText"]), thumb(o["thumbnail"])); false }
                "reelWatchEndpoint" -> { add(o.str("videoId"), "", "", thumb(o["thumbnail"])); false }
                in ADS -> false
                else -> true
            }
        }
        return out.distinctBy { it.id }
    }

    /** The topics above Home, without "All". */
    fun chips(root: JsonElement): List<WebChip> {
        val out = ArrayList<WebChip>()
        walk(root) { key, value ->
            val o = value as? JsonObject ?: return@walk true
            if (key != "chipCloudChipRenderer" && key != "chipViewModel") return@walk true
            val title = text(o["text"])
            val token = firstObject(o, "continuationCommand")?.str("token")
            if (title.isNotBlank() && token != null && !title.equals("All", ignoreCase = true)) out += WebChip(title, token)
            false
        }
        return out.distinctBy { it.title }
    }

    /**
     * The token for the page after this one: the "loading more" item at the end of the list, not
     * the ones behind the topics or inside a shelf.
     */
    fun nextPage(page: JsonElement): String? {
        var token: String? = null
        var chips = false
        walk(page) { key, value ->
            when (key) {
                "chipCloudChipRenderer", "chipViewModel" -> { chips = true; false }
                "continuationItemRenderer", "continuationItemViewModel" -> { firstString(value, "token")?.let { token = it }; false }
                "videoRenderer", "lockupViewModel", "compactVideoRenderer", "shelfRenderer", "richShelfRenderer", "reelShelfRenderer", "gridShelfViewModel" -> false
                else -> true
            }
        }
        return token ?: if (chips) null else continuation(page)
    }

    /** The card for [videoId] in a list. */
    fun item(page: JsonElement, videoId: String): JsonObject? {
        var found: JsonObject? = null
        walk(page) { key, value ->
            if (found != null) return@walk false
            val o = value as? JsonObject ?: return@walk true
            val id = when (key) {
                "videoRenderer", "compactVideoRenderer", "gridVideoRenderer", "reelItemRenderer" -> o.str("videoId")
                "lockupViewModel" -> o.str("contentId")
                "shortsLockupViewModel" -> firstObject(o, "reelWatchEndpoint")?.str("videoId")
                else -> return@walk true
            }
            if (id == videoId) found = o
            false
        }
        return found
    }

    /** The key behind "Clear all watch history" on the history page (never the one that pauses it). */
    fun clearHistoryToken(page: JsonElement): String? = labelled(page) { "clear" in it && "history" in it && "pause" !in it && "turn" !in it }

    /** Your account has its watch history switched off: the history page offers to turn it on. */
    fun historyPaused(page: JsonElement): Boolean {
        var paused = false
        walk(page) { key, value ->
            val o = value as? JsonObject ?: return@walk !paused
            if (key in BUTTONS) {
                val words = listOf(text(o["text"]), text(o["title"]), text(o["accessibilityText"])).map { it.lowercase() }
                if (words.any { "turn on" in it && "watch history" in it }) paused = true
                return@walk false
            }
            !paused
        }
        return paused
    }

    /** How much of a video you watched, from the red line under its picture. */
    private fun watched(o: JsonObject): Int =
        (firstObject(o, "thumbnailOverlayResumePlaybackRenderer")?.str("percentDurationWatched") ?: firstObject(o, "thumbnailOverlayProgressBarViewModel")?.str("startPercent"))
            ?.toDoubleOrNull()?.toInt()?.coerceIn(0, 100) ?: -1

    /** The key behind "Remove from watch history" on a card. */
    fun removeHistoryToken(card: JsonObject): String? = labelled(card) { "remove from watch history" in it }

    /** The feedback key of the first button or menu row whose words fit. */
    private fun labelled(root: JsonElement, fits: (String) -> Boolean): String? {
        var token: String? = null
        walk(root) { key, value ->
            if (token != null) return@walk false
            val o = value as? JsonObject ?: return@walk true
            if (key !in BUTTONS) return@walk true
            val words = listOf(text(o["text"]), text(o["title"]), text(o["tooltip"]), text(o["accessibilityText"]), firstString(o["accessibility"] ?: JsonObject(emptyMap()), "label").orEmpty())
            if (words.any { fits(it.lowercase()) }) token = firstString(o, "feedbackToken")
            token == null
        }
        return token
    }

    /** The searches in a suggestion answer: a call wrapped around ["typed", [["one", ...], ...]]. */
    fun suggestions(answer: String): List<String> = runCatching {
        val body = answer.substring(answer.indexOf('('), answer.lastIndexOf(')')).removePrefix("(")
        ((Json.parseToJsonElement(body) as JsonArray)[1] as JsonArray).mapNotNull { ((it as? JsonArray)?.firstOrNull() as? JsonPrimitive)?.contentOrNull }
    }.getOrDefault(emptyList()).filter { it.isNotBlank() }

    private val VIDEO = setOf("videoRenderer", "gridVideoRenderer", "compactVideoRenderer", "playlistVideoRenderer", "playlistPanelVideoRenderer")
    /** Playlists and Mixes ("radio" is YouTube's own word for a Mix). */
    private val LISTS = setOf("gridPlaylistRenderer", "playlistRenderer", "compactPlaylistRenderer", "radioRenderer", "compactRadioRenderer", "gridRadioRenderer")
    private val ADS = setOf("adSlotRenderer", "promotedVideoRenderer", "searchPyvRenderer", "promotedSparklesWebRenderer")
    private val LIST_IDS = listOf("PL", "RD", "OL", "UU", "FL", "LL", "WL", "EL")
    private val BUTTONS = setOf("buttonRenderer", "buttonViewModel", "menuServiceItemRenderer", "listItemViewModel", "compactLinkRenderer")

    private fun classicVideo(o: JsonObject): WebVideo? {
        val id = o.str("videoId") ?: return null
        val by = o["ownerText"] ?: o["shortBylineText"] ?: o["longBylineText"]
        val channelId = (by as? JsonObject)?.let { firstObject(it, "browseEndpoint")?.str("browseId") }.orEmpty()
        val length = text(o["lengthText"]).ifBlank {
            all(o, "thumbnailOverlayTimeStatusRenderer").firstNotNullOfOrNull { text((it as? JsonObject)?.get("text")).ifBlank { null } }.orEmpty()
        }
        return WebVideo(
            id = id, title = text(o["title"]), channel = text(by), channelId = channelId,
            seconds = o.str("lengthSeconds")?.toLongOrNull() ?: seconds(length), thumb = thumb(o["thumbnail"]).ifBlank { "https://i.ytimg.com/vi/$id/hqdefault.jpg" },
            setVideoId = o.str("setVideoId"), views = text(o["shortViewCountText"] ?: o["viewCountText"]), published = text(o["publishedTimeText"]),
            avatar = thumb(o["channelThumbnailSupportedRenderers"] ?: o["channelThumbnail"]),
            live = all(o, "style").any { (it as? JsonPrimitive)?.contentOrNull.let { s -> s == "LIVE" || s == "BADGE_STYLE_TYPE_LIVE_NOW" } },
            upcoming = "upcomingEventData" in o,
            watched = watched(o),
            short = all(o, "thumbnailOverlayTimeStatusRenderer").any { (it as? JsonObject)?.str("style") == "SHORTS" },
        )
    }

    private fun classicList(o: JsonObject): WebPlaylist? {
        val id = o.str("playlistId") ?: return null
        val count = text(o["videoCountText"] ?: o["videoCountShortText"]).ifBlank { o.str("videoCount").orEmpty() }
        return WebPlaylist(
            id, text(o["title"]), thumb(o["thumbnail"] ?: o["thumbnails"]), count.filter(Char::isDigit).toIntOrNull() ?: -1,
            owner = text(o["shortBylineText"] ?: o["longBylineText"]), first = o.obj("navigationEndpoint")?.obj("watchEndpoint")?.str("videoId").orEmpty(),
        )
    }

    /** A playlist, podcast or Mix card; null for cards that open something else (a game, a film). */
    private fun lockupList(o: JsonObject): WebPlaylist? {
        val id = o.str("contentId")?.takeIf { i -> o.str("contentType") == "LOCKUP_CONTENT_TYPE_PLAYLIST" || LIST_IDS.any { i.startsWith(it) } } ?: return null
        val meta = o.obj("metadata")?.obj("lockupMetadataViewModel")
        val pictures = o.obj("contentImage") ?: JsonObject(emptyMap())
        val badge = all(pictures, "thumbnailBadgeViewModel").mapNotNull { (it as? JsonObject)?.str("text") }.firstOrNull { it.any(Char::isDigit) }
        // The badge's own little icon is a "sources" too: the picture is the one with an address.
        val image = all(pictures, "sources").firstNotNullOfOrNull { s -> ((s as? JsonArray)?.lastOrNull() as? JsonObject)?.str("url") }
        val by = (all(meta ?: JsonObject(emptyMap()), "metadataRows").firstOrNull() as? JsonArray)?.firstOrNull()
            ?.let { row -> ((row as? JsonObject)?.get("metadataParts") as? JsonArray)?.map { text((it as? JsonObject)?.get("text")) } }.orEmpty()
        val watch = all(o.obj("rendererContext") ?: JsonObject(emptyMap()), "watchEndpoint").firstNotNullOfOrNull { (it as? JsonObject)?.str("videoId") }
        return WebPlaylist(
            id, meta?.obj("title")?.str("content").orEmpty(), image.orEmpty(), badge?.filter(Char::isDigit)?.toIntOrNull() ?: -1,
            owner = by.filter { it.isNotBlank() && it != "Playlist" && !it.startsWith("Updated") && !it.startsWith("View full") }.firstOrNull().orEmpty(), first = watch.orEmpty(),
        )
    }

    private fun lockupVideo(o: JsonObject): WebVideo? {
        val id = o.str("contentId") ?: return null
        val meta = o.obj("metadata")?.obj("lockupMetadataViewModel")
        val title = meta?.obj("title")?.str("content").orEmpty()
        val rows = all(meta ?: JsonObject(emptyMap()), "metadataRows").firstOrNull() as? JsonArray
        val parts = rows?.map { row -> (row as? JsonObject)?.get("metadataParts")?.let { it as? JsonArray }?.mapNotNull { p -> (p as? JsonObject)?.let { x -> x.obj("text")?.str("content")?.let { c ->
            // Beside a video it writes "210M" with a small picture for the word.
            if (c.none { it == ' ' } && x.str("accessibilityLabel").orEmpty().contains("view", ignoreCase = true) && !c.contains("view", ignoreCase = true)) "$c views" else c } } }.orEmpty() }.orEmpty()
        val channel = parts.firstOrNull()?.firstOrNull().orEmpty()
        val second = parts.getOrNull(1).orEmpty()
        val channelId = all(meta ?: JsonObject(emptyMap()), "browseEndpoint").mapNotNull { (it as? JsonObject)?.str("browseId") }.firstOrNull { it.startsWith("UC") }.orEmpty()
        val badges = all(o.obj("contentImage") ?: JsonObject(emptyMap()), "thumbnailBadgeViewModel").mapNotNull { (it as? JsonObject)?.str("text") }
        val length = badges.firstOrNull { it.matches(Regex("\\d+(:\\d{2})+")) }.orEmpty()
        val image = all(o.obj("contentImage") ?: JsonObject(emptyMap()), "sources").firstOrNull()?.let { s -> (s as? JsonArray)?.lastOrNull()?.let { (it as? JsonObject)?.str("url") } }
        return WebVideo(
            id = id, title = title, channel = channel, channelId = channelId, seconds = seconds(length),
            thumb = image ?: "https://i.ytimg.com/vi/$id/hqdefault.jpg",
            views = second.firstOrNull { it.contains("view", ignoreCase = true) || it.contains("watching", ignoreCase = true) }.orEmpty(),
            published = second.firstOrNull { it.contains("ago", ignoreCase = true) || it.contains("Streamed") }.orEmpty(),
            avatar = thumb(meta?.get("image")),
            live = badges.any { it.equals("LIVE", ignoreCase = true) },
            watched = watched(o),
            upcoming = badges.any { it.equals("UPCOMING", ignoreCase = true) || it.equals("PREMIERE", ignoreCase = true) },
        )
    }

    /** YouTube Music songs (list rows), in page order. */
    fun songs(root: JsonElement): List<WebVideo> {
        val out = ArrayList<WebVideo>()
        walk(root) { key, value ->
            val o = value as? JsonObject ?: return@walk true
            when (key) {
                "musicResponsiveListItemRenderer" -> { song(o)?.let(out::add); false }
                "musicTwoRowItemRenderer" -> {
                    // Song cards on Home (albums and playlists here have no watch link of their own).
                    val watch = o.obj("navigationEndpoint")?.obj("watchEndpoint")
                    val id = watch?.str("videoId")
                    if (id != null) out += WebVideo(id, text(o["title"]), artists = listOfNotNull(text(o["subtitle"]).split(" • ").lastOrNull()?.takeIf { it.isNotBlank() }),
                        thumb = thumb(o["thumbnailRenderer"]))
                    false
                }
                else -> true
            }
        }
        return out.distinctBy { it.id }
    }

    private fun song(o: JsonObject): WebVideo? {
        val flex = (o["flexColumns"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.obj("musicResponsiveListItemFlexColumnRenderer")?.obj("text") }
        val id = o.obj("playlistItemData")?.str("videoId")
            ?: flex.firstOrNull()?.let { firstObject(it, "watchEndpoint")?.str("videoId") }
            ?: firstObject(o.obj("overlay") ?: JsonObject(emptyMap()), "watchEndpoint")?.str("videoId")
            ?: return null
        val title = flex.getOrNull(0)?.let { text(it) }.orEmpty()
        val runs = flex.drop(1).flatMap { (it["runs"] as? JsonArray).orEmpty().mapNotNull { r -> r as? JsonObject } }
        fun pageType(r: JsonObject) = firstObject(r, "browseEndpointContextMusicConfig")?.str("pageType")
        val artists = runs.filter { pageType(it) == "MUSIC_PAGE_TYPE_ARTIST" || pageType(it) == "MUSIC_PAGE_TYPE_USER_CHANNEL" }.mapNotNull { it.str("text") }
            .ifEmpty { listOfNotNull(runs.firstOrNull()?.str("text")?.takeIf { it.isNotBlank() && it != " • " }) }
        val album = runs.firstOrNull { pageType(it) == "MUSIC_PAGE_TYPE_ALBUM" }?.str("text").orEmpty()
        val length = (o["fixedColumns"] as? JsonArray)?.firstNotNullOfOrNull { (it as? JsonObject)?.obj("musicResponsiveListItemFixedColumnRenderer")?.let { f -> text(f["text"]) } }
            ?: runs.mapNotNull { it.str("text") }.firstOrNull { it.matches(Regex("\\d+(:\\d{2})+")) }.orEmpty()
        return WebVideo(
            id = id, title = title, channel = artists.joinToString(", "), seconds = seconds(length),
            thumb = thumb(o["thumbnail"]), setVideoId = o.obj("playlistItemData")?.str("playlistSetVideoId"), artists = artists, album = album,
        )
    }

    /** YouTube playlists (library page lockups and older grid items). */
    fun playlists(root: JsonElement): List<WebPlaylist> {
        val out = ArrayList<WebPlaylist>()
        walk(root) { key, value ->
            val o = value as? JsonObject ?: return@walk true
            when (key) {
                "lockupViewModel" -> { if (o.str("contentType") != "LOCKUP_CONTENT_TYPE_VIDEO") lockupList(o)?.let(out::add); false }
                in LISTS -> { classicList(o)?.let(out::add); false }
                else -> true
            }
        }
        return out.distinctBy { it.id }
    }

    /** YouTube Music library playlists (cards). */
    fun musicPlaylists(root: JsonElement): List<WebPlaylist> {
        val out = ArrayList<WebPlaylist>()
        walk(root) { key, value ->
            val o = value as? JsonObject ?: return@walk true
            if (key != "musicTwoRowItemRenderer" && key != "musicResponsiveListItemRenderer") return@walk true
            val browseId = o.obj("navigationEndpoint")?.obj("browseEndpoint")?.str("browseId")
                ?: (o["title"] ?: o["flexColumns"])?.let { firstObject(it, "browseEndpoint")?.str("browseId") }
            if (browseId != null && browseId.startsWith("VL")) {
                // A card (title and subtitle) or a row in the list view (columns of text).
                val cols = (o["flexColumns"] as? JsonArray)?.map { text((it as? JsonObject)?.obj("musicResponsiveListItemFlexColumnRenderer")?.get("text")) }.orEmpty()
                val title = if (key == "musicTwoRowItemRenderer") text(o["title"]) else cols.firstOrNull().orEmpty()
                val sub = if (key == "musicTwoRowItemRenderer") text(o["subtitle"]) else cols.drop(1).joinToString(" • ")
                val art = thumb(o["thumbnailRenderer"] ?: o["thumbnail"])
                val count = Regex("([\\d,]+) (songs|tracks|videos|episodes)").find(sub)?.groupValues?.get(1)?.filter(Char::isDigit)?.toIntOrNull() ?: -1
                if (title.isNotBlank()) out += WebPlaylist(browseId.removePrefix("VL"), title, art, count, sub)
            }
            false
        }
        return out.distinctBy { it.id }
    }

    fun addToOptions(r: JsonObject): List<WebPlaylist> = all(r, "playlistAddToOptionRenderer").mapNotNull { e ->
        val o = e as? JsonObject ?: return@mapNotNull null
        val id = o.str("playlistId") ?: return@mapNotNull null
        WebPlaylist(id, text(o["title"]), contains = o.str("containsSelectedVideos") == "ALL")
    }

    fun channels(root: JsonElement): List<WebChannel> {
        val out = ArrayList<WebChannel>()
        walk(root) { key, value ->
            val o = value as? JsonObject ?: return@walk true
            if (key != "channelRenderer" && key != "gridChannelRenderer") return@walk true
            channel(o)?.let(out::add)
            false
        }
        return out.distinctBy { it.id }
    }

    private fun channel(o: JsonObject): WebChannel? = o.str("channelId")?.let { id ->
        // The subscriber count sits in videoCountText on these pages (YouTube's quirk).
        val subs = listOf(text(o["subscriberCountText"]), text(o["videoCountText"])).firstOrNull { it.contains("subscriber", ignoreCase = true) }.orEmpty()
        WebChannel(id, text(o["title"]), thumb(o["thumbnail"]), subs)
    }

    fun likeStatus(r: JsonObject): String? = firstString(r, "likeStatus")

    /** The token that opens a video's comments. */
    fun commentsToken(next: JsonObject): String? {
        // The comments section (sectionIdentifier "comment-item-section"), else any comments entry point.
        all(next, "itemSectionRenderer").forEach { s ->
            val o = s as? JsonObject ?: return@forEach
            if (o.str("sectionIdentifier") == "comment-item-section") firstObject(o, "continuationCommand")?.let { c -> firstString(c, "token")?.let { return it } }
        }
        return null
    }

    /** comment id → the key for replying to it, from a comments page. */
    fun collectReplyParams(root: JsonElement, out: MutableMap<String, String>) {
        walk(root) { _, value ->
            val o = value as? JsonObject ?: return@walk true
            val id = o.str("commentId")
            if (id != null) {
                firstObject(o, "createCommentReplyEndpoint")?.str("createReplyParams")?.let { out.putIfAbsent(id, it) }
            }
            true
        }
    }

    /** The next page's token in a list, if there is one. */
    fun continuation(page: JsonElement): String? {
        all(page, "continuationCommand").forEach { c -> firstString(c, "token")?.let { return it } }
        all(page, "nextContinuationData").forEach { c -> (c as? JsonObject)?.str("continuation")?.let { return it } }
        return null
    }

    // ---- Helpers ---------------------------------------------------------------------------------

    /** Text from {"simpleText": ...}, {"runs": [...]}, {"content": ...} or a plain string. */
    fun text(e: JsonElement?): String = when (e) {
        null -> ""
        is JsonPrimitive -> e.contentOrNull.orEmpty()
        is JsonObject -> e.str("simpleText") ?: e.str("content")
            ?: (e["runs"] as? JsonArray)?.joinToString("") { (it as? JsonObject)?.str("text").orEmpty() }
            ?: (e["text"]?.let { text(it) }).orEmpty()
        else -> ""
    }

    /** The biggest thumbnail anywhere under [e]. */
    fun thumb(e: JsonElement?): String {
        if (e == null) return ""
        val list = (all(e, "thumbnails").firstOrNull() as? JsonArray) ?: (all(e, "sources").firstOrNull() as? JsonArray) ?: return ""
        val url = (list.lastOrNull() as? JsonObject)?.str("url").orEmpty()
        return if (url.startsWith("//")) "https:$url" else url
    }

    /** "4:05" or "1:02:03" in seconds. */
    fun seconds(text: String): Long {
        val parts = text.trim().split(':').map { it.trim().toLongOrNull() ?: return 0 }
        return parts.fold(0L) { acc, p -> acc * 60 + p }
    }

    /** Visits every (key, value) in document order; [visit] returns false to skip what's inside. */
    fun walk(root: JsonElement, visit: (String, JsonElement) -> Boolean) {
        fun go(e: JsonElement) {
            when (e) {
                is JsonObject -> e.forEach { (k, v) -> if (visit(k, v)) go(v) }
                is JsonArray -> e.forEach { go(it) }
                else -> Unit
            }
        }
        go(root)
    }

    /** Every value stored under [key], anywhere under [root]. */
    fun all(root: JsonElement, key: String): List<JsonElement> {
        val out = ArrayList<JsonElement>()
        walk(root) { k, v -> if (k == key) out += v; true }
        return out
    }

    fun firstObject(root: JsonElement, key: String): JsonObject? = all(root, key).firstNotNullOfOrNull { it as? JsonObject }
    fun firstString(root: JsonElement, key: String): String? = all(root, key).firstNotNullOfOrNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf { s -> s.isNotBlank() } }
}

internal fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
internal fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
