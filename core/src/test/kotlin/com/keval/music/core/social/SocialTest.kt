package com.keval.music.core.social

import com.keval.music.core.LibraryData
import com.keval.music.core.Playlist
import com.keval.music.core.Track
import com.keval.music.core.TrackStat
import com.keval.music.core.jam.MemoryBroker
import com.keval.music.core.jam.MemoryTransport
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SocialTest {
    private fun t(n: Int) = Track("video${n.toString().padStart(6, '0')}", "Song $n", "Artist $n")

    @Test fun usernamesAreCheckedAndSuggested() {
        assertEquals("riya.patel", Usernames.normalize("  @Riya.Patel "))
        assertNull(Usernames.problem("riya_99"))
        assertEquals("At least 3 letters", Usernames.problem("ri"))
        assertEquals("Only letters, numbers, . and _", Usernames.problem("riya patel"))
        assertEquals("Can't start or end with a dot", Usernames.problem(".riya"))
        assertEquals("No two dots in a row", Usernames.problem("riya..p"))
        assertEquals("Add a letter or two", Usernames.problem("12345"))
        val s = Usernames.suggestions("Riya Patel", "riya.p1998@example.com")
        assertEquals("riya.patel", s.first())
        assertTrue("riyapatel" in s && "riya.p1998" in s)
        assertTrue(s.all { Usernames.problem(it) == null })
    }

    @Test fun profileShowsOnlyWhatsShared() {
        val lib = LibraryData(
            playlists = listOf(Playlist("a", "Gym", listOf(t(1)), shared = true), Playlist("b", "Private", listOf(t(2)))),
            history = (1..30).map { t(it) },
            stats = mapOf(t(5).videoId to TrackStat(t(5), plays = 9), t(6).videoId to TrackStat(t(6), plays = 3)),
        )
        val all = ProfileData.from(lib, shareListening = true, playlists = Sharing.PLAYLISTS_ALL)
        assertEquals(20, all.recent.size)
        assertEquals(listOf(t(5), t(6)), all.top)
        assertEquals(listOf("Gym", "Private"), all.playlists.map { it.name })
        assertEquals(listOf("Gym"), ProfileData.from(lib, true, Sharing.PLAYLISTS_CHOSEN).playlists.map { it.name })
        val hidden = ProfileData.from(lib, shareListening = false, playlists = Sharing.PLAYLISTS_NONE)
        assertTrue(hidden.recent.isEmpty() && hidden.top.isEmpty() && hidden.playlists.isEmpty())
    }

    private class Rec : SocialLink.Events {
        val presence = mutableMapOf<String, Presence>()
        val invites = mutableListOf<FriendInvite>()
        override fun onPresence(uid: String, presence: Presence) { this.presence[uid] = presence }
        override fun onInvite(invite: FriendInvite) { invites += invite }
    }

    @Test fun friendsSeeEachOtherLiveAndInvitesArrive() {
        var now = 1_000_000L
        val broker = MemoryBroker()
        val aKey = SocialCrypto.newKey()
        val bKey = SocialCrypto.newKey()
        val a = Rec(); val b = Rec()
        val riya = SocialLink(MemoryTransport(broker), "riya", aKey, a) { now }
        val sam = SocialLink(MemoryTransport(broker), "sam", bKey, b) { now }
        riya.start(Presence(online = true, song = t(1)))
        sam.start(Presence(online = true))
        riya.watch("sam", bKey)
        sam.watch("riya", aKey)
        assertEquals(t(1), b.presence.getValue("riya").song)
        assertTrue(b.presence.getValue("riya").isOnline(now))
        assertTrue(a.presence.getValue("sam").isOnline(now))

        // Song changes show up straight away.
        riya.setPresence(Presence(online = true, song = t(2), roomCode = "ABCD2345", roomName = "Garba"))
        assertEquals("ABCD2345", b.presence.getValue("riya").roomCode)

        // An invite waits on the friend's topic.
        riya.invite("sam", bKey, FriendInvite("riya", "Riya", "riya", "ABCD2345", "Garba"))
        assertEquals("ABCD2345", b.invites.single().roomCode)

        // Someone who isn't a friend (no key) sees nothing; a stranger's invite is ignored.
        val c = Rec()
        val eve = SocialLink(MemoryTransport(broker), "eve", SocialCrypto.newKey(), c) { now }
        eve.start(Presence(online = true))
        eve.watch("riya", SocialCrypto.newKey())
        assertTrue(c.presence.isEmpty())
        eve.invite("sam", bKey, FriendInvite("eve", "Eve", "", "ZZZZ2345"))
        assertEquals(1, b.invites.size)

        // Going away: offline for friends; an old "online" counts as offline after a while.
        riya.stop()
        assertFalse(b.presence.getValue("riya").isOnline(now))
        assertFalse(Presence(online = true, at = now).isOnline(now + Presence.STALE_MS + 1))
    }

    @Test fun anInviteLeftWhileAwayShowsOnceTheFriendIsKnown() {
        val broker = MemoryBroker()
        val samKey = SocialCrypto.newKey(); val riyaKey = SocialCrypto.newKey()
        val riya = SocialLink(MemoryTransport(broker), "riya", riyaKey, Rec())
        riya.start(Presence(online = true))
        riya.invite("sam", samKey, FriendInvite("riya", "Riya", "riya", "ABCD2345", "Garba"))
        val b = Rec()
        val sam = SocialLink(MemoryTransport(broker), "sam", samKey, b)
        sam.start(Presence(online = true))
        assertTrue(b.invites.isEmpty())
        sam.watch("riya", riyaKey)
        assertEquals("ABCD2345", b.invites.single().roomCode)
    }
}
