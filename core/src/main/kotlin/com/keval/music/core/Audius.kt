package com.keval.music.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/**
 * The free Audius music catalog (audius.co): full-length songs, no ads, no API key. Blocking calls;
 * run them off the main thread. Picks a working Audius API host automatically.
 */
class AudiusApi(
    private val http: OkHttpClient = YouTubeApi.defaultClient(),
    private val directory: String = "https://api.audius.co",
    private val fallbackHosts: List<String> = listOf("https://api.audius.co", "https://discoveryprovider.audius.co"),
    private val appName: String = APP_NAME,
    private val log: (String) -> Unit = {},
) {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    @Volatile private var host: String? = null

    @Serializable private data class HostList(val data: List<String> = emptyList())
    @Serializable private data class TrackList(val data: List<AudiusTrack> = emptyList())
    @Serializable private data class Artwork(
        @SerialName("150x150") val small: String? = null,
        @SerialName("480x480") val medium: String? = null,
        @SerialName("1000x1000") val large: String? = null,
    )
    @Serializable private data class User(val name: String = "", val handle: String = "")
    @Serializable private data class AudiusTrack(
        val id: String = "",
        val title: String = "",
        val duration: Long = 0,
        val artwork: Artwork? = null,
        val user: User = User(),
        val permalink: String? = null,
        @SerialName("is_streamable") val isStreamable: Boolean = true,
        @SerialName("is_delete") val isDelete: Boolean = false,
    )

    fun search(query: String, limit: Int = 30): List<Track> =
        tracks("/v1/tracks/search", mapOf("query" to query, "limit" to limit.toString()))

    /** What's hot, optionally for one [genre] (see [GENRES]); [time] is week, month or allTime. */
    fun trending(genre: String? = null, limit: Int = 30, time: String = "week"): List<Track> =
        tracks("/v1/tracks/trending", buildMap {
            put("time", time)
            if (genre != null) put("genre", genre)
        }).take(limit)

    /** Rising tracks from smaller artists ("fresh finds"). */
    fun underground(limit: Int = 30): List<Track> =
        tracks("/v1/tracks/trending/underground", mapOf("limit" to limit.toString())).take(limit)

    /** Direct, ad-free audio stream for an Audius song (the API redirects to the file). */
    fun streamUrl(track: Track): String {
        val h = host ?: fallbackHosts.first()
        return "$h/v1/tracks/${track.sourceId}/stream?app_name=$appName"
    }

    private fun tracks(path: String, params: Map<String, String>): List<Track> {
        val body = get(path, params)
        val list = json.decodeFromString(TrackList.serializer(), body).data
        return list.filter { it.isStreamable && !it.isDelete && it.id.isNotBlank() }.map { t ->
            Track(
                videoId = Track.AUDIUS_PREFIX + t.id,
                title = t.title.trim().ifBlank { "Untitled" },
                artist = t.user.name.trim().ifBlank { t.user.handle },
                durationSec = t.duration,
                source = Track.SOURCE_AUDIUS,
                art = t.artwork?.let { it.medium ?: it.large ?: it.small }.orEmpty(),
                link = t.permalink?.let { "https://audius.co$it" }.orEmpty(),
            )
        }
    }

    private fun get(path: String, params: Map<String, String>): String {
        val candidates = (listOfNotNull(host) + discover() + fallbackHosts).distinct()
        var last: Exception? = null
        for (h in candidates) {
            try {
                val url = (h + path).toHttpUrl().newBuilder().apply {
                    params.forEach { (k, v) -> addQueryParameter(k, v) }
                    addQueryParameter("app_name", appName)
                }.build()
                http.newCall(Request.Builder().url(url).build()).execute().use { resp ->
                    log("GET $url -> ${resp.code}")
                    if (resp.isSuccessful) {
                        host = h
                        return resp.body?.string().orEmpty()
                    }
                    last = IOException("Audius returned ${resp.code}")
                }
            } catch (e: Exception) {
                log("GET $h$path failed: $e")
                last = e
            }
            if (host == h) host = null
        }
        throw IOException("Free music is unreachable right now. Check your connection.", last)
    }

    private var discovered: List<String>? = null

    private fun discover(): List<String> {
        discovered?.let { return it }
        val hosts = try {
            http.newCall(Request.Builder().url(directory).build()).execute().use { resp ->
                if (!resp.isSuccessful) emptyList()
                else json.decodeFromString(HostList.serializer(), resp.body?.string().orEmpty()).data
                    .filter { it.startsWith("https://") }.shuffled().take(4)
            }
        } catch (e: Exception) {
            log("host discovery failed: $e")
            emptyList()
        }
        discovered = hosts
        return hosts
    }

    companion object {
        const val APP_NAME = "VibeMusic"

        /** Genre names exactly as Audius uses them. */
        /** Mood shortcuts → search terms in the free catalog. */
        val MOODS = linkedMapOf(
            "Energize" to "energy", "Relax" to "chill", "Workout" to "workout", "Focus" to "focus",
            "Party" to "party", "Romance" to "love", "Feel good" to "happy", "Sad" to "sad", "Sleep" to "sleep", "Commute" to "drive",
        )

        val GENRES = listOf(
            "Electronic", "Hip-Hop/Rap", "Pop", "Lo-Fi", "R&B/Soul", "Dance & EDM", "House",
            "Alternative", "Rock", "Ambient", "Acoustic", "Latin", "Jazz", "Classical", "World",
        )
    }
}
