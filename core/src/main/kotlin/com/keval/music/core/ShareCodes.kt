package com.keval.music.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.Deflater
import java.util.zip.Inflater

/** Serverless sharing: playlists and app setup travel as compact, compressed text codes. */
object ShareCodes {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private const val PLAYLIST_PREFIX = "vibemusic://playlist?d="
    /** Any scheme: links from older versions (vibra://, kevalmusic://) still import. */
    private const val PLAYLIST_MARKER = "://playlist?d="
    private const val SETUP_PREFIX = "KMSETUP:"
    private const val MAX_DECODED_BYTES = 2_000_000

    @Serializable
    private data class SharedPlaylist(
        @SerialName("n") val name: String,
        @SerialName("t") val tracks: List<List<String>>,
    )

    data class Playlist(val name: String, val tracks: List<Track>)

    fun playlistLink(name: String, tracks: List<Track>): String {
        val payload = SharedPlaylist(
            name = name,
            tracks = tracks.map {
                if (it.isYouTube) listOf(it.videoId, it.title, it.artist, it.durationSec.toString())
                else listOf(it.videoId, it.title, it.artist, it.durationSec.toString(), it.source, it.art, it.link)
            },
        )
        return PLAYLIST_PREFIX + pack(json.encodeToString(SharedPlaylist.serializer(), payload))
    }

    fun shareMessage(name: String, tracks: List<Track>): String = buildString {
        append("\"").append(name).append("\" · ").append(tracks.size).append(" songs on Vibe Music\n\n")
        tracks.take(5).forEach { append("• ").append(it.title).append(if (it.artist.isNotBlank()) " by ${it.artist}" else "").append('\n') }
        if (tracks.size > 5) append("…and ").append(tracks.size - 5).append(" more\n")
        append("\nOpen in Vibe Music (Library → Import):\n")
        append(playlistLink(name, tracks))
    }

    /** Finds and decodes a playlist link anywhere inside [text]. */
    fun parsePlaylist(text: String): Playlist? {
        val start = text.indexOf(PLAYLIST_MARKER)
        if (start < 0) return null
        val code = text.substring(start + PLAYLIST_MARKER.length).takeWhile { it.isLetterOrDigit() || it == '-' || it == '_' }
        val raw = unpack(code) ?: return null
        val p = try { json.decodeFromString(SharedPlaylist.serializer(), raw) } catch (e: Exception) { return null }
        val tracks = p.tracks.mapNotNull { row ->
            val id = row.getOrNull(0)?.takeIf { Track.isValidId(it) } ?: return@mapNotNull null
            val source = row.getOrNull(4) ?: if (id.startsWith(Track.AUDIUS_PREFIX)) Track.SOURCE_AUDIUS else Track.SOURCE_YOUTUBE
            Track(
                id, row.getOrNull(1).orEmpty().ifBlank { "Unknown song" }, row.getOrNull(2).orEmpty(), row.getOrNull(3)?.toLongOrNull() ?: 0,
                source = source,
                art = row.getOrNull(5).orEmpty().takeIf { it.startsWith("https://") }.orEmpty(),
                link = row.getOrNull(6).orEmpty().takeIf { it.startsWith("https://") }.orEmpty(),
            )
        }
        return Playlist(p.name.take(100).ifBlank { "Shared playlist" }, tracks)
    }

    @Serializable
    data class AppSetup(
        @SerialName("y") val youtubeApiKey: String = "",
        @SerialName("k") val firebaseApiKey: String = "",
        @SerialName("a") val firebaseAppId: String = "",
        @SerialName("p") val firebaseProjectId: String = "",
        @SerialName("d") val firebaseDatabaseUrl: String = "",
    ) {
        val hasYouTube get() = youtubeApiKey.isNotBlank()
        val hasFirebase get() = firebaseApiKey.isNotBlank() && firebaseAppId.isNotBlank() &&
            firebaseProjectId.isNotBlank() && firebaseDatabaseUrl.isNotBlank()
    }

    fun setupCode(setup: AppSetup): String = SETUP_PREFIX + pack(json.encodeToString(AppSetup.serializer(), setup))

    fun parseSetup(text: String): AppSetup? {
        val start = text.indexOf(SETUP_PREFIX)
        if (start < 0) return null
        val code = text.substring(start + SETUP_PREFIX.length).trim().takeWhile { it.isLetterOrDigit() || it == '-' || it == '_' }
        val raw = unpack(code) ?: return null
        return try { json.decodeFromString(AppSetup.serializer(), raw) } catch (e: Exception) { null }
    }

    private fun pack(text: String): String {
        val deflater = Deflater(Deflater.BEST_COMPRESSION)
        deflater.setInput(text.toByteArray(Charsets.UTF_8))
        deflater.finish()
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        while (!deflater.finished()) out.write(buf, 0, deflater.deflate(buf))
        deflater.end()
        return Base64.getUrlEncoder().withoutPadding().encodeToString(out.toByteArray())
    }

    private fun unpack(code: String): String? {
        return try {
            val inflater = Inflater()
            inflater.setInput(Base64.getUrlDecoder().decode(code))
            val out = ByteArrayOutputStream()
            val buf = ByteArray(4096)
            while (!inflater.finished()) {
                val n = inflater.inflate(buf)
                if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) break
                out.write(buf, 0, n)
                if (out.size() > MAX_DECODED_BYTES) return null
            }
            inflater.end()
            out.toString(Charsets.UTF_8.name())
        } catch (e: Exception) {
            null
        }
    }
}
