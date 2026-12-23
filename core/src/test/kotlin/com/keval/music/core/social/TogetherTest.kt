package com.keval.music.core.social

import com.keval.music.core.Track
import com.keval.music.core.jam.MemoryBroker
import com.keval.music.core.jam.MemoryTransport
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TogetherTest {
    private fun t(n: Int) = Track("video${n.toString().padStart(6, '0')}", "Song $n", "Artist $n", durationSec = 200)
    private val keval = Mate("keval", "Keval P", "keval")
    private val riya = Mate("riya", "Riya Shah", "riya")
    private val aman = Mate("aman", "Aman Verma", "aman")

    private fun road(editors: String = Together.EVERYONE) =
        Together.create("road", " Road Trip ", keval, listOf(riya, aman, riya), listOf(t(1), t(2), t(1)), editors, "k", now = 1_000)

    private fun Together.by(uid: String, op: TogetherOp, now: Long = 2_000) = TogetherOps.apply(this, op, uid, now)

    @Test fun aNewPlaylistHasYouInItAndFriendsWaiting() {
        val p = road()
        assertEquals("Road Trip", p.name)
        assertEquals(listOf("keval", "riya", "aman"), p.members)
        assertEquals(listOf("keval"), p.joined)
        assertEquals(listOf("riya", "aman"), p.waiting)
        assertEquals(listOf(t(1), t(2)), p.tracks)
        assertTrue(p.songs.all { it.by == "keval" })
        assertTrue(p.canEdit("keval") && p.canInvite("keval"))
        assertTrue(p.isInvited("riya") && !p.canEdit("riya") && !p.canInvite("riya"))
        assertEquals(1, p.version)
    }

    @Test fun onlyPeopleWhoJoinedAddSongsAndOnlyOnce() {
        val p = road()
        assertNull(p.by("riya", TogetherOp.Add(listOf(t(3)))), "invited but not joined yet")
        assertNull(p.by("stranger", TogetherOp.Join(Mate("stranger", "X"))), "not invited")
        val joined = assertNotNull(p.by("riya", TogetherOp.Join(riya.copy(photo = "p.jpg"))))
        assertEquals("p.jpg", joined.mate("riya").photo)
        val added = assertNotNull(joined.by("riya", TogetherOp.Add(listOf(t(2), t(3), t(4), t(3))), now = 5_000))
        assertEquals(listOf(t(1), t(2), t(3), t(4)), added.tracks)
        assertEquals(listOf("riya", "riya"), added.songs.drop(2).map { it.by })
        assertEquals(listOf(5_000L, 5_001L), added.songs.drop(2).map { it.at })
        assertEquals(joined.version + 1, added.version)
        assertNull(added.by("riya", TogetherOp.Add(listOf(t(1)))), "already in it: nothing changes")
    }

    @Test fun onlyMeModeLetsOnlyTheOwnerEdit() {
        val p = assertNotNull(road(Together.OWNER).by("riya", TogetherOp.Join(riya)))
        assertNull(p.by("riya", TogetherOp.Add(listOf(t(9)))))
        assertNull(p.by("riya", TogetherOp.Remove(t(1).videoId)))
        assertNotNull(p.by("keval", TogetherOp.Add(listOf(t(9)))))
        val open = assertNotNull(p.by("keval", TogetherOp.Editors(Together.EVERYONE)))
        assertNotNull(open.by("riya", TogetherOp.Add(listOf(t(9)))))
        assertNull(p.by("riya", TogetherOp.Editors(Together.EVERYONE)), "only the owner changes who can edit")
        assertNull(p.by("riya", TogetherOp.Rename("Mine now")))
    }

    @Test fun movesLandRightEvenAfterSomeoneElseChangedTheList() {
        val p = assertNotNull(road().by("keval", TogetherOp.Add(listOf(t(3), t(4)))))
        val ids = p.tracks.map { it.videoId }
        // Keval drags song 4 to the top...
        val move = assertNotNull(TogetherOps.moveFor(ids, from = 3, to = 0))
        assertEquals(TogetherOp.Move(t(4).videoId, t(1).videoId), move)
        // ...while Riya (joined) adds a song and removes song 2 at the same moment.
        val other = assertNotNull(assertNotNull(p.by("riya", TogetherOp.Join(riya))).by("riya", TogetherOp.Add(listOf(t(7)))))
        val theirs = assertNotNull(other.by("riya", TogetherOp.Remove(t(2).videoId)))
        // Keval's save is done again on top of theirs: both changes stay.
        val merged = TogetherOps.applyAll(theirs, listOf(move), "keval", 3_000)
        assertEquals(listOf(t(4), t(1), t(3), t(7)), merged.tracks)
        assertNull(TogetherOps.moveFor(ids, 1, 1))
        // Moving to the end.
        assertEquals(TogetherOp.Move(t(1).videoId, null), TogetherOps.moveFor(ids, 0, 3))
    }

    @Test fun peopleComeAndGoByTheRules() {
        val p = assertNotNull(road().by("riya", TogetherOp.Join(riya)))
        assertNull(p.by("riya", TogetherOp.Drop("aman")), "only the owner takes others out")
        assertNull(p.by("riya", TogetherOp.Drop("keval")), "the owner can't be taken out")
        assertNull(p.by("riya", TogetherOp.Invite(listOf(Mate("neha", "Neha")))), "only the owner invites")
        val left = assertNotNull(p.by("riya", TogetherOp.Drop("riya")))
        assertEquals(listOf("keval", "aman"), left.members)
        assertEquals(listOf("keval"), left.joined)
        assertEquals("Riya Shah", left.mate("riya").name, "names stay for the songs they added")
        val cancelled = assertNotNull(left.by("keval", TogetherOp.Drop("aman")))
        assertEquals(listOf("keval"), cancelled.members)
        val many = (1..40).map { Mate("f$it", "Friend $it") }
        val full = assertNotNull(cancelled.by("keval", TogetherOp.Invite(many)))
        assertEquals(Together.MAX_PEOPLE, full.members.size)
        assertNull(full.by("keval", TogetherOp.Invite(listOf(Mate("late", "Late")))))
    }

    @Test fun theActivityLineAndNewSongs() {
        var p = assertNotNull(road().by("riya", TogetherOp.Join(riya)))
        p = assertNotNull(p.by("riya", TogetherOp.Add(listOf(t(3))), now = 10 * 60_000))
        p = assertNotNull(p.by("riya", TogetherOp.Add(listOf(t(4), t(5))), now = 40 * 60_000))
        val a = assertNotNull(p.latest())
        assertEquals("riya", a.by)
        assertEquals(3, a.count)
        assertEquals(listOf("Song 4", "Song 5", "Song 3").toSet(), a.titles.toSet())
        assertEquals(3, p.newSince(seenAt = 5_000, me = "keval").size)
        assertEquals(0, p.newSince(seenAt = 5_000, me = "riya").size, "your own songs are never new to you")
        assertEquals(mapOf("keval" to 2, "riya" to 3), p.countsBy())
        assertNull(Together.create("e", "Empty", keval, emptyList(), emptyList(), Together.EVERYONE, "k", 0).latest())
    }

    @Test fun songsPackSmall() {
        val songs = (1..Together.MAX_SONGS).map { SharedSong(t(it), if (it % 2 == 0) "riya" else "keval", 1_000L + it) }
        val packed = TogetherCodec.packSongs(songs)
        assertEquals(songs, TogetherCodec.unpackSongs(packed))
        assertTrue(packed.length < 200_000, "a full list stays far under the server's limit: ${packed.length}")
        assertEquals(emptyList(), TogetherCodec.unpackSongs("not base64 at all"))
    }

    private class Rec : SocialLink.Events {
        val invites = mutableListOf<TogetherInvite>()
        val pings = mutableListOf<TogetherPing>()
        override fun onTogetherInvite(invite: TogetherInvite) { invites += invite }
        override fun onTogetherPing(ping: TogetherPing) { pings += ping }
    }

    @Test fun invitesAndChangesTravelLockedOverTheRelay() {
        val now = 1_000_000L
        val broker = MemoryBroker()
        val kevalKey = SocialCrypto.newKey()
        val riyaKey = SocialCrypto.newKey()
        val k = Rec(); val r = Rec()
        val kevalLink = SocialLink(MemoryTransport(broker), "keval", kevalKey, k) { now }
        val riyaLink = SocialLink(MemoryTransport(broker), "riya", riyaKey, r) { now }
        kevalLink.start(Presence(online = true))
        // The invite waits for Riya even though she connects later.
        kevalLink.inviteTogether("riya", riyaKey, TogetherInvite("road", "Road Trip", "keval", "Keval", songs = 2, people = 3))
        riyaLink.start(Presence(online = true))
        assertEquals(listOf("Road Trip"), r.invites.map { it.name })
        riyaLink.clearTogetherInvite()
        // Only the people with the playlist's key can read its changes.
        val listKey = SocialCrypto.newKey()
        riyaLink.followTogether("road", listKey)
        kevalLink.followTogether("road", listKey)
        kevalLink.pingTogether(listKey, TogetherPing("road", 5, "keval", "Keval added Kesariya"))
        assertEquals(listOf(5L), r.pings.map { it.version })
        assertEquals("Keval added Kesariya", r.pings.single().text)
        val snoop = Rec()
        val stranger = SocialLink(MemoryTransport(broker), "x", SocialCrypto.newKey(), snoop) { now }
        stranger.start(Presence(online = true))
        stranger.followTogether("road", SocialCrypto.newKey())
        kevalLink.pingTogether(listKey, TogetherPing("road", 6, "keval"))
        assertTrue(snoop.pings.isEmpty())
        assertEquals(listOf(5L, 6L), r.pings.map { it.version })
        riyaLink.unfollowTogether("road")
        kevalLink.pingTogether(listKey, TogetherPing("road", 7, "keval"))
        assertFalse(r.pings.any { it.version == 7L })
    }
}
