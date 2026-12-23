package com.keval.music.core.jam

import com.keval.music.core.Track
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Private rooms, handing the room to someone else, and recordings in the room. */
class JamRoomsTest {
    private fun t(n: Int) = Track("video${n.toString().padStart(6, '0')}", "Song $n", "Artist")

    private open class Rec : JamSession.Events {
        val states = mutableListOf<JamState>()
        var lobby: JamLobby? = null
        val knocks = mutableListOf<JamKnock>()
        var admitted: Boolean? = null
        var takeOver: Pair<JamIdentity, JamState>? = null
        var demoted: JamState? = null
        val media = mutableMapOf<String, ByteArray>()
        val controls = mutableListOf<JamControl>()
        override fun onControl(control: JamControl) { controls += control }
        override fun onState(state: JamState) { states += state }
        override fun onLobby(lobby: JamLobby) { this.lobby = lobby }
        override fun onKnock(knock: JamKnock) { knocks += knock }
        override fun onAdmitted(ok: Boolean) { admitted = ok }
        override fun onTakeOver(identity: JamIdentity, state: JamState) { takeOver = identity to state }
        override fun onDemoted(state: JamState) { demoted = state }
        override fun onMedia(id: String, bytes: ByteArray) { media[id] = bytes }
        val last get() = states.last()
    }

    private var now = 5_000_000L
    private val clock = { now }

    private fun host(broker: MemoryBroker, rec: Rec, access: String = JamAccess.OPEN, password: String = ""): Pair<JamSession, JamIdentity> {
        val id = JamIdentity.generate()
        val secret = when (access) {
            JamAccess.PASSWORD -> JamCrypto.passwordSecret(id.code, password)
            JamAccess.INVITE -> JamCrypto.inviteSecret()
            else -> ""
        }
        val s = JamSession.host(MemoryTransport(broker), id, "host", "Keval", "Friday", rec, clock = clock, memberKey = JamIdentity.generate(), user = "keval", secret = secret, access = access)
        return s to id
    }

    private fun join(broker: MemoryBroker, code: String, uid: String, rec: Rec, secret: String = "") =
        JamSession.join(MemoryTransport(broker), code, uid, uid.replaceFirstChar { it.uppercase() }, rec, clock, memberKey = JamIdentity.generate(), user = uid, secret = secret)

    @Test fun openRoomsWorkAsBeforeAndCarryUsernames() {
        val broker = MemoryBroker()
        val (h, _) = host(broker, Rec())
        val a = Rec()
        join(broker, h.code, "alice", a)
        assertEquals("Friday", a.last.name)
        assertEquals(JamAccess.OPEN, a.lobby?.access)
        assertEquals("alice", h.state!!.members.first { it.uid == "alice" }.user)
        assertTrue(h.state!!.members.first { it.uid == "alice" }.pk.isNotBlank())
    }

    @Test fun passwordRoomsNeedTheRightPassword() {
        val broker = MemoryBroker()
        val hr = Rec()
        val (h, _) = host(broker, hr, JamAccess.PASSWORD, "chai123")
        val a = Rec()
        val alice = join(broker, h.code, "alice", a)
        // The code alone shows only the lobby, never the room.
        assertEquals(JamAccess.PASSWORD, a.lobby?.access)
        assertTrue(a.states.isEmpty())
        assertFalse(h.state!!.members.any { it.uid == "alice" })

        assertFalse(alice.unlock("wrong"))
        assertTrue(a.states.isEmpty())
        assertTrue(alice.unlock("chai123"))
        assertEquals("Friday", a.last.name)
        assertTrue(h.state!!.members.any { it.uid == "alice" })
        assertTrue(alice.request(t(1)) == com.keval.music.core.RoomLogic.RequestCheck.OK)
        assertEquals(listOf(t(1)), h.state!!.requests.map { it.track })
    }

    @Test fun inviteOnlyRoomsLetPeopleInByKnockOrByLink() {
        val broker = MemoryBroker()
        val hr = Rec()
        val (h, _) = host(broker, hr, JamAccess.INVITE)
        val a = Rec()
        val alice = join(broker, h.code, "alice", a)
        assertEquals(JamAccess.INVITE, a.lobby?.access)
        assertTrue(a.states.isEmpty())

        alice.knock()
        val k = hr.knocks.single()
        assertEquals("alice", k.uid)
        h.admit(k)
        assertEquals(true, a.admitted)
        assertEquals("Friday", a.last.name)
        assertTrue(h.state!!.members.any { it.uid == "alice" })

        // Someone with an invite link (the secret) comes straight in.
        val b = Rec()
        join(broker, h.code, "bob", b, secret = h.secret)
        assertEquals("Friday", b.last.name)

        // Someone the host says no to stays out.
        val c = Rec()
        val carol = join(broker, h.code, "carol", c)
        carol.knock()
        h.refuse(hr.knocks.last())
        assertEquals(false, c.admitted)
        assertTrue(c.states.isEmpty())
    }

