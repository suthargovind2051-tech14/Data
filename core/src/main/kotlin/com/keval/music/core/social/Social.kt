package com.keval.music.core.social

import com.keval.music.core.LibraryData
import com.keval.music.core.Track
import com.keval.music.core.jam.JamCrypto
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Usernames: unique, lowercase, easy to say out loud ("@riya.patel"). */
object Usernames {
    const val MIN = 3
    const val MAX = 20

    fun normalize(input: String): String = input.trim().removePrefix("@").lowercase()

    /** Why [name] can't be a username, or null when it can. */
    fun problem(name: String): String? = when {
        name.length < MIN -> "At least $MIN letters"
        name.length > MAX -> "At most $MAX letters"
        !name.all { it in 'a'..'z' || it in '0'..'9' || it == '.' || it == '_' } -> "Only letters, numbers, . and _"
        name.first() == '.' || name.last() == '.' -> "Can't start or end with a dot"
        ".." in name -> "No two dots in a row"
        name.all { it.isDigit() } -> "Add a letter or two"
        else -> null
    }

    /** A few free-to-try names from someone's name and email ("Riya Patel" → riya.patel, riyapatel…). */
    fun suggestions(displayName: String, email: String): List<String> {
        val words = displayName.lowercase().split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
        val mail = email.substringBefore('@').lowercase().replace(Regex("[^a-z0-9._]"), "")
        val base = listOfNotNull(
            words.takeIf { it.size >= 2 }?.let { it[0] + "." + it.last() },
            words.joinToString("").takeIf { it.isNotEmpty() },
            mail.takeIf { it.isNotEmpty() },
            words.firstOrNull()?.let { "${it}_music" },
            words.firstOrNull()?.let { "the.$it" },
        )
        return base.map { it.take(MAX).trim('.') }.filter { problem(it) == null }.distinct().take(4)
    }
}

/** Who sees what: set by each person in their preferences. */
object Sharing {
    const val PLAYLISTS_ALL = "all"
    const val PLAYLISTS_CHOSEN = "chosen"
    const val PLAYLISTS_NONE = "none"
}

@Serializable
data class SharedPlaylist(val id: String, val name: String, val tracks: List<Track> = emptyList(), val updatedAt: Long = 0)

/** What friends see on someone's profile (what they shared, nothing else). */
@Serializable
data class ProfileData(
    /** Songs played lately, newest first (empty when listening isn't shared). */
    val recent: List<Track> = emptyList(),
    /** Most played songs. */
    val top: List<Track> = emptyList(),
    val playlists: List<SharedPlaylist> = emptyList(),
) {
    companion object {
        const val RECENT = 20
        const val TOP = 10
        const val PLAYLISTS = 50
        const val TRACKS_PER_PLAYLIST = 500

        /** The profile friends get from this library, with these preferences. */
        fun from(library: LibraryData, shareListening: Boolean, playlists: String): ProfileData = ProfileData(
            recent = if (shareListening) library.history.take(RECENT) else emptyList(),
            top = if (shareListening) {
                library.stats.values.filter { it.plays > 0 }.sortedWith(compareByDescending<com.keval.music.core.TrackStat> { it.plays }.thenByDescending { it.seconds })
                    .take(TOP).map { it.track }
            } else emptyList(),
            playlists = when (playlists) {
                Sharing.PLAYLISTS_ALL -> library.playlists
                Sharing.PLAYLISTS_CHOSEN -> library.playlists.filter { it.shared }
                else -> emptyList()
            }.take(PLAYLISTS).map { SharedPlaylist(it.id, it.name, it.tracks.take(TRACKS_PER_PLAYLIST), it.updatedAt) },
        )
    }
}

/** Live, shared only with friends: online or not, and what's playing. */
@Serializable
data class Presence(
    val online: Boolean = false,
    /** When this was sent (sender's clock, ms). */
    val at: Long = 0,
    val song: Track? = null,
    /** The room they're in, if any (friends can join it). */
    val roomCode: String? = null,
    val roomName: String? = null,
) {
    /** Online now: said so recently (the app repeats it every few minutes while open). */
    fun isOnline(now: Long): Boolean = online && now - at < STALE_MS

    companion object {
        const val REPEAT_MS = 4 * 60_000L
        const val STALE_MS = 9 * 60_000L
    }
}

