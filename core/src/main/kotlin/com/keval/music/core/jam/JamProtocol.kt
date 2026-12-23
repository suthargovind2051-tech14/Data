package com.keval.music.core.jam

import com.keval.music.core.Track
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class JamEntry(val track: Track, val byUid: String, val byName: String, val order: Double = 0.0, val at: Long = 0)

@Serializable
data class JamMember(
    val uid: String,
    val name: String,
    val lastSeen: Long = 0,
    /** Their phone's public key (for handing them the room's keys); empty on the web player. */
    val pk: String = "",
    /** Their Vibe Music username, so people in the room can add them as a friend. */
    val user: String = "",
    /** When they first came in, for "next in line to host". */
    val joinedAt: Long = 0,
    /** Their voice tag (a short recording, by media id) played when a song they picked comes on. */
    val tag: String = "",
)

@Serializable
data class JamChat(
    val id: String,
    val uid: String,
    val name: String,
    val text: String,
    val at: Long,
    val edited: Boolean = false,
    /** [TEXT], [GIF] (shown from [url]) or [VOICE] (a recording, by [media] id, [durMs] long). */
    val kind: String = TEXT,
    val url: String = "",
    val media: String = "",
    val durMs: Long = 0,
) {
    companion object {
        const val TEXT = "text"
        const val GIF = "gif"
        const val VOICE = "voice"
    }
}

/** Who can come into a room. */
object JamAccess {
    /** Anyone with the code. */
    const val OPEN = "open"
    /** The code and a password. */
    const val PASSWORD = "password"
    /** Only people the host lets in (an invite link, a friend invite, or the host saying yes). */
    const val INVITE = "invite"

    fun label(access: String) = when (access) { PASSWORD -> "Password"; INVITE -> "Invite only"; else -> "Open" }
}

/**
 * What anyone with the code can see before coming in: the room's name, who hosts it and what it
 * takes to join. [check] lets a phone test a password before using it.
 */
@Serializable
data class JamLobby(val name: String, val hostName: String, val access: String = JamAccess.OPEN, val hostPk: String = "", val check: String = "", val at: Long = 0)

/** Someone asking to be let into an invite-only room. */
@Serializable
data class JamKnock(val uid: String, val name: String, val user: String = "", val pk: String, val at: Long = 0)

/** The host's answer to a knock: [box] holds the room's secret, sealed for that one phone. */
@Serializable
data class JamGrant(val uid: String, val ok: Boolean, val box: String = "")

/** The room's keys for each person in it, each sealed for that person's phone only (by uid). */
@Serializable
data class JamKeyDrop(val seq: Long, val boxes: Map<String, String> = emptyMap())

/** Inside a sealed box: the room secret, and for the next hosts in line the room's signing key. */
@Serializable
data class JamKeys(val secret: String = "", val roomKey: String = "")

@Serializable
data class JamPlayback(
    val track: Track? = null,
    val positionMs: Long = 0,
    val playing: Boolean = false,
    /** Host clock, ms. */
    val updatedAt: Long = 0,
    val byName: String = "",
    val byUid: String = "",
)

/** The whole room as the host sees it. Published (signed + encrypted) on every change. */
@Serializable
data class JamState(
    val v: Int = 1,
    val code: String,
    val name: String,
    val hostUid: String,
    val hostName: String,
    val hostPk: String,
    val autoAccept: Boolean = false,
    val playback: JamPlayback = JamPlayback(),
    val queue: List<JamEntry> = emptyList(),
    val requests: List<JamEntry> = emptyList(),
    /** Songs the room already played, oldest first (the last [JamSession.PLAYED_KEPT]). */
    val played: List<JamEntry> = emptyList(),
    val members: List<JamMember> = emptyList(),
    /** People the host removed from the room (their ids): they're dropped and can't come back. */
    val kicked: List<String> = emptyList(),
    val chat: List<JamChat> = emptyList(),
    val seq: Long = 0,
    /** Goes up each time the host lines everyone up ("Sync all"): listeners jump to the exact moment. */
    val syncId: Long = 0,
    val ended: Boolean = false,
    val sentAt: Long = 0,
    /** Goes up each time someone takes over as host; the newest host always wins. */
    val epoch: Long = 0,
    /** Who can come in: [JamAccess]. */
    val access: String = JamAccess.OPEN,
    /** The next hosts in line (uids), who hold the room's signing key. */
    val heirs: List<String> = emptyList(),
    /** The host handed the room to this person: they take over now. */
    val handoverTo: String = "",
    /** Anyone in the room can change the song (skip, or play one now), not just the host. */
    val openControl: Boolean = false,
)

