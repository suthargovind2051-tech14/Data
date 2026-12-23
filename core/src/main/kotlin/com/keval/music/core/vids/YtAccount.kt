package com.keval.music.core.vids

import com.keval.music.core.Iso8601Duration
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/** Your YouTube channel, as signed in to Vids. */
data class YtMe(val channelId: String, val title: String, val avatar: String, val handle: String, val likesPlaylist: String)

/** One of your subscriptions: its id (to unsubscribe) and the channel. */
data class YtSub(val id: String, val channel: Channel)

/**
 * The YouTube account features Vids offers through YouTube's official API, with the access token
 * from Google sign-in: your subscriptions (and subscribing), likes and dislikes, your playlists
 * (private ones too) and adding to them, and posting comments and replies. Watch history isn't
 * part of the API, so it isn't here. All calls block; run them off the main thread.
 */
class YtAccountApi(
    private val http: OkHttpClient = OkHttpClient(),
    private val base: String = "https://www.googleapis.com/youtube/v3/",
) {
    /** [code] is the HTTP status; [reason] YouTube's reason ("quotaExceeded", ...). */
    class ApiException(message: String, val code: Int, val reason: String?) : IOException(message)

    private val json = Json { ignoreUnknownKeys = true }
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    fun me(token: String): YtMe {
        val body = get(url("channels") { add("part", "snippet,contentDetails"); add("mine", "true") }, token)
        val c = json.decodeFromString(ChannelList.serializer(), body).items.firstOrNull()
            ?: throw ApiException("This Google account has no YouTube channel yet.", 404, "channelNotFound")
        return YtMe(
            channelId = c.id,
            title = c.snippet?.title.orEmpty(),
            avatar = c.snippet?.thumbnails?.best().orEmpty(),
            handle = c.snippet?.customUrl.orEmpty(),
            likesPlaylist = c.contentDetails?.relatedPlaylists?.likes.orEmpty(),
        )
    }

    /** All your subscriptions, A to Z. */
    fun subscriptions(token: String, limit: Int = 1000): List<YtSub> {
        val out = ArrayList<YtSub>()
        var page: String? = null
        do {
            val body = get(url("subscriptions") {
                add("part", "snippet"); add("mine", "true"); add("maxResults", "50"); add("order", "alphabetical")
                page?.let { add("pageToken", it) }
            }, token)
            val res = json.decodeFromString(SubList.serializer(), body)
            res.items.forEach { s ->
                val id = s.snippet?.resourceId?.channelId ?: return@forEach
                out += YtSub(s.id, Channel(channelUrl(id), s.snippet.title, s.snippet.thumbnails?.best().orEmpty()))
            }
            page = res.nextPageToken
        } while (page != null && out.size < limit)
        return out
    }

    /** Subscribes; returns the new subscription's id. */
    fun subscribe(token: String, channelId: String): String {
        val body = buildJsonObject {
            putJsonObject("snippet") { putJsonObject("resourceId") { put("kind", "youtube#channel"); put("channelId", channelId) } }
        }
        val res = send("POST", url("subscriptions") { add("part", "snippet") }, token, body.toString())
        return json.decodeFromString(IdOnly.serializer(), res).id
    }

    /** The subscription id for a channel you subscribe to, or null. */
    fun subscriptionFor(token: String, channelId: String): String? {
        val body = get(url("subscriptions") { add("part", "id"); add("mine", "true"); add("forChannelId", channelId) }, token)
        return json.decodeFromString(SubList.serializer(), body).items.firstOrNull()?.id
    }

    fun unsubscribe(token: String, subscriptionId: String) {
        send("DELETE", url("subscriptions") { add("id", subscriptionId) }, token, null)
    }

    /** "like", "dislike" or "none". */
    fun rate(token: String, videoId: String, rating: String) {
        send("POST", url("videos/rate") { add("id", videoId); add("rating", rating) }, token, "")
    }

    /** How you rated these videos: "like", "dislike" or "none". */
    fun ratings(token: String, ids: List<String>): Map<String, String> {
        if (ids.isEmpty()) return emptyMap()
        val body = get(url("videos/getRating") { add("id", ids.take(50).joinToString(",")) }, token)
        return json.decodeFromString(RatingList.serializer(), body).items.associate { it.videoId to it.rating }
    }

    /** Your playlists (private and unlisted too), newest first as YouTube lists them. */
    fun playlists(token: String): List<PlaylistItem> {
        val out = ArrayList<PlaylistItem>()
        var page: String? = null
        do {
            val body = get(url("playlists") {
                add("part", "snippet,contentDetails,status"); add("mine", "true"); add("maxResults", "50")
                page?.let { add("pageToken", it) }
            }, token)
            val res = json.decodeFromString(PlaylistList.serializer(), body)
            res.items.forEach { p ->
                out += PlaylistItem(
                    url = "https://www.youtube.com/playlist?list=${p.id}",
                    name = p.snippet?.title.orEmpty(),
                    thumb = p.snippet?.thumbnails?.best().orEmpty(),
                    count = p.contentDetails?.itemCount?.toLong() ?: -1,
                    by = p.status?.privacyStatus?.replaceFirstChar { it.uppercase() }.orEmpty(),
                )
            }
            page = res.nextPageToken
        } while (page != null && out.size < 500)
        return out
    }

    /** The videos in one of your playlists (Liked videos too), up to [limit], with length and views. */
    fun playlistVideos(token: String, playlistId: String, limit: Int = 200): List<Video> {
        val ids = ArrayList<String>()
        var page: String? = null
        do {
            val body = get(url("playlistItems") {
                add("part", "contentDetails"); add("playlistId", playlistId); add("maxResults", "50")
                page?.let { add("pageToken", it) }
            }, token)
            val res = json.decodeFromString(ItemList.serializer(), body)
            res.items.mapNotNullTo(ids) { it.contentDetails?.videoId }
            page = res.nextPageToken
        } while (page != null && ids.size < limit)
        return videos(token, ids.take(limit))
    }

    /** Details of videos by id (title, channel, length, views), in the same order; gone ones left out. */
    fun videos(token: String, ids: List<String>): List<Video> {
        val byId = HashMap<String, Video>()
        ids.distinct().chunked(50).forEach { chunk ->
            val body = get(url("videos") { add("part", "snippet,contentDetails,statistics"); add("id", chunk.joinToString(",")) }, token)
            json.decodeFromString(VideoList.serializer(), body).items.forEach { v ->
                val s = v.snippet
                byId[v.id] = Video(
                    id = v.id,
                    title = s?.title.orEmpty(),
                    channel = s?.channelTitle.orEmpty(),
                    channelUrl = s?.channelId?.let(::channelUrl).orEmpty(),
                    thumb = s?.thumbnails?.best().orEmpty(),
                    durationSec = Iso8601Duration.toSeconds(v.contentDetails?.duration),
                    views = v.statistics?.viewCount?.toLongOrNull() ?: -1,
                    live = s?.liveBroadcastContent == "live",
                )
            }
        }
        return ids.mapNotNull { byId[it] }
    }

    /** Adds a video to one of your playlists. */
    fun addToPlaylist(token: String, playlistId: String, videoId: String) {
        val body = buildJsonObject {
            putJsonObject("snippet") {
                put("playlistId", playlistId)
                putJsonObject("resourceId") { put("kind", "youtube#video"); put("videoId", videoId) }
            }
        }
        send("POST", url("playlistItems") { add("part", "snippet") }, token, body.toString())
    }

    /** Makes a playlist; returns its id. [privacy] is "private", "unlisted" or "public". */
    fun createPlaylist(token: String, title: String, privacy: String = "private"): String {
        val body = buildJsonObject {
            putJsonObject("snippet") { put("title", title) }
            putJsonObject("status") { put("privacyStatus", privacy) }
        }
        val res = send("POST", url("playlists") { add("part", "snippet,status") }, token, body.toString())
        return json.decodeFromString(IdOnly.serializer(), res).id
    }

    /** Posts a comment on a video; returns the new comment's id. */
    fun comment(token: String, videoId: String, text: String): String {
        val body = buildJsonObject {
            putJsonObject("snippet") {
                put("videoId", videoId)
                putJsonObject("topLevelComment") { putJsonObject("snippet") { put("textOriginal", text) } }
            }
        }
        val res = send("POST", url("commentThreads") { add("part", "snippet") }, token, body.toString())
        return json.decodeFromString(IdOnly.serializer(), res).id
    }

    /** Replies to a comment; returns the reply's id. */
    fun reply(token: String, parentId: String, text: String): String {
        val body = buildJsonObject { putJsonObject("snippet") { put("parentId", parentId); put("textOriginal", text) } }
        val res = send("POST", url("comments") { add("part", "snippet") }, token, body.toString())
        return json.decodeFromString(IdOnly.serializer(), res).id
    }

    // ---- HTTP ------------------------------------------------------------------------------------

    private fun url(path: String, params: HttpUrl.Builder.() -> Unit): HttpUrl = (base + path).toHttpUrl().newBuilder().apply(params).build()
    private fun HttpUrl.Builder.add(k: String, v: String) { addQueryParameter(k, v) }

    private fun get(url: HttpUrl, token: String): String = send("GET", url, token, null)

    private fun send(method: String, url: HttpUrl, token: String, body: String?): String {
        val b = Request.Builder().url(url).header("Authorization", "Bearer $token")
        when (method) {
            "GET" -> b.get()
            "DELETE" -> b.delete()
            else -> b.method(method, (body ?: "").toRequestBody(jsonType))
        }
        http.newCall(b.build()).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (resp.isSuccessful) return text
            throw errorFor(resp.code, text)
        }
    }

    private fun errorFor(code: Int, body: String): ApiException {
        val err = runCatching { json.decodeFromString(ErrorWrap.serializer(), body).error }.getOrNull()
        val reason = err?.errors?.firstOrNull()?.reason ?: err?.status
        val detail = err?.message.orEmpty()
        val message = when {
            code == 401 -> "Your YouTube sign-in has expired. Sign in again."
            reason == "accessNotConfigured" || reason == "SERVICE_DISABLED" || detail.contains("has not been used in project", true) ->
                "YouTube access isn't turned on yet (YouTube Data API v3 in Google Cloud)."
            reason == "insufficientPermissions" || reason == "ACCESS_TOKEN_SCOPE_INSUFFICIENT" ->
                "The app wasn't given permission to manage your YouTube account. Sign in again and allow it."
            reason == "quotaExceeded" -> "YouTube's daily limit is used up. It resets tomorrow."
            reason == "subscriptionDuplicate" -> "You're already subscribed."
            reason == "commentsDisabled" -> "Comments are turned off for this video."
            reason == "youtubeSignupRequired" || reason == "channelNotFound" -> "This Google account has no YouTube channel yet."
            reason == "playlistNotFound" -> "That playlist is gone."
            detail.isNotBlank() -> detail
            else -> "YouTube error ($code)."
        }
        return ApiException(message, code, reason)
    }

    companion object {
        fun channelUrl(channelId: String) = "https://www.youtube.com/channel/$channelId"

        /** The channel id in a channel link ("…/channel/UC…"), or null. */
        fun channelId(url: String): String? = Regex("/channel/(UC[A-Za-z0-9_-]{22})").find(url)?.groupValues?.get(1)

        /** The playlist id in a playlist link ("…?list=PL…"), or null. */
        fun playlistId(url: String): String? = Regex("[?&]list=([A-Za-z0-9_-]+)").find(url)?.groupValues?.get(1)
    }

    @Serializable private data class Thumb(val url: String = "")
    @Serializable private data class Thumbs(val default: Thumb? = null, val medium: Thumb? = null, val high: Thumb? = null) {
        fun best(): String = (high ?: medium ?: default)?.url.orEmpty()
    }
    @Serializable private data class ChannelList(val items: List<ChannelRes> = emptyList())
    @Serializable private data class ChannelRes(val id: String, val snippet: ChannelSnippet? = null, val contentDetails: ChannelDetails? = null)
    @Serializable private data class ChannelSnippet(val title: String = "", val customUrl: String = "", val thumbnails: Thumbs? = null)
    @Serializable private data class ChannelDetails(val relatedPlaylists: Related? = null)
    @Serializable private data class Related(val likes: String? = null)
    @Serializable private data class SubList(val items: List<SubRes> = emptyList(), val nextPageToken: String? = null)
    @Serializable private data class SubRes(val id: String, val snippet: SubSnippet? = null)
    @Serializable private data class SubSnippet(val title: String = "", val resourceId: ResourceId? = null, val thumbnails: Thumbs? = null)
    @Serializable private data class ResourceId(val channelId: String? = null, val videoId: String? = null)
    @Serializable private data class IdOnly(val id: String = "")
    @Serializable private data class RatingList(val items: List<RatingRes> = emptyList())
    @Serializable private data class RatingRes(val videoId: String, val rating: String = "none")
    @Serializable private data class PlaylistList(val items: List<PlaylistRes> = emptyList(), val nextPageToken: String? = null)
    @Serializable private data class PlaylistRes(val id: String, val snippet: PlaylistSnippet? = null, val contentDetails: Count? = null, val status: Status? = null)
    @Serializable private data class PlaylistSnippet(val title: String = "", val thumbnails: Thumbs? = null)
    @Serializable private data class Count(val itemCount: Int = 0)
    @Serializable private data class Status(val privacyStatus: String? = null)
    @Serializable private data class ItemList(val items: List<ItemRes> = emptyList(), val nextPageToken: String? = null)
    @Serializable private data class ItemRes(val contentDetails: ItemDetails? = null)
    @Serializable private data class ItemDetails(val videoId: String? = null)
    @Serializable private data class VideoList(val items: List<VideoRes> = emptyList())
    @Serializable private data class VideoRes(val id: String, val snippet: VideoSnippet? = null, val contentDetails: VideoDetails? = null, val statistics: Stats? = null)
    @Serializable private data class VideoSnippet(
        val title: String = "", val channelId: String? = null, val channelTitle: String = "",
        val thumbnails: Thumbs? = null, val liveBroadcastContent: String? = null,
    )
    @Serializable private data class VideoDetails(val duration: String? = null)
    @Serializable private data class Stats(val viewCount: String? = null)
    @Serializable private data class ErrorWrap(val error: ErrorBody? = null)
    @Serializable private data class ErrorBody(val message: String = "", val status: String? = null, val errors: List<ErrorItem> = emptyList())
    @Serializable private data class ErrorItem(val reason: String? = null)
}