/** A song a friend sends you ("Suggest to a friend"): who, the song, a few words, when. */
@Serializable
data class SongSuggestion(
    val fromUid: String,
    val fromName: String,
    val fromPhoto: String = "",
    val videoId: String,
    val title: String,
    val artist: String = "",
    val durationSec: Long = 0,
    val note: String = "",
    val at: Long = 0,
) {
    /** The same suggestion arriving twice (live and from the database) counts once. */
    val key: String get() = "sugg:$fromUid:$videoId:$at"
    fun track(): com.keval.music.core.Track = com.keval.music.core.Track(videoId, title, artist, durationSec)
}

/** A friend asking you to join their room. */
@Serializable
data class FriendInvite(
    val fromUid: String,
    val fromName: String,
    val fromUsername: String = "",
    val roomCode: String,
    val roomName: String = "",
    val at: Long = 0,
    /** For password and invite-only rooms: lets the friend straight in. */
    val secret: String = "",
) {
    fun fresh(now: Long) = now - at < FRESH_MS

    companion object {
        const val FRESH_MS = 2 * 60 * 60_000L
    }
}

/**
 * Where a person's live messages go on the relay, and how they're locked. Each person has a
 * random key that only their friends can read (it's in their profile), so the relay and
 * strangers see nothing but noise.
 */
object SocialCrypto {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun topic(uid: String): String =
        "kevalmusic/v1/u/" + JamCrypto.sha256("keval-user|$uid".toByteArray()).joinToString("") { "%02x".format(it) }.take(32)

    fun newKey(): String {
        val b = ByteArray(16).also { java.security.SecureRandom().nextBytes(it) }
        return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(b)
    }

    private fun lockFor(key: String) = "social|$key"

    fun seal(key: String, presence: Presence): ByteArray =
        JamCrypto.encrypt(lockFor(key), json.encodeToString(Presence.serializer(), presence).toByteArray())

    fun openPresence(key: String, data: ByteArray): Presence? =
        JamCrypto.decrypt(lockFor(key), data)?.let { runCatching { json.decodeFromString(Presence.serializer(), String(it)) }.getOrNull() }

    fun seal(key: String, s: SongSuggestion): ByteArray =
        JamCrypto.encrypt(lockFor(key), json.encodeToString(SongSuggestion.serializer(), s).toByteArray())

    fun openSuggestion(key: String, data: ByteArray): SongSuggestion? =
        JamCrypto.decrypt(lockFor(key), data)?.let { runCatching { json.decodeFromString(SongSuggestion.serializer(), String(it)) }.getOrNull() }

    fun seal(key: String, invite: FriendInvite): ByteArray =
        JamCrypto.encrypt(lockFor(key), json.encodeToString(FriendInvite.serializer(), invite).toByteArray())

    fun openInvite(key: String, data: ByteArray): FriendInvite? =
        JamCrypto.decrypt(lockFor(key), data)?.let { runCatching { json.decodeFromString(FriendInvite.serializer(), String(it)) }.getOrNull() }

    /** Where a shared playlist's live changes go on the relay (locked with the playlist's key). */
    fun togetherTopic(id: String): String =
        "kevalmusic/v1/s/" + JamCrypto.sha256("keval-shared|$id".toByteArray()).joinToString("") { "%02x".format(it) }.take(32)

    fun seal(key: String, ping: TogetherPing): ByteArray =
        JamCrypto.encrypt(lockFor(key), json.encodeToString(TogetherPing.serializer(), ping).toByteArray())

    fun openPing(key: String, data: ByteArray): TogetherPing? =
        JamCrypto.decrypt(lockFor(key), data)?.let { runCatching { json.decodeFromString(TogetherPing.serializer(), String(it)) }.getOrNull() }

    fun seal(key: String, invite: TogetherInvite): ByteArray =
        JamCrypto.encrypt(lockFor(key), json.encodeToString(TogetherInvite.serializer(), invite).toByteArray())

    fun openTogetherInvite(key: String, data: ByteArray): TogetherInvite? =
        JamCrypto.decrypt(lockFor(key), data)?.let { runCatching { json.decodeFromString(TogetherInvite.serializer(), String(it)) }.getOrNull() }
}
