package com.keval.music.core.jam

import com.keval.music.core.RoomLogic
import com.keval.music.core.Track
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JamSessionTest {
    private fun t(n: Int) = Track("video${n.toString().padStart(6, '0')}", "Song $n", "Artist")

    private class Recorder : JamSession.Events {
        val states = mutableListOf<JamState>()
        val fx = mutableListOf<JamFx>()
        var ended = false
        var hostOnline: Boolean? = null
        var kicked = false
        val searches = mutableListOf<JamSearch>()
        val replies = mutableListOf<JamSearchReply>()
        override fun onSearch(search: JamSearch) { searches += search }
        override fun onSearchReply(reply: JamSearchReply) { replies += reply }
        override fun onKicked() { kicked = true }
        override fun onState(state: JamState) { states += state }
        override fun onFx(fx: JamFx) { this.fx += fx }
        override fun onEnded() { ended = true }
        override fun onHostOnline(online: Boolean) { hostOnline = online }
        val last get() = states.last()
    }

    private var now = 1_000_000L
    private val clock = { now }

    private fun room(): Triple<MemoryBroker, JamSession, Recorder> {
        val broker = MemoryBroker()
        val rec = Recorder()
        val host = JamSession.host(MemoryTransport(broker), JamIdentity.generate(), "host", "Keval", "Friday", rec, clock = clock)
        return Triple(broker, host, rec)
    }

    @Test fun codesAreDerivedFromTheHostKeyAndIdentitiesRestore() {
        val id = JamIdentity.generate()
        assertEquals(RoomLogic.CODE_LENGTH, id.code.length)
        assertEquals(id.code, RoomLogic.normalizeCode(id.code))
        val back = JamIdentity.restore(id.publicKeyB64, id.privateKeyB64)!!
        assertEquals(id.code, back.code)
        assertNotEquals(id.code, JamIdentity.generate().code)
    }

    @Test fun listenerJoinsSeesStateAndRequestsAreUnique() {
        val (broker, host, hostRec) = room()
        val a = Recorder(); val b = Recorder()
        val alice = JamSession.join(MemoryTransport(broker), host.code, "alice", "Alice", a, clock)
        val bob = JamSession.join(MemoryTransport(broker), host.code, "bob", "Bob", b, clock)

        assertEquals("Friday", a.last.name)
        assertEquals(setOf("host", "alice", "bob"), hostRec.last.members.map { it.uid }.toSet())
        assertEquals(true, a.hostOnline)

        host.enqueue(listOf(t(1)))
        host.startNext()
        assertEquals(t(1), b.last.playback.track)

        assertEquals(RoomLogic.RequestCheck.NOW_PLAYING, alice.request(t(1)))
        assertEquals(RoomLogic.RequestCheck.OK, alice.request(t(2)))
        assertEquals(RoomLogic.RequestCheck.ALREADY_REQUESTED, bob.request(t(2)))
        assertEquals(listOf(t(2)), b.last.requests.map { it.track })
        assertEquals("Alice", b.last.requests.single().byName)

        host.accept(t(2).videoId)
        assertEquals(RoomLogic.RequestCheck.ALREADY_QUEUED, bob.request(t(2)))
        assertEquals(listOf(t(2)), a.last.queue.map { it.track })
        assertTrue(a.last.requests.isEmpty())
    }

    @Test fun hostEnforcesUniquenessEvenWhenTwoRequestsRace() {
        val (broker, host, hostRec) = room()
        val a = JamSession.join(MemoryTransport(broker), host.code, "alice", "Alice", Recorder(), clock)
        val b = JamSession.join(MemoryTransport(broker), host.code, "bob", "Bob", Recorder(), clock)
        // Both send before either sees the other's request.
        val raw = MemoryTransport(broker)
        val msg = { uid: String -> JamCrypto.encrypt(host.code, jamJson.encodeToString(JamInbox.serializer(), JamInbox(JamInbox.REQUEST, uid, uid, "x$uid", track = t(5))).toByteArray()) }
        raw.publish(JamCrypto.topicFor(host.code) + "/i", msg("alice"), false)
        raw.publish(JamCrypto.topicFor(host.code) + "/i", msg("bob"), false)
        assertEquals(1, hostRec.last.requests.size)
        assertEquals("alice", hostRec.last.requests.single().byUid)
        a.close(); b.close()
    }

    @Test fun onlyTheHostCanChangeTheRoom() {
        val (broker, host, _) = room()
        val a = Recorder()
        JamSession.join(MemoryTransport(broker), host.code, "alice", "Alice", a, clock)
        val before = a.states.size

        // An impostor with its own key publishes a fake state on the room topic.
        val impostor = JamIdentity.generate()
        val fake = JamState(code = host.code, name = "Hacked", hostUid = "evil", hostName = "Evil", hostPk = impostor.publicKeyB64, seq = 999, sentAt = now + 10)
        val enc = JamCrypto.encrypt(host.code, jamJson.encodeToString(JamState.serializer(), fake).toByteArray())
        val blob = jamJson.encodeToString(SignedBlob.serializer(), SignedBlob(b64(enc), b64(impostor.sign(enc))))
        MemoryTransport(broker).publish(JamCrypto.topicFor(host.code) + "/s", blob.toByteArray(), true)
        assertEquals(before, a.states.size)
        assertEquals("Friday", a.last.name)

        // Listeners asking to control playback is simply not a message type; requests stay requests.
        host.setPlayback(t(1), 30_000, true)
        assertEquals(30_000, a.last.playback.positionMs)
    }

    @Test fun wrongCodeSeesNothing() {
        val (broker, host, _) = room()
        val other = JamIdentity.generate().code
        val r = Recorder()
        JamSession.join(MemoryTransport(broker), other, "x", "X", r, clock)
        assertTrue(r.states.isEmpty())
        assertNull(JamCrypto.decrypt(other, JamCrypto.encrypt(host.code, "hi".toByteArray())))
        assertTrue(broker.published.none { String(it.second).contains("Friday") }, "relay only sees ciphertext")
    }

    @Test fun peopleEditAndTakeBackOnlyTheirOwnMessagesAndTheHostCanRemoveAny() {
        val (broker, host, hostRec) = room()
        val a = Recorder(); val b = Recorder()
        val alice = JamSession.join(MemoryTransport(broker), host.code, "alice", "Alice", a, clock)
        val bob = JamSession.join(MemoryTransport(broker), host.code, "bob", "Bob", b, clock)
        alice.sendChat("helo")
        bob.sendChat("hi all")
        host.sendChat("welcome")
        val (aliceMsg, bobMsg, hostMsg) = hostRec.last.chat

        alice.editChat(aliceMsg.id, "hello")
        bob.editChat(aliceMsg.id, "hacked")
        assertEquals("hello", b.last.chat.first().text)
        assertTrue(b.last.chat.first().edited)
        assertFalse(b.last.chat[1].edited)

        bob.deleteChat(aliceMsg.id) // not his
        assertEquals(3, a.last.chat.size)
        bob.deleteChat(bobMsg.id)
        assertEquals(listOf(aliceMsg.id, hostMsg.id), a.last.chat.map { it.id })
        host.deleteChat(aliceMsg.id) // the host can remove anything
        assertEquals(listOf(hostMsg.id), b.last.chat.map { it.id })
        host.editChat(hostMsg.id, "welcome everyone")
        assertEquals("welcome everyone", a.last.chat.single().text)
    }

    @Test fun chatReactionsQueueOpsAndPresence() {
        val (broker, host, hostRec) = room()
        val a = Recorder()
        val alice = JamSession.join(MemoryTransport(broker), host.code, "alice", "Alice", a, clock)
        alice.sendChat("  hello  ")
        host.sendChat("hey!")
        assertEquals(listOf("hello", "hey!"), a.last.chat.map { it.text })
        assertEquals("Alice", hostRec.last.chat.first().name)

        alice.react("🔥")
        assertEquals("🔥", hostRec.fx.single().emoji)
        assertEquals("🔥", a.fx.single().emoji)

        assertEquals(3, host.enqueue(listOf(t(1), t(2), t(3), t(2))))
        host.moveToFront(t(3).videoId)
        assertEquals(listOf(t(3), t(1), t(2)), a.last.queue.map { it.track })
        host.removeFromQueue(t(1).videoId)
        host.shuffleQueue(Random(1))
        assertEquals(setOf(t(3), t(2)), a.last.queue.map { it.track }.toSet())
        assertEquals(t(3), host.playNow(t(3)).track)
        assertEquals(listOf(t(2)), a.last.queue.map { it.track })

        host.setAutoAccept(true)
        alice.request(t(9))
        assertEquals(listOf(t(2), t(9)), a.last.queue.map { it.track })

        now += JamSession.MEMBER_TIMEOUT_MS + 1
        host.tick()
        assertEquals(listOf("host"), hostRec.last.members.map { it.uid })
        alice.tick() // ping brings Alice back
        assertTrue(hostRec.last.members.any { it.uid == "alice" })
    }

    @Test fun playedHistoryAndReorder() {
        val (broker, host, _) = room()
        val a = Recorder()
        val alice = JamSession.join(MemoryTransport(broker), host.code, "alice", "Alice", a, clock)
        host.setAutoAccept(true)
        alice.request(t(1))
        host.enqueue(listOf(t(2), t(3), t(4)))
        host.startNext()
        assertEquals("alice", a.last.playback.byUid)
        assertTrue(a.last.played.isEmpty())

        host.startNext()
        assertEquals(listOf(t(1)), a.last.played.map { it.track })
        assertEquals("Alice", a.last.played.single().byName)
        assertEquals("alice", a.last.played.single().byUid)

        // Pause / seek on the same song doesn't add history.
        host.setPlayback(t(2), 10_000, false)
        assertEquals(1, a.last.played.size)

        host.moveTo(t(4).videoId, 0)
        assertEquals(listOf(t(4), t(3)), a.last.queue.map { it.track })
        host.moveTo(t(4).videoId, 99)
        assertEquals(listOf(t(3), t(4)), a.last.queue.map { it.track })
        assertEquals(t(3), host.startNext()!!.track)
        assertEquals(listOf(t(1), t(2)), a.last.played.map { it.track })

        host.playNow(t(9))
        assertEquals(listOf(t(1), t(2), t(3)), a.last.played.map { it.track })
        repeat(JamSession.PLAYED_KEPT + 5) { host.playNow(t(100 + it)) }
        assertEquals(JamSession.PLAYED_KEPT, a.last.played.size)
    }

    @Test fun endingAndCrashing() {
        val broker = MemoryBroker()
        val transport = MemoryTransport(broker)
        val host = JamSession.host(transport, JamIdentity.generate(), "host", "Keval", "R", Recorder(), clock = clock)
        val a = Recorder()
        JamSession.join(MemoryTransport(broker), host.code, "alice", "Alice", a, clock)
        transport.crash()
        assertEquals(false, a.hostOnline)

        // Host comes back and resumes with the same identity → same code, state continues.
        val (broker2, host2, _) = room()
        val b = Recorder()
        JamSession.join(MemoryTransport(broker2), host2.code, "bob", "Bob", b, clock)
        host2.end()
        assertTrue(b.ended)
        val late = Recorder()
        JamSession.join(MemoryTransport(broker2), host2.code, "late", "Late", late, clock)
        assertTrue(late.states.isEmpty(), "ended rooms disappear from the relay")
        assertFalse(b.states.isEmpty())
    }

    @Test fun hostCanRemoveSomeoneAndTheyCantComeBack() {
        val (broker, host, hostRec) = room()
        val a = Recorder(); val b = Recorder()
        val alice = JamSession.join(MemoryTransport(broker), host.code, "alice", "Alice", a, clock)
        JamSession.join(MemoryTransport(broker), host.code, "bob", "Bob", b, clock)
        assertEquals(RoomLogic.RequestCheck.OK, alice.request(t(5)))

        host.kick("alice")
        assertTrue(a.kicked)
        assertFalse(b.kicked)
        assertEquals(setOf("host", "bob"), hostRec.last.members.map { it.uid }.toSet())
        // Her pending request goes too, and nothing she sends counts any more.
        assertTrue(hostRec.last.requests.isEmpty())
        alice.request(t(6))
        assertTrue(hostRec.last.requests.isEmpty())
        // Joining again with the same phone: removed straight away.
        val again = Recorder()
        JamSession.join(MemoryTransport(broker), host.code, "alice", "Alice", again, clock)
        assertTrue(again.kicked)
        assertFalse(hostRec.last.members.any { it.uid == "alice" })
    }

    @Test fun syncAllTellsListenersToLineUp() {
        val (broker, host, _) = room()
        val b = Recorder()
        JamSession.join(MemoryTransport(broker), host.code, "bob", "Bob", b, clock)
        host.setPlayback(t(1), 30_000, true)
        val before = b.last.syncId
        // An ordinary update (the regular "still playing" one) doesn't ask for a jump.
        host.setPlayback(t(1), 38_000, true)
        assertEquals(before, b.last.syncId)
        host.setPlayback(t(1), 40_000, true, sync = true)
        assertEquals(before + 1, b.last.syncId)
        assertEquals(40_000, b.last.playback.positionMs)
    }

    @Test fun webPlayerCanSearchThroughTheHostsPhone() {
        val (broker, host, hostRec) = room()
        val a = Recorder(); val b = Recorder()
        val alice = JamSession.join(MemoryTransport(broker), host.code, "alice", "Alice", a, clock)
        JamSession.join(MemoryTransport(broker), host.code, "bob", "Bob", b, clock)
        val id = alice.askSearch("  arijit singh  ")
        assertEquals(listOf("arijit singh"), hostRec.searches.map { it.q })
        host.answerSearch(hostRec.searches.single().id, listOf(t(1), t(2)))
        // Only the one who asked gets the songs.
        assertEquals(id, a.replies.single().id)
        assertEquals(listOf(t(1), t(2)), a.replies.single().tracks)
        assertTrue(b.replies.isEmpty())
        // Searching again straight away is ignored; a second later it's fine.
        alice.askSearch("garba")
        assertEquals(1, hostRec.searches.size)
        now += 1_500
        alice.askSearch("garba")
        assertEquals(2, hostRec.searches.size)
    }
}
