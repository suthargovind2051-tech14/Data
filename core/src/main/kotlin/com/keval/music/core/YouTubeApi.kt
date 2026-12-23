package com.keval.music.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

class YouTubeApiException(message: String, val reason: String? = null) : IOException(message)

data class SearchPage(val tracks: List<Track>, val nextPageToken: String?)

/**
 * Thin client for the official YouTube Data API v3 (search, video details, playlists) plus the
 * key-less oEmbed endpoint used for pasted links. Calls are blocking; run them off the main thread.
 */
class YouTubeApi(
    private val http: OkHttpClient = defaultClient(),
    private val apiBase: String = "https://www.googleapis.com/youtube/v3/",
    private val oembedBase: String = "https://www.youtube.com/oembed",
    /** Sent with every Data API call so keys restricted to the Android app keep working. */
    private val extraHeaders: Map<String, String> = emptyMap(),
) {
    private val json = Json { ignoreUnknownKeys = true }

    fun search(query: String, apiKey: String, musicOnly: Boolean = true, pageToken: String? = null): SearchPage {
        requireKey(apiKey)
        val url = apiUrl("search").newBuilder()
            .addQueryParameter("part", "snippet")
            .addQueryParameter("type", "video")
            .addQueryParameter("videoEmbeddable", "true")
            .addQueryParameter("maxResults", "25")
            .addQueryParameter("q", query)
            .addQueryParameter("key", apiKey)
            .apply {
                if (musicOnly) addQueryParameter("videoCategoryId", "10")
                if (pageToken != null) addQueryParameter("pageToken", pageToken)
            }.build()
        val page = json.decodeFromString(SearchResponse.serializer(), get(url, apiKey = true))
        val ids = page.items.mapNotNull { it.id.videoId }
        val details = videos(ids, apiKey).associateBy { it.videoId }
        // Keep YouTube's relevance order; drop anything the details call says can't be embedded.
        val tracks = ids.mapNotNull { details[it] }
        return SearchPage(tracks, page.nextPageToken)
    }

    /** Full details (with durations) for up to 50 ids per request. Non-embeddable videos are dropped. */
    fun videos(ids: List<String>, apiKey: String): List<Track> {
        if (ids.isEmpty()) return emptyList()
        requireKey(apiKey)
        return ids.distinct().chunked(50).flatMap { chunk ->
            val url = apiUrl("videos").newBuilder()
                .addQueryParameter("part", "snippet,contentDetails,status")
                .addQueryParameter("id", chunk.joinToString(","))
                .addQueryParameter("key", apiKey)
                .build()
            val resp = json.decodeFromString(VideosResponse.serializer(), get(url, apiKey = true))
            val byId = resp.items.filter { it.status?.embeddable != false }.associateBy { it.id }
            chunk.mapNotNull { id ->
                val v = byId[id] ?: return@mapNotNull null
                val (title, artist) = TrackText.split(v.snippet.title, v.snippet.channelTitle)
                Track(id, title, artist, Iso8601Duration.toSeconds(v.contentDetails?.duration))
            }
        }
    }

    /** Resolves a pasted link. Works without an API key (oEmbed), with richer data when one is set. */
    fun resolveVideo(videoId: String, apiKey: String?): Track {
        if (!apiKey.isNullOrBlank()) {
            videos(listOf(videoId), apiKey).firstOrNull()?.let { return it }
            throw YouTubeApiException("This video can't be played in other apps (the uploader disabled it).", "notEmbeddable")
        }
        val url = oembedBase.toHttpUrl().newBuilder()
            .addQueryParameter("url", "https://www.youtube.com/watch?v=$videoId")
            .addQueryParameter("format", "json")
            .build()
        val o = json.decodeFromString(OEmbed.serializer(), get(url, apiKey = false))
        val (title, artist) = TrackText.split(o.title, o.author_name)
        return Track(videoId, title, artist)
    }

    /** All playable songs of a YouTube playlist (up to [limit]). */
    fun playlist(playlistId: String, apiKey: String, limit: Int = 300): Pair<String, List<Track>> {
        requireKey(apiKey)
        val meta = apiUrl("playlists").newBuilder()
            .addQueryParameter("part", "snippet")
            .addQueryParameter("id", playlistId)
            .addQueryParameter("key", apiKey)
            .build()
        val title = json.decodeFromString(PlaylistsResponse.serializer(), get(meta, apiKey = true))
            .items.firstOrNull()?.snippet?.title?.let(TrackText::decodeHtml) ?: "YouTube playlist"

        val ids = mutableListOf<String>()
        var token: String? = null
        do {
            val url = apiUrl("playlistItems").newBuilder()
                .addQueryParameter("part", "contentDetails")
                .addQueryParameter("maxResults", "50")
                .addQueryParameter("playlistId", playlistId)
                .addQueryParameter("key", apiKey)
                .apply { if (token != null) addQueryParameter("pageToken", token) }
                .build()
            val page = json.decodeFromString(PlaylistItemsResponse.serializer(), get(url, apiKey = true))
            ids += page.items.mapNotNull { it.contentDetails?.videoId }
            token = page.nextPageToken
        } while (token != null && ids.size < limit)
        return title to videos(ids.take(limit), apiKey)
    }

    private fun apiUrl(path: String): HttpUrl = (apiBase + path).toHttpUrl()

    private fun requireKey(apiKey: String) {
        if (apiKey.isBlank()) throw YouTubeApiException("YouTube search needs an API key (AppConfig.YOUTUBE_API_KEY).", "noKey")
    }

    private fun get(url: HttpUrl, apiKey: Boolean): String {
        val request = Request.Builder().url(url).apply {
            if (apiKey) extraHeaders.forEach { (k, v) -> header(k, v) }
        }.build()
        http.newCall(request).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (resp.isSuccessful) return body
            throw errorFor(resp.code, body)
        }
    }

    private fun errorFor(code: Int, body: String): YouTubeApiException {
        val err = try { json.decodeFromString(ErrorResponse.serializer(), body).error } catch (e: Exception) { null }
        val reason = err?.errors?.firstOrNull()?.reason
        val detail = err?.message.orEmpty()
        val message = when {
            reason == "quotaExceeded" || reason == "dailyLimitExceeded" ->
                "Today's free YouTube search limit is used up. It resets at midnight Pacific time. Pasted links still work."
            reason == "keyInvalid" || (code == 400 && detail.contains("API key", true)) ->
                "The YouTube API key in this build isn't valid."
            reason == "accessNotConfigured" || detail.contains("has not been used in project", true) ->
                "Turn on \"YouTube Data API v3\" for this key in Google Cloud Console."
            code == 403 && (detail.contains("blocked", true) || detail.contains("Android", true) || detail.contains("referer", true)) ->
                "This API key is restricted. Allow the Vibe Music Android app for it, or remove the restriction."
            code == 404 -> "Not found on YouTube."
            detail.isNotBlank() -> detail
            else -> "YouTube error ($code)."
        }
        return YouTubeApiException(message, reason)
    }

    @Serializable private data class SearchResponse(val items: List<SearchItem> = emptyList(), val nextPageToken: String? = null)
    @Serializable private data class SearchItem(val id: SearchId = SearchId(), val snippet: Snippet = Snippet())
    @Serializable private data class SearchId(val videoId: String? = null)
    @Serializable private data class Snippet(val title: String = "", val channelTitle: String = "")
    @Serializable private data class VideosResponse(val items: List<VideoItem> = emptyList())
    @Serializable private data class VideoItem(
        val id: String,
        val snippet: Snippet = Snippet(),
        val contentDetails: ContentDetails? = null,
        val status: Status? = null,
    )
    @Serializable private data class ContentDetails(val duration: String? = null, val videoId: String? = null)
    @Serializable private data class Status(val embeddable: Boolean? = null)
    @Serializable private data class PlaylistsResponse(val items: List<PlaylistMeta> = emptyList())
    @Serializable private data class PlaylistMeta(val snippet: Snippet? = null)
    @Serializable private data class PlaylistItemsResponse(val items: List<PlaylistItem> = emptyList(), val nextPageToken: String? = null)
    @Serializable private data class PlaylistItem(val contentDetails: ContentDetails? = null)
    @Suppress("PropertyName")
    @Serializable private data class OEmbed(val title: String = "", val author_name: String = "")
    @Serializable private data class ErrorResponse(val error: ApiError? = null)
    @Serializable private data class ApiError(val code: Int = 0, val message: String = "", val errors: List<ApiErrorItem> = emptyList())
    @Serializable private data class ApiErrorItem(val reason: String? = null)

    companion object {
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }
}
