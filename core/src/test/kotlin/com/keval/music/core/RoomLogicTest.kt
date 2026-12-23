package com.keval.music.core

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RoomLogicTest {
    @Test fun codesAreReadableAndNormalize() {
        val code = RoomLogic.newCode(Random(3))
        assertEquals(8, code.length)
        assertFalse(code.any { it in "01OIL" })
        assertEquals(code, RoomLogic.normalizeCode(" ${code.lowercase()} "))
        assertEquals(code, RoomLogic.normalizeCode(RoomLogic.inviteLink(code)))
        assertEquals(code, RoomLogic.normalizeCode("Join me! https://vibe-music-web.netlify.app/r/$code?from=share"))
        assertEquals(code, RoomLogic.normalizeCode("vibemusic://room/$code"))
        assertNull(RoomLogic.normalizeCode("ABC"))
        assertNull(RoomLogic.normalizeCode("ABCDEFG0"))
        assertEquals(code, RoomLogic.normalizeCode(RoomLogic.pretty(code)))
        assertEquals(9, RoomLogic.pretty(code).length)
    }

    @Test fun requestsMustBeUnique() {
        fun check(id: String) = RoomLogic.checkRequest(id, "playing", setOf("queued"), setOf("asked"))
        assertEquals(RoomLogic.RequestCheck.NOW_PLAYING, check("playing"))
        assertEquals(RoomLogic.RequestCheck.ALREADY_QUEUED, check("queued"))
        assertEquals(RoomLogic.RequestCheck.ALREADY_REQUESTED, check("asked"))
        assertEquals(RoomLogic.RequestCheck.OK, check("fresh"))
        assertEquals(RoomLogic.RequestCheck.NOT_A_MEMBER, RoomLogic.checkRequest("fresh", null, emptySet(), emptySet(), isMember = false))
    }

    @Test fun syncProjectsHostPosition() {
        val playing = RoomPlayback("v", positionMs = 10_000, playing = true, updatedAtMs = 1_000)
        assertEquals(15_000, PlaybackSync.expectedPositionMs(playing, serverNowMs = 6_000))
        assertEquals(12_000, PlaybackSync.expectedPositionMs(playing, serverNowMs = 6_000, durationMs = 12_000))
        val paused = playing.copy(playing = false)
        assertEquals(10_000, PlaybackSync.expectedPositionMs(paused, serverNowMs = 60_000))
        assertTrue(PlaybackSync.needsSeek(10_000, 13_000))
        assertFalse(PlaybackSync.needsSeek(10_000, 11_000))
    }

    @Test fun queueOrdering() {
        assertEquals(4.0, QueueOrder.appendAfter(listOf(1.0, 3.0)))
        assertEquals(0.0, QueueOrder.prependBefore(listOf(1.0, 3.0)))
        assertEquals(1.0, QueueOrder.appendAfter(emptyList()))
        val shuffled = QueueOrder.shuffled(listOf("a", "b", "c"), Random(2))
        assertEquals(setOf(1.0, 2.0, 3.0), shuffled.values.toSet())
    }

    @Test fun inviteAndProfileLinks() {
        val link = RoomLogic.inviteLink("ABCD2345", "in0f3a9c")
        kotlin.test.assertEquals("ABCD2345", RoomLogic.normalizeCode(link))
        kotlin.test.assertEquals("in0f3a9c", RoomLogic.secretFromLink(link))
        kotlin.test.assertEquals("", RoomLogic.secretFromLink(RoomLogic.inviteLink("ABCD2345")))
        kotlin.test.assertEquals("keval_music", RoomLogic.usernameFromLink(RoomLogic.profileLink("keval_music")))
        kotlin.test.assertEquals("priya", RoomLogic.usernameFromLink("vibemusic://add/Priya"))
        kotlin.test.assertEquals(null, RoomLogic.usernameFromLink("https://example.com/r/ABCD2345"))
    }
}