    @Test fun changingWhoCanJoinKeepsEveryoneInsideIn() {
        val broker = MemoryBroker()
        val (h, _) = host(broker, Rec())
        val a = Rec()
        val alice = join(broker, h.code, "alice", a)
        h.setAccess(JamAccess.PASSWORD, "secret word")
        h.enqueue(listOf(t(2)))
        // Alice got the new key sealed for her phone, so she still sees the room.
        assertEquals(listOf(t(2)), a.last.queue.map { it.track })
        assertEquals(h.secret, alice.secret)
        // A newcomer with only the code can't.
        val b = Rec()
        join(broker, h.code, "bob", b)
        assertTrue(b.states.isEmpty())
        assertEquals(JamAccess.PASSWORD, b.lobby?.access)
    }

    @Test fun hostCanHandTheRoomOverAndStayAsAListener() {
        val broker = MemoryBroker()
        val hr = Rec()
        val (h, id) = host(broker, hr)
        val a = Rec(); val b = Rec()
        val alice = join(broker, h.code, "alice", a)
        now += 1000
        join(broker, h.code, "bob", b)
        h.enqueue(listOf(t(1), t(2)))
        h.startNext()
        // The earliest to join is next in line.
        assertEquals("alice", h.nextHost()?.uid)

        assertTrue(h.handOver("bob", leaving = false))
        val (key, st) = assertNotNull(b.takeOver)
        assertEquals(id.code, key.code)
        assertNull(a.takeOver)

        // Bob's phone becomes the host with the same code and everyone in it.
        val br = Rec()
        val bob2 = JamSession.host(
            MemoryTransport(broker), key, "bob", "Bob", st.name, br,
            resume = st.copy(epoch = st.epoch + 1), clock = clock, memberKey = JamIdentity.generate(), keepMembers = true,
        )
        assertEquals(h.code, bob2.code)
        assertEquals("bob", a.last.hostUid)
        assertEquals(t(1), a.last.playback.track)
        assertEquals(listOf(t(2)), a.last.queue.map { it.track })
        // The old host hears it and steps down.
        assertNotNull(hr.demoted)
        alice.request(t(3))
        assertEquals(listOf(t(3)), bob2.state!!.requests.map { it.track })
    }

    @Test fun nextInLineTakesOverWhenTheHostIsGone() {
        val broker = MemoryBroker()
        val ht = MemoryTransport(broker)
        val h = JamSession.host(ht, JamIdentity.generate(), "host", "Keval", "Friday", Rec(), clock = clock, memberKey = JamIdentity.generate(), user = "keval")
        val a = Rec(); val b = Rec()
        val alice = join(broker, h.code, "alice", a)
        now += 1000
        val bob = join(broker, h.code, "bob", b)
        assertEquals(listOf("alice", "bob"), h.state!!.heirs)

        // The host's phone drops off the relay (its last will says it's offline).
        ht.crash()
        // Not yet: a short gap (a tunnel, a network switch) isn't leaving.
        now += JamSession.HOST_GRACE_MS / 2
        alice.tick()
        assertNull(a.takeOver)
        now += JamSession.HOST_GRACE_MS + 1
        alice.tick(); bob.tick()
        assertNotNull(a.takeOver)
        assertNull(b.takeOver)
        // Bob would step in only if Alice didn't (he waits twice as long).
        now += JamSession.HOST_GRACE_MS
        bob.tick()
        assertNotNull(b.takeOver)
    }

    @Test fun aLateGoodbyeFromTheHostsOldConnectionDoesntHandTheRoomOver() {
        val broker = MemoryBroker()
        val hr = Rec()
        val (h, _) = host(broker, hr)
        val a = Rec()
        val alice = join(broker, h.code, "alice", a)
        val seen = mutableListOf<Boolean>()
        join(broker, h.code, "carol", object : Rec() { override fun onHostOnline(online: Boolean) { seen += online } })
        h.enqueue(listOf(t(1), t(2)))
        h.startNext()

        // The relay sends the goodbye of a connection the host already replaced (the phone
        // changed network): the host, still here, says it's online again at once.
        broker.publish(JamCrypto.topicFor(h.code) + "/h", JamCrypto.encrypt(h.code, "0".toByteArray()), true)
        assertEquals(true, seen.last())
        now += JamSession.HOST_GRACE_MS * 3
        h.tick(); alice.tick()
        assertNull(a.takeOver)
        assertNull(hr.demoted)
        assertEquals("host", a.last.hostUid)
    }