/** Listener → host. */
@Serializable
data class JamInbox(
    val type: String,
    val uid: String,
    val name: String,
    val id: String = "",
    val track: Track? = null,
    val videoId: String? = null,
    val text: String? = null,
    val at: Long = 0,
    val pk: String? = null,
    val user: String? = null,
    val kind: String? = null,
    val url: String? = null,
    val media: String? = null,
    val durMs: Long = 0,
) {
    companion object {
        /** Sets your voice tag ([media] id, empty to remove). */
        const val TAG = "tag"
        const val JOIN = "join"
        const val PING = "ping"
        const val LEAVE = "leave"
        const val REQUEST = "request"
        const val CANCEL = "cancel"
        const val CHAT = "chat"
        /** Changes your own message ([id], new [text]). */
        const val CHAT_EDIT = "chat_edit"
        /** Takes back your own message ([id]). */
        const val CHAT_DELETE = "chat_delete"
        /** Skip to the next song (only when the host lets everyone change the song). */
        const val SKIP = "skip"
        /** Play [track] now (only when the host lets everyone change the song). */
        const val PLAY_NOW = "play_now"
    }
}

/** Someone in the room changed the song (the host lets everyone): [JamInbox.SKIP] or [JamInbox.PLAY_NOW]. */
data class JamControl(val type: String, val uid: String, val name: String, val track: Track? = null)

/**
 * Someone in the room (the web player) → host: find songs. The host's phone searches YouTube
 * Music and answers with a [JamSearchReply], so a browser can search without any API key.
 */
@Serializable
data class JamSearch(val id: String, val uid: String, val name: String = "", val q: String)

/** Host → whoever asked (matched by [id]): the songs found. */
@Serializable
data class JamSearchReply(val id: String, val tracks: List<Track> = emptyList())

/** Everyone → everyone: emoji reactions. */
@Serializable
data class JamFx(val id: String, val uid: String, val name: String, val emoji: String)

/** Signed envelope for state updates. */
@Serializable
internal data class SignedBlob(val c: String, val s: String)

internal val jamJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

/** A pub/sub relay. Implementations deliver messages on any thread. */
interface JamTransport {
    /** Blocking. [will] is published by the relay if this client disappears without saying goodbye. */
    fun connect(will: Triple<String, ByteArray, Boolean>? = null)
    fun subscribe(topic: String, handler: (ByteArray) -> Unit)
    fun publish(topic: String, payload: ByteArray, retained: Boolean, reliable: Boolean = true)
    /** Asks the relay for the latest kept messages again (in case one went missing). */
    fun refresh() {}
    fun close()
    val description: String
}

/** In-process relay for tests: retained messages and fan-out like a real MQTT broker. */
class MemoryBroker {
    private val retained = HashMap<String, ByteArray>()
    private val subs = HashMap<String, MutableList<(ByteArray) -> Unit>>()
    val published = mutableListOf<Pair<String, ByteArray>>()

    @Synchronized fun subscribe(topic: String, handler: (ByteArray) -> Unit) {
        subs.getOrPut(topic) { mutableListOf() } += handler
        retained[topic]?.let(handler)
    }

    /** Messages sent while another is being handed out wait their turn, as on a real relay. */
    private val outbox = ThreadLocal.withInitial { ArrayDeque<() -> Unit>() }
    private val delivering = ThreadLocal.withInitial { false }

    fun publish(topic: String, payload: ByteArray, retained: Boolean) {
        val targets: List<(ByteArray) -> Unit>
        synchronized(this) {
            published += topic to payload
            if (retained) { if (payload.isEmpty()) this.retained.remove(topic) else this.retained[topic] = payload }
            targets = subs[topic].orEmpty().toList()
        }
        if (payload.isEmpty()) return
        outbox.get().addLast { targets.forEach { it(payload) } }
        if (delivering.get()) return
        delivering.set(true)
        try { while (true) (outbox.get().removeFirstOrNull() ?: break)() } finally { delivering.set(false) }
    }

    @Synchronized fun unsubscribeAll(handlers: Collection<(ByteArray) -> Unit>) {
        subs.values.forEach { it.removeAll(handlers.toSet()) }
    }
}

class MemoryTransport(private val broker: MemoryBroker) : JamTransport {
    private var will: Triple<String, ByteArray, Boolean>? = null
    private val mine = mutableListOf<(ByteArray) -> Unit>()
    override val description = "memory"
    override fun connect(will: Triple<String, ByteArray, Boolean>?) { this.will = will }
    override fun subscribe(topic: String, handler: (ByteArray) -> Unit) { mine += handler; broker.subscribe(topic, handler) }
    override fun publish(topic: String, payload: ByteArray, retained: Boolean, reliable: Boolean) = broker.publish(topic, payload, retained)
    override fun close() { broker.unsubscribeAll(mine); mine.clear() }

    /** Simulates the app being killed: the relay publishes the last will. */
    fun crash() {
        broker.unsubscribeAll(mine); mine.clear()
        will?.let { (t, p, r) -> broker.publish(t, p, r) }
    }
}
