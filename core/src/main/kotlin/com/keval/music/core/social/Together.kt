package com.keval.music.core.social

import com.keval.music.core.Track
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** Someone in a shared playlist, as everyone in it sees them. */
@Serializable
data class Mate(val uid: String, val name: String, val username: String = "", val photo: String? = null) {
    val first: String get() = name.trim().substringBefore(' ').ifBlank { username.ifBlank { "Someone" } }
}

/** A song in a shared playlist, with who added it and when. */
@Serializable
data class SharedSong(val track: Track, val by: String, val at: Long)

/** The latest run of songs one person added, for the page's activity line. */
data class Activity(val by: String, val count: Int, val at: Long, val titles: List<String>)

/**
 * A playlist made together with friends. Everyone who [joined] adds, removes and reorders songs
 * (or only the [owner], when [editors] is [OWNER]). [members] is everyone invited, the owner and
 * those who joined included: it decides who can open it. [people] keeps everyone's name and
 * photo (also of people who left, so the songs they added still say who).
 */
@Serializable
data class Together(
    val id: String,
    val name: String,
    val owner: String,
    val members: List<String>,
    val joined: List<String>,
    val people: Map<String, Mate> = emptyMap(),
    val songs: List<SharedSong> = emptyList(),
    val editors: String = EVERYONE,
    /** Locks the playlist's live updates on the relay (only the people in it can read it). */
    val key: String = "",
    val version: Long = 0,
    val updatedAt: Long = 0,
    val updatedBy: String = "",
    val createdAt: Long = 0,
) {
    val tracks: List<Track> get() = songs.map { it.track }
    fun isOwner(uid: String) = uid == owner
    fun hasJoined(uid: String) = uid in joined
    fun isInvited(uid: String) = uid in members && uid !in joined
    /** Can add, remove and reorder songs. */
    fun canEdit(uid: String) = uid in joined && (editors == EVERYONE || uid == owner)
    fun canInvite(uid: String) = uid == owner
    /** People invited who haven't joined yet. */
    val waiting: List<String> get() = members.filter { it !in joined }
    fun mate(uid: String): Mate = people[uid] ?: Mate(uid, "Someone")
    /** How many songs each person added. */
    fun countsBy(): Map<String, Int> = songs.groupingBy { it.by }.eachCount()

    /** Songs someone else added after [seenAt] (the "2 new" badge). */
    fun newSince(seenAt: Long, me: String): List<SharedSong> = songs.filter { it.at > seenAt && it.by != me }

    /** Who added songs last: that person's songs added within an hour of their latest one. */
    fun latest(): Activity? {
        val recent = songs.sortedByDescending { it.at }
        val first = recent.firstOrNull() ?: return null
        val run = recent.takeWhile { it.by == first.by && first.at - it.at < HOUR }
        return Activity(first.by, run.size, first.at, run.map { it.track.title })
    }

    companion object {
        const val EVERYONE = "everyone"
        const val OWNER = "owner"
        const val MAX_PEOPLE = 20
        const val MAX_SONGS = 1000
        private const val HOUR = 60 * 60_000L

        /** A new shared playlist: you in it (joined), the friends you [invite] waiting to join. */
        fun create(
            id: String, name: String, me: Mate, invite: List<Mate>, tracks: List<Track>,
            editors: String, key: String, now: Long,
        ): Together {
            val others = invite.filter { it.uid != me.uid }.distinctBy { it.uid }.take(MAX_PEOPLE - 1)
            return Together(
                id = id, name = name.trim().take(80).ifBlank { "Our playlist" }, owner = me.uid,
                members = listOf(me.uid) + others.map { it.uid }, joined = listOf(me.uid),
                people = (listOf(me) + others).associateBy { it.uid },
                songs = tracks.distinctBy { it.videoId }.take(MAX_SONGS).mapIndexed { i, t -> SharedSong(t, me.uid, now + i) },
                editors = if (editors == OWNER) OWNER else EVERYONE, key = key,
                version = 1, updatedAt = now, updatedBy = me.uid, createdAt = now,
            )
        }
    }
}

/**
 * One change to a shared playlist. Changes are kept as what you did (not the whole list), so when
 * two people change it at the same moment, the second change is simply done again on top of the
 * first and nothing is lost.
 */
@Serializable
sealed class TogetherOp {
    @Serializable @SerialName("add") data class Add(val tracks: List<Track>) : TogetherOp()
    @Serializable @SerialName("remove") data class Remove(val videoId: String) : TogetherOp()
    /** Puts [videoId] just before [beforeId] (at the end when null). */
    @Serializable @SerialName("move") data class Move(val videoId: String, val beforeId: String?) : TogetherOp()
    @Serializable @SerialName("rename") data class Rename(val name: String) : TogetherOp()
    @Serializable @SerialName("editors") data class Editors(val editors: String) : TogetherOp()
    @Serializable @SerialName("invite") data class Invite(val people: List<Mate>) : TogetherOp()
    /** Takes [uid] out: the owner removing someone or cancelling an invite, or someone leaving. */
    @Serializable @SerialName("drop") data class Drop(val uid: String) : TogetherOp()
    @Serializable @SerialName("join") data class Join(val me: Mate) : TogetherOp()
    /** Your own name and photo, when they changed. */
    @Serializable @SerialName("me") data class Me(val me: Mate) : TogetherOp()
}