    @Test fun hostSaysItsOnlineNowAndThen() {
        val broker = MemoryBroker()
        val (h, _) = host(broker, Rec())
        val hostTopic = JamCrypto.topicFor(h.code) + "/h"
        val before = broker.published.count { it.first == hostTopic }
        now += JamSession.ONLINE_EVERY_MS
        h.tick()
        assertEquals(before + 1, broker.published.count { it.first == hostTopic })
    }

    @Test fun webPlayersCantBeNextInLine() {
        val broker = MemoryBroker()
        val (h, _) = host(broker, Rec())
        JamSession.join(MemoryTransport(broker), h.code, "web", "Web", Rec(), clock)
        assertTrue(h.state!!.heirs.isEmpty())
        assertFalse(h.handOver("web", leaving = true))
    }

    @Test fun recordingsAndGifsGoThroughTheRoom() {
        val broker = MemoryBroker()
        val hr = Rec()
        val (h, _) = host(broker, hr, JamAccess.INVITE)
        val a = Rec()
        val alice = join(broker, h.code, "alice", a, secret = h.secret)
        val clip = ByteArray(5000) { (it % 251).toByte() }
        val id = assertNotNull(alice.sendMedia(clip))
        alice.sendChat("Voice message", JamChat.VOICE, media = id, durMs = 4200)
        val msg = h.state!!.chat.last()
        assertEquals(JamChat.VOICE, msg.kind)
        assertEquals(id, msg.media)
        assertEquals(4200, msg.durMs)
        h.fetchMedia(id)
        assertContentEquals(clip, hr.media[id])

        alice.sendChat("GIF", JamChat.GIF, url = "https://media.tenor.com/abc/tenor.gif")
        assertEquals("https://media.tenor.com/abc/tenor.gif", a.last.chat.last().url)
        // Only https links count as GIFs.
        alice.sendChat("GIF", JamChat.GIF, url = "javascript:alert(1)")
        assertEquals("", a.last.chat.last().url)

        assertNull(alice.sendMedia(ByteArray(JamSession.MAX_MEDIA_BYTES + 1)))

        alice.setVoiceTag(id)
        assertEquals(id, h.state!!.members.first { it.uid == "alice" }.tag)
    }

    @Test fun sealedBoxesOpenOnlyForTheirPhone() {
        val host = JamIdentity.generate(); val me = JamIdentity.generate(); val other = JamIdentity.generate()
        val box = JamCrypto.seal(host, me.publicKeyB64, "hello".toByteArray())!!
        assertEquals("hello", String(JamCrypto.open(me, host.publicKeyB64, box)!!))
        assertNull(JamCrypto.open(other, host.publicKeyB64, box))
    }

    @Test fun everyoneCanChangeTheSongOnlyWhenTheHostAllowsIt() {
        val broker = MemoryBroker()
        val hr = Rec()
        val (h, _) = host(broker, hr)
        val a = Rec()
        val alice = join(broker, h.code, "alice", a)
        // Off by default: the host's phone ignores it.
        alice.askSkip()
        assertTrue(hr.controls.isEmpty())

        h.setOpenControl(true)
        assertTrue(a.last.openControl)
        alice.askSkip()
        assertEquals(JamInbox.SKIP, hr.controls.single().type)
        assertEquals("Alice", hr.controls.single().name)
        // A second tap right away doesn't skip another song.
        alice.askSkip()
        assertEquals(1, hr.controls.size)

        now += JamSession.CONTROL_GAP_MS + 1
        alice.askPlayNow(t(7))
        assertEquals(t(7), hr.controls.last().track)
        // Played for Alice: the room shows she picked it.
        h.playNow(t(7), "Alice", "alice")
        assertEquals("alice", a.last.playback.byUid)
        assertEquals("Alice", a.last.playback.byName)

        h.setOpenControl(false)
        now += JamSession.CONTROL_GAP_MS + 1
        alice.askSkip()
        assertEquals(2, hr.controls.size)
    }

    @Test fun aUsernameThatLoadsLateReachesEveryone() {
        val broker = MemoryBroker()
        val (h, _) = host(broker, Rec())
        val a = Rec()
        val bob = JamSession.join(MemoryTransport(broker), h.code, "bob", "Bob", a, clock, memberKey = JamIdentity.generate(), user = "", secret = "")
        assertEquals("", h.state!!.members.first { it.uid == "bob" }.user)
        bob.setUser("bobby")
        assertEquals("bobby", h.state!!.members.first { it.uid == "bob" }.user)
        h.setUser("keval2")
        assertEquals("keval2", a.last.members.first { it.uid == "host" }.user)
    }
}
