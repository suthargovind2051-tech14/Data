package com.keval.music.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LiveMixTest {
    private val now = 1_800_000_000_000L
    private fun t(id: String, title: String, artist: String, sec: Long = 240) = Track(id.padEnd(11, '0').take(11), title, artist, sec)

    @Test fun followsTheSessionAndDropsSkippedSingers() {
        val romantic = t("a", "Tum Hi Ho Romantic", "Arijit Singh")
        val party = t("b", "Party All Night", "Yo Yo Honey Singh")
        val session = listOf(
            SessionSignal(romantic, now - 10 * 60_000, SessionSignal.Kind.FINISHED),
            SessionSignal(party, now - 5 * 60_000, SessionSignal.Kind.SKIPPED),
        )
        val pool = listOf(
            t("c", "Dance Party Mix", "Yo Yo Honey Singh"),
            t("d", "Pyaar Hua Romantic Song", "Shreya Ghoshal"),
            t("e", "Random Talk Show", "Some Channel", 1200),
        )
        val picks = LiveMix.rank(session, null, emptyMap(), pool, emptyMap(), emptySet(), now)
        assertEquals("d", picks.first().track.videoId.take(1))
        // Long talk shows aren't songs; the skipped singer sinks to the bottom.
        assertTrue(picks.none { it.track.videoId.startsWith("e") })
        assertEquals("c", picks.last().track.videoId.take(1))
    }

    @Test fun currentSongsRadioLeadsAndExplainsWhy() {
        val current = t("cur", "Kesariya", "Arijit Singh")
        val radio = listOf(t("r1", "Apna Bana Le", "Arijit Singh"), t("r2", "Heeriye", "Jasleen Royal"))
        val picks = LiveMix.rank(emptyList(), current, mapOf(current.videoId to radio), listOf(t("p1", "Something Else", "Other")), emptyMap(), emptySet(), now)
        assertEquals(radio[0].videoId, picks[0].track.videoId)
        assertEquals("Because you're playing Kesariya", picks[0].reason)
        // The song itself and anything excluded never come back.
        val again = LiveMix.rank(emptyList(), current, mapOf(current.videoId to radio + current), emptyList(), emptyMap(), setOf(radio[0].videoId), now)
        assertTrue(again.none { it.track.videoId == current.videoId || it.track.videoId == radio[0].videoId })
    }

    @Test fun spreadsSingers() {
        val current = t("cur", "Kesariya", "Arijit Singh")
        val radio = (1..6).map { t("x$it", "Song $it", "Arijit Singh") } + t("y1", "Other Song", "Shreya Ghoshal")
        val picks = LiveMix.rank(emptyList(), current, mapOf(current.videoId to radio), emptyList(), emptyMap(), emptySet(), now, limit = 4)
        assertTrue(picks.take(4).any { it.track.artist == "Shreya Ghoshal" })
    }

    @Test fun sessionUpgradesAndRepeats() {
        val song = t("a", "Kesariya", "Arijit Singh")
        var s = LiveMix.add(emptyList(), SessionSignal(song, now, SessionSignal.Kind.PLAYING))
        s = LiveMix.add(s, SessionSignal(song, now + 60_000, SessionSignal.Kind.FINISHED))
        assertEquals(listOf(SessionSignal.Kind.FINISHED), s.map { it.kind })
        s = LiveMix.add(s, SessionSignal(song, now + 30 * 60_000, SessionSignal.Kind.FINISHED))
        assertEquals(SessionSignal.Kind.REPEATED, s.last().kind)
        // Old signals fall out after six hours.
        s = LiveMix.add(s, SessionSignal(t("b", "Other", "X"), now + 7 * 3_600_000, SessionSignal.Kind.PLAYING))
        assertEquals(1, s.size)
    }
}
