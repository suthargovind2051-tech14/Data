package com.keval.music.core.social

import com.keval.music.core.jam.JamTransport
import java.util.concurrent.ConcurrentHashMap

/**
 * The live side of friends, over the same free relay as rooms (so it costs nothing):
 * - your presence (online, what's playing, your room) is kept on your topic, readable only by
 *   friends; when the app vanishes the relay marks you offline by itself;
 * - you see each friend's presence the moment it changes;
 * - a room invite is left on the friend's topic, waiting for them if they're away;
 * - shared playlists: an invite is left the same way, and each playlist has its own locked topic
 *   where "it changed" is said to the people in it who have the app open.
 */
class SocialLink(
    private val transport: JamTransport,
    private val uid: String,
    private val key: String,
    private val events: Events,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    interface Events {
        fun onPresence(uid: String, presence: Presence) {}
        fun onInvite(invite: FriendInvite) {}
        fun onTogetherInvite(invite: TogetherInvite) {}
        fun onTogetherPing(ping: TogetherPing) {}
        /** A friend sent you a song. */
        fun onSuggestion(s: SongSuggestion) {}
    }

    private val mine = SocialCrypto.topic(uid)
    /** Friends being watched: uid → their key. */
    private val friends = ConcurrentHashMap<String, String>()
    @Volatile private var closed = false
    /** An invite that arrived before that friend was known here (the list loads after connecting). */
    @Volatile private var waiting: FriendInvite? = null
    /** Shared playlists being followed: id → the playlist's key. */
    private val lists = ConcurrentHashMap<String, String>()

    /** Connects and says you're online. Blocking. */
    fun start(presence: Presence) {
        transport.connect(will = Triple("$mine/p", SocialCrypto.seal(key, Presence(online = false, at = clock())), true))
        transport.subscribe("$mine/i") { bytes ->
            if (bytes.isEmpty()) return@subscribe
            val invite = SocialCrypto.openInvite(key, bytes) ?: return@subscribe
            if (!invite.fresh(clock())) return@subscribe
            if (friends.containsKey(invite.fromUid)) events.onInvite(invite) else waiting = invite
        }
        transport.subscribe("$mine/g") { bytes ->
            if (bytes.isEmpty()) return@subscribe
            val s = SocialCrypto.openSuggestion(key, bytes) ?: return@subscribe
            if (clock() - s.at < 3 * 86_400_000L) events.onSuggestion(s)
        }
        transport.subscribe("$mine/s") { bytes ->
            if (bytes.isEmpty()) return@subscribe
            val invite = SocialCrypto.openTogetherInvite(key, bytes) ?: return@subscribe
            if (invite.fresh(clock())) events.onTogetherInvite(invite)
        }
        setPresence(presence)
    }

    fun setPresence(presence: Presence) {
        if (closed) return
        transport.publish("$mine/p", SocialCrypto.seal(key, presence.copy(at = clock())), retained = true)
    }

    /** Starts (or keeps) following a friend's presence. */
    fun watch(friendUid: String, friendKey: String) {
        if (closed || friendKey.isBlank()) return
        val known = friends.put(friendUid, friendKey)
        waiting?.takeIf { it.fromUid == friendUid }?.let { waiting = null; events.onInvite(it) }
        if (known != null) return
        transport.subscribe(SocialCrypto.topic(friendUid) + "/p") { bytes ->
            val k = friends[friendUid] ?: return@subscribe
            if (bytes.isEmpty()) return@subscribe
            SocialCrypto.openPresence(k, bytes)?.let { events.onPresence(friendUid, it) }
        }
    }

    /** Stops showing a friend (after removing them). */
    fun forget(friendUid: String) { friends.remove(friendUid) }

    fun invite(friendUid: String, friendKey: String, invite: FriendInvite) {
        if (closed) return
        transport.publish(SocialCrypto.topic(friendUid) + "/i", SocialCrypto.seal(friendKey, invite.copy(at = clock())), retained = true)
    }

    /** Follows a shared playlist's changes (said by the people in it while they have the app open). */
    fun followTogether(id: String, listKey: String) {
        if (closed || listKey.isBlank()) return
        if (lists.put(id, listKey) != null) return
        transport.subscribe(SocialCrypto.togetherTopic(id)) { bytes ->
            val k = lists[id] ?: return@subscribe
            if (bytes.isEmpty()) return@subscribe
            SocialCrypto.openPing(k, bytes)?.takeIf { it.id == id }?.let { events.onTogetherPing(it) }
        }
    }

    /** Stops showing a shared playlist's changes (after leaving it). */
    fun unfollowTogether(id: String) { lists.remove(id) }

    /** Tells the people in a shared playlist that it changed. */
    fun pingTogether(listKey: String, ping: TogetherPing) {
        if (closed || listKey.isBlank()) return
        transport.publish(SocialCrypto.togetherTopic(ping.id), SocialCrypto.seal(listKey, ping.copy(at = clock())), retained = false)
    }

    /** Leaves a shared playlist invite on a friend's topic (it waits there if they're away). */
    fun inviteTogether(friendUid: String, friendKey: String, invite: TogetherInvite) {
        if (closed || friendKey.isBlank()) return
        transport.publish(SocialCrypto.topic(friendUid) + "/s", SocialCrypto.seal(friendKey, invite.copy(at = clock())), retained = true)
    }

    /** The shared playlist invite waiting for you was seen: take it down. */
    /** Sends [friendUid] a song, waiting on their topic if they're away (the database keeps it too). */
    fun suggest(friendUid: String, friendKey: String, s: SongSuggestion) {
        if (closed) return
        transport.publish(SocialCrypto.topic(friendUid) + "/g", SocialCrypto.seal(friendKey, s), retained = true)
    }

    fun clearTogetherInvite() {
        if (!closed) transport.publish("$mine/s", ByteArray(0), retained = true)
    }

    /** The invite waiting for you was seen: take it down so it doesn't show again. */
    fun clearInvite() {
        if (!closed) transport.publish("$mine/i", ByteArray(0), retained = true)
    }

    /** Says you're offline and disconnects. */
    fun stop() {
        if (closed) return
        runCatching { transport.publish("$mine/p", SocialCrypto.seal(key, Presence(online = false, at = clock())), retained = true) }
        closed = true
        transport.close()
    }
}
