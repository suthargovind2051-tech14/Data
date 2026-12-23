package com.keval.music.core.jam

import com.keval.music.core.QueueOrder
import com.keval.music.core.RoomLogic
import com.keval.music.core.Track
import java.util.UUID
import kotlin.random.Random

/**
 * One phone's connection to a Jam room, as host or listener.
 *
 * The host's app is the single source of truth: it keeps the room state, applies the rules (only
 * the host controls playback, a song can be in the room only once) and publishes every change
 * signed with the room key. Listeners only send requests, chat and pings, and accept a state only
 * if it is signed by the key the room code was derived from. Everything on the relay is encrypted
 * with the room code (plus the room's secret for password and invite-only rooms), so people
 * without them can't read or join.
 *
 * Hosting can move: the room's signing key is sealed for the next two people in line (the
 * earliest to join), so if the host leaves, hands over or disappears, the next one carries on
 * with the same code and everyone stays in the room.
 */
class JamSession private constructor(
    private val transport: JamTransport,
    val code: String,
    val uid: String,
    private val myName: String,
    private val identity: JamIdentity?,
    private val clock: () -> Long,
    private val events: Events,
    /** This phone's own key (to receive the room's keys); null on clients that can't host. */
    private val memberKey: JamIdentity?,
    @Volatile private var myUser: String,
    @Volatile var secret: String,
) {
    interface Events {
        fun onState(state: JamState) {}
        fun onFx(fx: JamFx) {}
        /** Host: someone asked to search for songs; answer with [answerSearch]. */
        fun onSearch(search: JamSearch) {}
        /** Songs found for a search this session asked for ([askSearch]). */
        fun onSearchReply(reply: JamSearchReply) {}
        fun onHostOnline(online: Boolean) {}
        fun onEnded() {}
        /** The host removed this phone from the room. */
        fun onKicked() {}
        /** Listener: what it takes to join (it arrives before, or instead of, the room). */
        fun onLobby(lobby: JamLobby) {}
        /** Host: someone asks to come into an invite-only room ([admit] or [refuse]). */
        fun onKnock(knock: JamKnock) {}
        /** Listener: the host let you in (true) or said no. */
        fun onAdmitted(ok: Boolean) {}
        /** Listener: you're next in line and the host is gone (or handed you the room): host it now. */
        fun onTakeOver(identity: JamIdentity, state: JamState) {}
        /** Host: someone else took over as host (you were away too long). Carry on as a listener. */
        fun onDemoted(state: JamState) {}
        /** A recording or picture asked for with [fetchMedia]. */
        fun onMedia(id: String, bytes: ByteArray) {}
        /** Host: someone changed the song (only when [JamState.openControl] is on). */
        fun onControl(control: JamControl) {}
    }

    val isHost: Boolean get() = identity != null

    private val topic = JamCrypto.topicFor(code)
    private val tState = "$topic/s"
    private val tInbox = "$topic/i"
    private val tFx = "$topic/f"
    private val tHost = "$topic/h"
    private val tAsk = "$topic/q"
    private val tAnswer = "$topic/a"
    private val tLobby = "$topic/l"
    private val tKnock = "$topic/n"
    private val tKeys = "$topic/k"
    private fun tGrant(forUid: String) = "$topic/g/" + JamCrypto.shortHash(forUid)
    private fun tMedia(id: String) = "$topic/m/" + JamCrypto.shortHash(id)
    private val asked = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val lastAsk = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val wantedMedia = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val lock = Any()

    private val key: String get() = JamCrypto.roomKey(code, secret)

    @Volatile var state: JamState? = null
        private set
    @Volatile var lobby: JamLobby? = null
        private set
    private var lastSentAt = -1L
    private var lastSeq = -1L
    private var lastEpoch = -1L
    private var lastPing = 0L
    /** When each person last changed the song (host side). */
    private val lastControl = java.util.concurrent.ConcurrentHashMap<String, Long>()
    @Volatile private var closed = false
    /** Listener: has sent its join (it knows the room's secret). */
    @Volatile var entered = false
        private set
    /** Listener: holds the room's signing key (next in line to host). */
    @Volatile private var heirKey: JamIdentity? = null
    @Volatile private var hostAwaySince: Long? = null
    /** Listener: when the host last showed it's alive (a new update, or its online flag). */
    @Volatile private var lastHostSignal = 0L
    /** Host: when it last said it's online. */
    private var lastOnlineSent = 0L
    /** Host: ending the room (its own "offline" must stay). */
    @Volatile private var ending = false
    @Volatile private var tookOver = false
    @Volatile private var demoted = false
    private var keysSeq = 0L
    private var lastKeysSig = ""

    // ---- Setup ------------------------------------------------------------------------------

    private fun startHost(roomName: String, resume: JamState?, keepMembers: Boolean, access: String) {
        val id = identity!!
        transport.connect(will = Triple(tHost, JamCrypto.encrypt(code, "0".toByteArray()), true))
        val now = clock()
        val me = JamMember(uid, myName, now, memberKey?.publicKeyB64.orEmpty(), myUser, now)
        state = resume?.let { r ->
            val others = if (keepMembers) r.members.filter { it.uid != uid }.map { it.copy(lastSeen = now) } else emptyList()
            val mine = r.members.firstOrNull { it.uid == uid }
            r.copy(
                hostUid = uid, hostName = myName, ended = false, handoverTo = "",
                members = (listOf(me.copy(joinedAt = mine?.joinedAt?.takeIf { it > 0 } ?: now, tag = mine?.tag.orEmpty())) + others).distinctBy { it.uid },
            )
        } ?: JamState(
            code = code,
            name = roomName.trim().ifBlank { "$myName's room" }.take(60),
            hostUid = uid,
            hostName = myName,
            hostPk = id.publicKeyB64,
            members = listOf(me),
            access = access,
        )
        transport.subscribe(tInbox) { onInbox(it) }
        transport.subscribe(tFx) { onFxBytes(it) }
        transport.subscribe(tAsk) { onAskBytes(it) }
        transport.subscribe(tKnock) { onKnockBytes(it) }
        // Someone who took over while we were away: we hear it here and step down.
        transport.subscribe(tState) { onStateBytes(it) }
        // A goodbye from an old, dropped connection of ours (the relay sends it late, after we
        // reconnected) would tell everyone we're gone: say we're here again straight away.
        transport.subscribe(tHost) { bytes ->
            if (JamCrypto.decrypt(code, bytes)?.let { String(it) } == "0" && !closed && !demoted && !ending) sayOnline()
        }
        sayOnline()
        publish { it }
    }

    private fun startListener() {
        transport.connect()
        transport.subscribe(tLobby) { onLobbyBytes(it) }
        transport.subscribe(tKeys) { onKeysBytes(it) }
        transport.subscribe(tGrant(uid)) { onGrantBytes(it) }
        transport.subscribe(tState) { onStateBytes(it) }
        transport.subscribe(tHost) { bytes ->
            JamCrypto.decrypt(code, bytes)?.let {
                val online = String(it) == "1"
                if (online) lastHostSignal = clock()
                hostAwaySince = if (online) null else (hostAwaySince ?: clock())
                events.onHostOnline(online)
            }
        }
        transport.subscribe(tFx) { onFxBytes(it) }
        transport.subscribe(tAnswer) { onAnswerBytes(it) }
        // Open rooms (and rooms we hold the secret for) are entered straight away; a locked room
        // waits for [unlock] or [knock].
        val l = lobby
        if (l == null || l.access == JamAccess.OPEN || secret.isNotEmpty()) enter()
        lastPing = clock()
    }

    private fun enter() {
        if (entered || closed) return
        entered = true
        send(JamInbox(JamInbox.JOIN, uid, myName, pk = memberKey?.publicKeyB64, user = myUser))
        transport.refresh()
    }

    /** Listener: tries a password. False when it's wrong (nothing is sent). */
    fun unlock(password: String): Boolean {
        val l = lobby ?: return false
        val s = JamCrypto.passwordSecret(code, password)
        if (l.check.isNotEmpty() && !JamCrypto.checks(code, s, l.check)) return false
        secret = s
        entered = false
        enter()
        return true
    }

    /** Listener: asks the host of an invite-only room to let you in. */
    fun knock() {
        val pk = memberKey?.publicKeyB64 ?: return
        val k = JamKnock(uid, myName, myUser, pk, clock())
        transport.publish(tKnock, JamCrypto.encrypt(code, jamJson.encodeToString(JamKnock.serializer(), k).toByteArray()), retained = false)
    }

    // ---- Host: room changes ---------------------------------------------------------------

    /**
     * What the room is playing. Call on play/pause/seek and every ~15 s while playing. [sync]
     * also tells every listener to line up with this exact moment ("Sync all").
     */
    fun setPlayback(track: Track?, positionMs: Long, playing: Boolean, byName: String? = null, sync: Boolean = false) = publish { s ->
        val same = s.playback.track?.videoId == track?.videoId
        s.retire(track).copy(
            syncId = if (sync) s.syncId + 1 else s.syncId,
            playback = JamPlayback(
                track, positionMs.coerceAtLeast(0), playing, clock(),
                byName ?: s.playback.byName.takeIf { same }.orEmpty(),
                if (byName == null && same) s.playback.byUid else uid,
            ),
        )
    }

    /** Starts the first queued song. Returns it, or null when the queue is empty. */
    fun startNext(): JamEntry? {
        var next: JamEntry? = null
        publish { s ->
            next = s.queue.firstOrNull()
            val n = next ?: return@publish s.copy(playback = s.playback.copy(playing = false, updatedAt = clock()))
            s.retire(n.track).copy(
                queue = s.queue.drop(1),
                playback = JamPlayback(n.track, 0, true, clock(), n.byName, n.byUid),
            )
        }
        return next
    }

    /** Plays [track] now, taking it out of the queue/requests if it was there. */
    fun playNow(track: Track, byName: String = myName, byUid: String = uid): JamEntry {
        var entry = JamEntry(track, byUid, byName, at = clock())
        publish { s ->
            (s.requests + s.queue).firstOrNull { it.track.videoId == track.videoId }?.let { entry = it }
            s.retire(track).copy(
                queue = s.queue.filter { it.track.videoId != track.videoId },
                requests = s.requests.filter { it.track.videoId != track.videoId },
                playback = JamPlayback(track, 0, true, clock(), entry.byName, entry.byUid),
            )
        }
        return entry
    }

    /** Adds songs to the end of the queue, skipping any already in the room. Returns how many were added. */
    fun enqueue(tracks: List<Track>, byName: String = myName): Int {
        var added = 0
        publish { s ->
            val taken = (s.queue.map { it.track.videoId } + listOfNotNull(s.playback.track?.videoId)).toMutableSet()
            var order = QueueOrder.appendAfter(s.queue.map { it.order })
            val fresh = tracks.filter { taken.add(it.videoId) }.map { t -> JamEntry(t, uid, byName, order, clock()).also { order += 1.0 } }
            added = fresh.size
            val ids = fresh.map { it.track.videoId }.toSet()
            s.copy(queue = s.queue + fresh, requests = s.requests.filter { it.track.videoId !in ids })
        }
        return added
    }

    fun accept(videoId: String) = publish { s ->
        val r = s.requests.firstOrNull { it.track.videoId == videoId } ?: return@publish s
        s.copy(
            requests = s.requests - r,
            queue = s.queue + r.copy(order = QueueOrder.appendAfter(s.queue.map { it.order })),
        )
    }

    fun decline(videoId: String) = publish { s -> s.copy(requests = s.requests.filter { it.track.videoId != videoId }) }

    fun removeFromQueue(videoId: String) = publish { s -> s.copy(queue = s.queue.filter { it.track.videoId != videoId }) }

    fun moveToFront(videoId: String) = publish { s ->
        val e = s.queue.firstOrNull { it.track.videoId == videoId } ?: return@publish s
        val moved = e.copy(order = QueueOrder.prependBefore(s.queue.map { it.order }))
        s.copy(queue = (listOf(moved) + (s.queue - e)))
    }

    /** Moves a queued song to position [toIndex] (0 = next up). */
    fun moveTo(videoId: String, toIndex: Int) = publish { s ->
        val from = s.queue.indexOfFirst { it.track.videoId == videoId }
        if (from < 0) return@publish s
        val list = s.queue.toMutableList()
        val e = list.removeAt(from)
        list.add(toIndex.coerceIn(0, list.size), e)
        s.copy(queue = list.mapIndexed { i, it -> it.copy(order = (i + 1).toDouble()) })
    }

    fun shuffleQueue(random: Random = Random.Default) = publish { s ->
        val orders = QueueOrder.shuffled(s.queue.map { it.track.videoId }, random)
        s.copy(queue = s.queue.map { it.copy(order = orders[it.track.videoId] ?: it.order) }.sortedBy { it.order })
    }

    /** Host: lets everyone in the room change the song (or only the host). */
    fun setOpenControl(enabled: Boolean) = publish { s -> s.copy(openControl = enabled) }

    /** Listener: skip to the next song (the host's phone does it, when everyone may). */
    fun askSkip() = send(JamInbox(JamInbox.SKIP, uid, myName))

    /** Listener: play [track] now (the host's phone does it, when everyone may). */
    fun askPlayNow(track: Track) = send(JamInbox(JamInbox.PLAY_NOW, uid, myName, track = track))

    /** Your username changed (or loaded after you came in): everyone sees the new one. */
    fun setUser(user: String) {
        if (user == myUser) return
        myUser = user
        if (isHost) publish { s -> s.copy(members = s.members.map { if (it.uid == uid) it.copy(user = user) else it }) }
        else if (entered) { lastPing = clock(); send(JamInbox(JamInbox.PING, uid, myName, pk = memberKey?.publicKeyB64, user = user)) }
    }

    fun setAutoAccept(enabled: Boolean) = publish { s ->
        if (!enabled) s.copy(autoAccept = false)
        else s.copy(
            autoAccept = true,
            queue = s.queue + s.requests.mapIndexed { i, r -> r.copy(order = QueueOrder.appendAfter(s.queue.map { it.order }) + i) },
            requests = emptyList(),
        )
    }

    /**
     * Host: who can come in. Everyone already in the room gets the new secret (sealed for their
     * phone) before the room switches to it; a password room needs [password].
     */
    fun setAccess(access: String, password: String = "") {
        if (!isHost) return
        val next = when (access) {
            JamAccess.PASSWORD -> JamCrypto.passwordSecret(code, password)
            JamAccess.INVITE -> if (secret.startsWith("in")) secret else JamCrypto.inviteSecret()
            else -> ""
        }
        val s = state ?: return
        publishKeys(s, next, force = true)
        secret = next
        publish { it.copy(access = access) }
    }

    /** Host: lets someone who knocked into an invite-only (or password) room. */
    fun admit(knock: JamKnock) = grant(knock.uid, knock.pk, true)
    fun refuse(knock: JamKnock) = grant(knock.uid, knock.pk, false)

    private fun grant(to: String, pk: String, ok: Boolean) {
        val id = identity ?: return
        val box = if (ok) JamCrypto.seal(id, pk, jamJson.encodeToString(JamKeys.serializer(), JamKeys(secret)).toByteArray()).orEmpty() else ""
        val g = JamGrant(to, ok, box)
        transport.publish(tGrant(to), JamCrypto.encrypt(code, jamJson.encodeToString(JamGrant.serializer(), g).toByteArray()), retained = true)
    }

    /**
     * Host: hands the room to [toUid]. They take over at once (same code, same everything); with
     * [leaving] you're also out of the room, otherwise you carry on as a listener.
     * False when they can't host (the web player, or an old version of the app).
     */
    fun handOver(toUid: String, leaving: Boolean): Boolean {
        val s = state ?: return false
        val m = s.members.firstOrNull { it.uid == toUid && it.uid != uid && it.pk.isNotBlank() } ?: return false
        // They become first in line (so they get the room key with this update) and take over.
        publish { st -> st.copy(handoverTo = m.uid, members = if (leaving) st.members.filter { it.uid != uid } else st.members) }
        return true
    }

    /** The person who'd take over if the host left now (earliest to join that can host), or null. */
    fun nextHost(): JamMember? = state?.let { s -> s.heirs.firstNotNullOfOrNull { h -> s.members.firstOrNull { it.uid == h } } }

    /** Ends the room for everyone and removes it from the relay. */
    fun end() {
        if (!isHost) return
        ending = true
        publish { it.copy(ended = true) }
        transport.publish(tState, ByteArray(0), retained = true)
        transport.publish(tKeys, ByteArray(0), retained = true)
        transport.publish(tLobby, ByteArray(0), retained = true)
        transport.publish(tHost, JamCrypto.encrypt(code, "0".toByteArray()), retained = true)
        close()
    }

    // ---- Everyone -----------------------------------------------------------------------------

    /** Listener: asks the host for a song. Checked here first, and again by the host. */
    fun request(track: Track): RoomLogic.RequestCheck {
        val s = state ?: return RoomLogic.RequestCheck.NOT_A_MEMBER
        val check = RoomLogic.checkRequest(
            track.videoId, s.playback.track?.videoId,
            s.queue.map { it.track.videoId }, s.requests.map { it.track.videoId },
        )
        if (check == RoomLogic.RequestCheck.OK) send(JamInbox(JamInbox.REQUEST, uid, myName, newId(), track = track, at = clock()))
        return check
    }

    fun cancelRequest(videoId: String) = send(JamInbox(JamInbox.CANCEL, uid, myName, videoId = videoId))

    /**
     * Sends a chat message: text, a GIF ([url]) or a voice message ([media] already sent with
     * [sendMedia], [durMs] long). GIFs and voice carry a short [text] so older apps show something.
     */
    fun sendChat(text: String, kind: String = JamChat.TEXT, url: String = "", media: String = "", durMs: Long = 0) {
        val msg = text.trim().take(MAX_CHAT)
        if (msg.isEmpty()) return
        val k = kind.takeIf { it == JamChat.GIF || it == JamChat.VOICE } ?: JamChat.TEXT
        val u = url.take(MAX_URL).takeIf { k == JamChat.GIF && it.startsWith("https://") }.orEmpty()
        if (isHost) publish { s -> s.copy(chat = (s.chat + JamChat(newId(), uid, myName, msg, clock(), kind = k, url = u, media = media.take(40), durMs = durMs.coerceIn(0, MAX_VOICE_MS))).takeLast(CHAT_KEPT)) }
        else send(JamInbox(JamInbox.CHAT, uid, myName, newId(), text = msg, at = clock(), kind = k, url = u, media = media.take(40), durMs = durMs))
    }

    /** Changes one of your own messages. */
    fun editChat(id: String, text: String) {
        val msg = text.trim().take(MAX_CHAT)
        if (msg.isEmpty()) return
        if (isHost) publish { s -> s.copy(chat = editedChat(s.chat, id, uid, msg)) }
        else send(JamInbox(JamInbox.CHAT_EDIT, uid, myName, id, text = msg, at = clock()))
    }

    /** Takes back one of your own messages; the host can take back anyone's. */
    fun deleteChat(id: String) {
        state?.chat?.firstOrNull { it.id == id && it.uid == uid && it.media.isNotEmpty() }?.let { clearMedia(it.media) }
        if (isHost) publish { s -> s.copy(chat = s.chat.filter { it.id != id }) }
        else send(JamInbox(JamInbox.CHAT_DELETE, uid, myName, id, at = clock()))
    }

    private fun editedChat(chat: List<JamChat>, id: String, by: String, text: String) =
        chat.map { if (it.id == id && it.uid == by && it.text != text && it.kind == JamChat.TEXT) it.copy(text = text, edited = true) else it }

    /** Sets (or with an empty id, removes) your voice tag, a recording already sent with [sendMedia]. */
    fun setVoiceTag(mediaId: String) {
        if (isHost) publish { s -> s.copy(members = s.members.map { if (it.uid == uid) it.copy(tag = mediaId.take(40)) else it }) }
        else send(JamInbox(JamInbox.TAG, uid, myName, media = mediaId.take(40), at = clock()))
    }

    fun react(emoji: String) {
        val fx = JamFx(newId(), uid, myName, emoji.take(8))
        transport.publish(tFx, JamCrypto.encrypt(key, jamJson.encodeToString(JamFx.serializer(), fx).toByteArray()), retained = false, reliable = false)
        events.onFx(fx)
    }

    // ---- Recordings and pictures (voice messages, voice tags, GIFs from the keyboard) -----------

    /** Puts a recording on the relay for everyone in the room. Returns its id, or null if too big. */
    fun sendMedia(bytes: ByteArray): String? {
        if (bytes.isEmpty() || bytes.size > MAX_MEDIA_BYTES) return null
        val id = newId()
        transport.publish(tMedia(id), JamCrypto.encrypt(key, bytes), retained = true)
        return id
    }

    /** Asks for a recording; it arrives in [Events.onMedia]. */
    fun fetchMedia(id: String) {
        if (id.isBlank() || closed) return
        val t = tMedia(id)
        if (wantedMedia.putIfAbsent(t, id) == null) {
            transport.subscribe(t) { bytes ->
                if (bytes.isEmpty()) return@subscribe
                val plain = JamCrypto.decrypt(key, bytes) ?: return@subscribe
                events.onMedia(id, plain)
            }
        } else transport.refresh()
    }

    /** Removes your recording from the relay. */
    fun clearMedia(id: String) { if (id.isNotBlank() && !closed) transport.publish(tMedia(id), ByteArray(0), retained = true) }

    /** Call every few seconds: listeners ping, the host drops people who disappeared. */
    fun tick() {
        val now = clock()
        if (isHost) {
            // Say we're online now and then, so a late goodbye can't stick.
            if (now - lastOnlineSent >= ONLINE_EVERY_MS && !demoted && !ending && !closed) sayOnline()
            val stale = state?.members?.any { it.uid != uid && now - it.lastSeen > MEMBER_TIMEOUT_MS } == true
            if (stale) publish { s -> s.copy(members = s.members.filter { it.uid == uid || now - it.lastSeen <= MEMBER_TIMEOUT_MS }) }
        } else {
            if (entered && now - lastPing >= PING_EVERY_MS) {
                lastPing = now
                send(JamInbox(JamInbox.PING, uid, myName, pk = memberKey?.publicKeyB64, user = myUser))
            }
            maybeTakeOver(now)
        }
    }

    /** Listener next in line: take over when the host hands over or has been gone a while. */
    private fun maybeTakeOver(now: Long) {
        val s = state ?: return
        val k = heirKey ?: return
        if (tookOver || closed) return
        val place = s.heirs.indexOf(uid)
        val handed = s.handoverTo == uid
        // Gone means both: the relay says the host is offline, and nothing new came from them since.
        val away = hostAwaySince?.let { now - maxOf(it, lastHostSignal) } ?: 0L
        if (handed || (place >= 0 && away >= HOST_GRACE_MS * (place + 1))) {
            tookOver = true
            events.onTakeOver(k, s)
        }
    }

    /** Host: removes [memberUid] from the room. They're told, dropped, and can't rejoin this room. */
    fun kick(memberUid: String) {
        if (memberUid == uid) return
        publish { s ->
            s.copy(
                members = s.members.filter { it.uid != memberUid },
                kicked = (s.kicked.filter { it != memberUid } + memberUid).takeLast(50),
                requests = s.requests.filter { it.byUid != memberUid },
            )
        }
    }

    /** Listener leaves; the host should use [end] or [handOver]. */
    fun leave() {
        if (!isHost) send(JamInbox(JamInbox.LEAVE, uid, myName))
        close()
    }

    private fun sayOnline() {
        lastOnlineSent = clock()
        transport.publish(tHost, JamCrypto.encrypt(code, "1".toByteArray()), retained = true)
    }

    fun close() {
        if (closed) return
        closed = true
        runCatching { transport.close() }
    }

    // ---- Internals -------------------------------------------------------------------------

    private fun publish(change: (JamState) -> JamState) {
        val id = identity ?: return
        if (demoted) return
        val next: JamState
        synchronized(lock) {
            val cur = state ?: return
            next = withHeirs(change(cur)).copy(seq = cur.seq + 1, sentAt = clock())
            state = next
            val enc = JamCrypto.encrypt(key, jamJson.encodeToString(JamState.serializer(), next).toByteArray())
            val blob = SignedBlob(b64(enc), b64(id.sign(enc)))
            if (!closed) transport.publish(tState, jamJson.encodeToString(SignedBlob.serializer(), blob).toByteArray(), retained = true)
        }
        publishLobby(next)
        publishKeys(next, secret)
        events.onState(next)
    }

    /** The next hosts in line: the earliest to join who can host (a phone with a key, still here). */
    private fun withHeirs(s: JamState): JamState {
        val pinned = s.handoverTo.takeIf { h -> s.members.any { it.uid == h } }
        val line = s.members.filter { it.uid != uid && it.pk.isNotBlank() }.sortedBy { if (it.joinedAt > 0) it.joinedAt else Long.MAX_VALUE }.map { it.uid }
        val heirs = (listOfNotNull(pinned) + line).distinct().take(HEIRS)
        return if (heirs == s.heirs) s else s.copy(heirs = heirs)
    }

    private var lastLobbySig = ""
    private fun publishLobby(s: JamState) {
        if (closed) return
        val sig = "${s.name}|${s.hostName}|${s.access}|$secret"
        if (sig == lastLobbySig) return
        lastLobbySig = sig
        val l = JamLobby(s.name, s.hostName, s.access, s.hostPk, if (secret.isEmpty()) "" else JamCrypto.check(code, secret), clock())
        transport.publish(tLobby, JamCrypto.encrypt(code, jamJson.encodeToString(JamLobby.serializer(), l).toByteArray()), retained = true)
    }

    /** Seals the room's secret for everyone in it, and the signing key for the next hosts in line. */
    private fun publishKeys(s: JamState, forSecret: String, force: Boolean = false) {
        val id = identity ?: return
        if (closed) return
        val people = s.members.filter { it.uid != uid && it.pk.isNotBlank() }
        val sig = forSecret + "|" + s.heirs.joinToString(",") + "|" + people.joinToString(",") { it.uid + ":" + it.pk.takeLast(12) }
        if (!force && sig == lastKeysSig) return
        lastKeysSig = sig
        val boxes = people.mapNotNull { m ->
            val keys = JamKeys(forSecret, if (m.uid in s.heirs) id.privateKeyB64 else "")
            JamCrypto.seal(id, m.pk, jamJson.encodeToString(JamKeys.serializer(), keys).toByteArray())?.let { m.uid to it }
        }.toMap()
        val drop = JamKeyDrop(++keysSeq, boxes)
        transport.publish(tKeys, JamCrypto.encrypt(code, jamJson.encodeToString(JamKeyDrop.serializer(), drop).toByteArray()), retained = true)
    }

    /** When the room moves on from the current song to [next], remember the old one as played. */
    private fun JamState.retire(next: Track?): JamState {
        val old = playback.track ?: return this
        if (old.videoId == next?.videoId) return this
        val entry = JamEntry(old, playback.byUid, playback.byName, at = clock())
        return copy(played = (played.filter { it.track.videoId != old.videoId } + entry).takeLast(PLAYED_KEPT))
    }

    private fun send(msg: JamInbox) {
        if (closed) return
        transport.publish(tInbox, JamCrypto.encrypt(key, jamJson.encodeToString(JamInbox.serializer(), msg).toByteArray()), retained = false)
    }

    /** Listener: asks the relay for the room's latest state again. */
    fun refresh() { if (!closed) transport.refresh() }

    /** When the room's state last arrived (this session's clock), for spotting a quiet connection. */
    @Volatile var lastHeardAt = 0L
        private set

    private fun onStateBytes(bytes: ByteArray) {
        if (bytes.isEmpty()) return
        val blob = runCatching { jamJson.decodeFromString(SignedBlob.serializer(), String(bytes)) }.getOrNull() ?: return
        val enc = runCatching { unb64(blob.c) }.getOrNull() ?: return
        val plain = JamCrypto.decrypt(key, enc) ?: return
        val st = runCatching { jamJson.decodeFromString(JamState.serializer(), String(plain)) }.getOrNull() ?: return
        // Only the owner of the room code's key may speak for the room.
        if (st.code != code || JamCrypto.codeFor(st.hostPk) != code) return
        if (!JamCrypto.verify(st.hostPk, enc, runCatching { unb64(blob.s) }.getOrNull() ?: return)) return
        if (isHost) {
            // Our own update coming back, or someone who took over while we were away.
            val mine = state ?: return
            val newer = st.epoch > mine.epoch || (st.epoch == mine.epoch && st.hostUid != uid && st.hostUid < uid)
            if (st.hostUid != uid && newer && !demoted) { demoted = true; events.onDemoted(st) }
            return
        }
        lastHeardAt = clock()
        synchronized(lock) {
            val newerEpoch = st.epoch > lastEpoch
            if (!newerEpoch && (st.epoch < lastEpoch || st.sentAt < lastSentAt || (st.sentAt == lastSentAt && st.seq <= lastSeq))) return
            lastEpoch = st.epoch
            lastSentAt = st.sentAt
            lastSeq = st.seq
            state = st
        }
        // Something new from the host: they're here, whatever the relay said before.
        lastHostSignal = clock()
        if (hostAwaySince != null && st.hostUid != uid) { hostAwaySince = null; events.onHostOnline(true) }
        if (!entered) entered = true
        if (uid in st.kicked) { events.onKicked(); return }
        events.onState(st)
        if (st.ended) events.onEnded()
        maybeTakeOver(clock())
    }

    private fun onLobbyBytes(bytes: ByteArray) {
        if (bytes.isEmpty()) return
        val plain = JamCrypto.decrypt(code, bytes) ?: return
        val l = runCatching { jamJson.decodeFromString(JamLobby.serializer(), String(plain)) }.getOrNull() ?: return
        if (l.hostPk.isNotEmpty() && JamCrypto.codeFor(l.hostPk) != code) return
        lobby = l
        // A secret we were given (invite link) that no longer fits: forget it.
        if (secret.isNotEmpty() && l.check.isNotEmpty() && !JamCrypto.checks(code, secret, l.check) && state == null) secret = ""
        if (l.access == JamAccess.OPEN && secret.isEmpty()) enter()
        else if (secret.isNotEmpty()) enter()
        events.onLobby(l)
    }

    private fun onKeysBytes(bytes: ByteArray) {
        if (bytes.isEmpty()) return
        val mine = memberKey ?: return
        val plain = JamCrypto.decrypt(code, bytes) ?: return
        val drop = runCatching { jamJson.decodeFromString(JamKeyDrop.serializer(), String(plain)) }.getOrNull() ?: return
        val box = drop.boxes[uid] ?: return
        val hostPk = state?.hostPk ?: lobby?.hostPk ?: return
        val keys = JamCrypto.open(mine, hostPk, box)?.let { runCatching { jamJson.decodeFromString(JamKeys.serializer(), String(it)) }.getOrNull() } ?: return
        if (keys.roomKey.isNotEmpty()) {
            val k = JamIdentity.restore(hostPk, keys.roomKey)
            if (k != null && k.code == code) heirKey = k
        } else heirKey = null
        maybeTakeOver(clock())
        if (keys.secret != secret) {
            secret = keys.secret
            transport.refresh()
        }
    }

    private fun onGrantBytes(bytes: ByteArray) {
        if (bytes.isEmpty() || isHost) return
        val mine = memberKey ?: return
        val plain = JamCrypto.decrypt(code, bytes) ?: return
        val g = runCatching { jamJson.decodeFromString(JamGrant.serializer(), String(plain)) }.getOrNull() ?: return
        if (g.uid != uid) return
        if (!g.ok) { events.onAdmitted(false); return }
        val hostPk = lobby?.hostPk ?: state?.hostPk ?: return
        val keys = JamCrypto.open(mine, hostPk, g.box)?.let { runCatching { jamJson.decodeFromString(JamKeys.serializer(), String(it)) }.getOrNull() } ?: return
        secret = keys.secret
        transport.publish(tGrant(uid), ByteArray(0), retained = true)
        entered = false
        enter()
        events.onAdmitted(true)
    }

    private fun onKnockBytes(bytes: ByteArray) {
        val plain = JamCrypto.decrypt(code, bytes) ?: return
        val k = runCatching { jamJson.decodeFromString(JamKnock.serializer(), String(plain)) }.getOrNull() ?: return
        if (k.uid.isBlank() || k.pk.isBlank() || state?.kicked?.contains(k.uid) == true) return
        events.onKnock(k.copy(name = k.name.trim().take(30).ifBlank { "Someone" }))
    }

    private fun onInbox(bytes: ByteArray) {
        val plain = JamCrypto.decrypt(key, bytes) ?: return
        val m = runCatching { jamJson.decodeFromString(JamInbox.serializer(), String(plain)) }.getOrNull() ?: return
        if (m.uid.isBlank() || m.uid == uid) return
        // Removed by the host: nothing they send counts (no rejoining, requests or chat).
        if (state?.kicked?.contains(m.uid) == true) return
        val now = clock()
        val name = m.name.trim().take(30).ifBlank { "Listener" }
        when (m.type) {
            JamInbox.JOIN, JamInbox.PING -> {
                val s = state ?: return
                val existing = s.members.firstOrNull { it.uid == m.uid }
                val pk = m.pk?.take(200) ?: existing?.pk.orEmpty()
                val user = m.user?.take(30) ?: existing?.user.orEmpty()
                if (existing == null || existing.name != name || existing.pk != pk || existing.user != user || m.type == JamInbox.JOIN) {
                    val joined = existing?.joinedAt?.takeIf { it > 0 } ?: now
                    val member = JamMember(m.uid, name, now, pk, user, joined, existing?.tag.orEmpty())
                    publish { st -> st.copy(members = if (existing != null) st.members.map { if (it.uid == m.uid) member else it } else st.members + member) }
                } else synchronized(lock) {
                    state = state?.let { st -> st.copy(members = st.members.map { if (it.uid == m.uid) it.copy(lastSeen = now) else it }) }
                }
            }
            JamInbox.LEAVE -> publish { s -> s.copy(members = s.members.filter { it.uid != m.uid }) }
            JamInbox.REQUEST -> {
                val t = m.track?.takeIf { Track.isValidId(it.videoId) } ?: return
                publish { s ->
                    val check = RoomLogic.checkRequest(
                        t.videoId, s.playback.track?.videoId,
                        s.queue.map { it.track.videoId }, s.requests.map { it.track.videoId },
                    )
                    if (check != RoomLogic.RequestCheck.OK) return@publish s
                    val members = if (s.members.any { it.uid == m.uid }) s.members else s.members + JamMember(m.uid, name, now, joinedAt = now)
                    val entry = JamEntry(t, m.uid, name, QueueOrder.appendAfter(s.queue.map { it.order }), now)
                    if (s.autoAccept) s.copy(queue = s.queue + entry, members = members)
                    else s.copy(requests = s.requests + entry, members = members)
                }
            }
            JamInbox.CANCEL -> publish { s -> s.copy(requests = s.requests.filter { !(it.track.videoId == m.videoId && it.byUid == m.uid) }) }
            JamInbox.CHAT -> {
                val text = m.text?.trim()?.take(MAX_CHAT)?.takeIf { it.isNotEmpty() } ?: return
                val kind = m.kind?.takeIf { it == JamChat.GIF || it == JamChat.VOICE } ?: JamChat.TEXT
                val url = m.url.orEmpty().take(MAX_URL).takeIf { kind == JamChat.GIF && it.startsWith("https://") }.orEmpty()
                val chat = JamChat(m.id.ifBlank { newId() }, m.uid, name, text, now, kind = kind, url = url, media = m.media.orEmpty().take(40), durMs = m.durMs.coerceIn(0, MAX_VOICE_MS))
                publish { s -> s.copy(chat = (s.chat + chat).takeLast(CHAT_KEPT)) }
            }
            // Only the person who wrote a message can change or take it back.
            JamInbox.CHAT_EDIT -> {
                val text = m.text?.trim()?.take(MAX_CHAT)?.takeIf { it.isNotEmpty() } ?: return
                publish { s -> s.copy(chat = editedChat(s.chat, m.id, m.uid, text)) }
            }
            JamInbox.CHAT_DELETE -> publish { s -> s.copy(chat = s.chat.filter { !(it.id == m.id && it.uid == m.uid) }) }
            JamInbox.TAG -> publish { s -> s.copy(members = s.members.map { if (it.uid == m.uid) it.copy(tag = m.media.orEmpty().take(40)) else it }) }
            JamInbox.SKIP, JamInbox.PLAY_NOW -> {
                val s = state ?: return
                if (!s.openControl || s.members.none { it.uid == m.uid }) return
                // One change every few seconds per person, so a double tap doesn't skip two songs.
                val last = lastControl[m.uid] ?: 0L
                if (now - last < CONTROL_GAP_MS) return
                lastControl[m.uid] = now
                val track = m.track?.takeIf { Track.isValidId(it.videoId) }
                if (m.type == JamInbox.PLAY_NOW && track == null) return
                events.onControl(JamControl(m.type, m.uid, name, track))
            }
        }
    }

    private fun onFxBytes(bytes: ByteArray) {
        val plain = JamCrypto.decrypt(key, bytes) ?: return
        val fx = runCatching { jamJson.decodeFromString(JamFx.serializer(), String(plain)) }.getOrNull() ?: return
        if (fx.uid != uid) events.onFx(fx)
    }

    // ---- Song search for the web player --------------------------------------------------------

    /** Asks the host's phone to search; the songs arrive in [Events.onSearchReply]. */
    fun askSearch(query: String): String {
        val id = newId()
        asked += id
        val msg = JamSearch(id, uid, myName, query.trim().take(MAX_QUERY))
        transport.publish(tAsk, JamCrypto.encrypt(key, jamJson.encodeToString(JamSearch.serializer(), msg).toByteArray()), retained = false)
        return id
    }

    /** Host: the songs found for search [id]. */
    fun answerSearch(id: String, tracks: List<Track>) {
        if (!isHost || closed) return
        val reply = JamSearchReply(id, tracks.take(SEARCH_RESULTS).map { it.copy(title = it.title.take(150), artist = it.artist.take(80)) })
        transport.publish(tAnswer, JamCrypto.encrypt(key, jamJson.encodeToString(JamSearchReply.serializer(), reply).toByteArray()), retained = false)
    }

    private fun onAskBytes(bytes: ByteArray) {
        val plain = JamCrypto.decrypt(key, bytes) ?: return
        val ask = runCatching { jamJson.decodeFromString(JamSearch.serializer(), String(plain)) }.getOrNull() ?: return
        if (ask.q.isBlank() || ask.uid.isBlank() || state?.kicked?.contains(ask.uid) == true) return
        // A search every second or so per person is plenty (and keeps the host's phone calm).
        val now = clock()
        val last = lastAsk[ask.uid]
        if (last != null && now - last < SEARCH_GAP_MS) return
        lastAsk[ask.uid] = now
        events.onSearch(ask.copy(q = ask.q.trim().take(MAX_QUERY)))
    }

    private fun onAnswerBytes(bytes: ByteArray) {
        val plain = JamCrypto.decrypt(key, bytes) ?: return
        val reply = runCatching { jamJson.decodeFromString(JamSearchReply.serializer(), String(plain)) }.getOrNull() ?: return
        if (asked.remove(reply.id)) events.onSearchReply(reply)
    }

    private fun newId() = UUID.randomUUID().toString().replace("-", "").take(14)

    companion object {
        const val MAX_CHAT = 300
        const val MAX_URL = 500
        const val CHAT_KEPT = 100
        const val PLAYED_KEPT = 30
        const val PING_EVERY_MS = 20_000L
        /** Shortest time between two song changes from the same person. */
        const val CONTROL_GAP_MS = 2_500L
        const val MAX_QUERY = 100
        const val SEARCH_RESULTS = 20
        const val SEARCH_GAP_MS = 1_000L
        const val MEMBER_TIMEOUT_MS = 75_000L
        /** How long the host can be gone before the next in line takes over (the one after waits twice as long). */
        const val HOST_GRACE_MS = 45_000L
        /** How often the host says it's online. */
        const val ONLINE_EVERY_MS = 30_000L
        const val HEIRS = 2
        /** Voice messages, voice tags and GIFs: small enough for the free relay. */
        const val MAX_MEDIA_BYTES = 200_000
        const val MAX_VOICE_MS = 60_000L

        /**
         * Creates (or resumes, or takes over) a room. The room code comes from [identity].
         * [keepMembers] keeps everyone in [resume] (taking over from another host).
         */
        fun host(
            transport: JamTransport,
            identity: JamIdentity,
            uid: String,
            name: String,
            roomName: String,
            events: Events,
            resume: JamState? = null,
            clock: () -> Long = System::currentTimeMillis,
            memberKey: JamIdentity? = null,
            user: String = "",
            secret: String = "",
            access: String = JamAccess.OPEN,
            keepMembers: Boolean = false,
        ): JamSession = JamSession(transport, identity.code, uid, name, identity, clock, events, memberKey, user, secret)
            .also { it.startHost(roomName, resume, keepMembers, if (secret.isEmpty()) JamAccess.OPEN else access) }

        /** Joins a room by code ([secret] for an invite link or a room you were let into). The first state arrives through [Events.onState]. */
        fun join(
            transport: JamTransport,
            code: String,
            uid: String,
            name: String,
            events: Events,
            clock: () -> Long = System::currentTimeMillis,
            memberKey: JamIdentity? = null,
            user: String = "",
            secret: String = "",
        ): JamSession = JamSession(transport, code, uid, name, null, clock, events, memberKey, user, secret).also { it.startListener() }
    }
}