object TogetherOps {
    /**
     * [op] done by [uid] at [now] on [list]: the new list, or null when [uid] may not do it or it
     * changes nothing (the same rules the server checks).
     */
    fun apply(list: Together, op: TogetherOp, uid: String, now: Long): Together? {
        val changed: Together = when (op) {
            is TogetherOp.Add -> {
                if (!list.canEdit(uid)) return null
                val have = list.songs.mapTo(HashSet()) { it.track.videoId }
                val room = Together.MAX_SONGS - list.songs.size
                val fresh = op.tracks.distinctBy { it.videoId }.filter { it.videoId !in have }.take(room.coerceAtLeast(0))
                if (fresh.isEmpty()) return null
                list.copy(songs = list.songs + fresh.mapIndexed { i, t -> SharedSong(t, uid, now + i) })
            }
            is TogetherOp.Remove -> {
                if (!list.canEdit(uid)) return null
                val left = list.songs.filter { it.track.videoId != op.videoId }
                if (left.size == list.songs.size) return null
                list.copy(songs = left)
            }
            is TogetherOp.Move -> {
                if (!list.canEdit(uid)) return null
                val song = list.songs.firstOrNull { it.track.videoId == op.videoId } ?: return null
                val rest = list.songs.filter { it.track.videoId != op.videoId }
                val at = op.beforeId?.let { b -> rest.indexOfFirst { it.track.videoId == b } }?.takeIf { it >= 0 } ?: rest.size
                val moved = rest.toMutableList().apply { add(at, song) }
                if (moved == list.songs) return null
                list.copy(songs = moved)
            }
            is TogetherOp.Rename -> {
                val n = op.name.trim().take(80)
                if (uid != list.owner || n.isEmpty() || n == list.name) return null
                list.copy(name = n)
            }
            is TogetherOp.Editors -> {
                if (uid != list.owner || op.editors !in setOf(Together.EVERYONE, Together.OWNER) || op.editors == list.editors) return null
                list.copy(editors = op.editors)
            }
            is TogetherOp.Invite -> {
                if (uid != list.owner) return null
                val add = op.people.distinctBy { it.uid }.filter { it.uid !in list.members }
                    .take((Together.MAX_PEOPLE - list.members.size).coerceAtLeast(0))
                if (add.isEmpty()) return null
                list.copy(members = list.members + add.map { it.uid }, people = list.people + add.associateBy { it.uid })
            }
            is TogetherOp.Drop -> {
                // The owner can take anyone else out; everyone else can only take themselves out.
                if (op.uid == list.owner || op.uid !in list.members) return null
                if (uid != list.owner && uid != op.uid) return null
                list.copy(members = list.members - op.uid, joined = list.joined - op.uid)
            }
            is TogetherOp.Join -> {
                if (uid != op.me.uid || uid !in list.members || uid in list.joined) return null
                list.copy(joined = list.joined + uid, people = list.people + (uid to op.me))
            }
            is TogetherOp.Me -> {
                if (uid != op.me.uid || uid !in list.members || list.people[uid] == op.me) return null
                list.copy(people = list.people + (uid to op.me))
            }
        }
        return changed.copy(version = list.version + 1, updatedAt = now, updatedBy = uid)
    }

    /** [ops] one after another, skipping the ones that no longer apply. */
    fun applyAll(list: Together, ops: List<TogetherOp>, uid: String, now: Long): Together =
        ops.fold(list) { l, op -> apply(l, op, uid, now) ?: l }

    /**
     * The move that takes the song at [from] to [to] in [order] (the list's video ids), said as
     * "before this song", so it still lands in the right place if others changed the list.
     */
    fun moveFor(order: List<String>, from: Int, to: Int): TogetherOp.Move? {
        if (from !in order.indices || to !in order.indices || from == to) return null
        val moved = order.toMutableList().apply { add(to, removeAt(from)) }
        return TogetherOp.Move(moved[to], moved.getOrNull(to + 1))
    }
}

/** Packing a shared playlist's songs for the server (compact: a big list stays small). */
object TogetherCodec {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private val songs = ListSerializer(SharedSong.serializer())

    fun packSongs(list: List<SharedSong>): String {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(json.encodeToString(songs, list).toByteArray()) }
        return Base64.getEncoder().encodeToString(out.toByteArray())
    }

    fun unpackSongs(b64: String): List<SharedSong> = runCatching {
        val bytes = GZIPInputStream(Base64.getDecoder().decode(b64).inputStream()).use { it.readBytes() }
        json.decodeFromString(songs, String(bytes))
    }.getOrDefault(emptyList())
}

/** "This playlist changed, now at [version]", sent over the relay to the people in it. */
@Serializable
data class TogetherPing(val id: String, val version: Long, val by: String, val text: String = "", val at: Long = 0)

/** A friend asking you into their shared playlist, left for you on the relay. */
@Serializable
data class TogetherInvite(
    val id: String,
    val name: String,
    val fromUid: String,
    val fromName: String,
    val fromPhoto: String? = null,
    val songs: Int = 0,
    val people: Int = 0,
    val at: Long = 0,
) {
    fun fresh(now: Long) = now - at < FRESH_MS

    companion object {
        const val FRESH_MS = 7 * 24 * 60 * 60_000L
    }
}
