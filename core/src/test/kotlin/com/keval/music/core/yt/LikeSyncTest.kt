package com.keval.music.core.yt

import com.keval.music.core.Track
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LikeSyncTest {
    private fun t(id: String) = Track(id.padEnd(11, 'x'), "Song $id")
    private fun ids(list: List<Track>) = list.map { it.videoId.trimEnd('x') }

    @Test fun firstSyncJoinsBothSidesAndTakesNothingAway() {
        val r = LikeSync.merge(local = listOf(t("a"), t("b")), remote = listOf(t("b"), t("c")), base = null)
        assertEquals(listOf("a", "b", "c"), ids(r.liked))
        assertEquals(listOf("a"), ids(r.toLike))
        assertTrue(r.toUnlike.isEmpty())
        assertEquals(setOf("a", "b", "c").map { it.padEnd(11, 'x') }.toSet(), r.base)
    }

    @Test fun laterSyncsTellAddsFromRemovalsOnEachSide() {
        val base = setOf("a", "b", "c", "d").map { it.padEnd(11, 'x') }.toSet()
        // Here: a, b, e (c unliked here, e liked here). YouTube: a, c, f (b unliked there, f liked there); d gone from both.
        val r = LikeSync.merge(local = listOf(t("e"), t("a"), t("b")), remote = listOf(t("f"), t("a"), t("c")), base = base)
        assertEquals(listOf("f", "e", "a"), ids(r.liked), "f comes in on top, b goes")
        assertEquals(listOf("e"), ids(r.toLike))
        assertEquals(listOf("c".padEnd(11, 'x')), r.toUnlike)
        assertEquals(setOf("f", "a", "e").map { it.padEnd(11, 'x') }.toSet(), r.base)
    }

    @Test fun aShortReadNeverTakesSongsAway() {
        val base = setOf("a", "b").map { it.padEnd(11, 'x') }.toSet()
        val r = LikeSync.merge(local = listOf(t("a"), t("b")), remote = listOf(t("a")), base = base, remoteComplete = false)
        assertEquals(listOf("a", "b"), ids(r.liked), "b may just be further down YouTube's list")
        assertTrue(r.toLike.isEmpty())
        assertTrue("b".padEnd(11, 'x') in r.base)
    }

    @Test fun songsFromOtherCatalogsStayHere() {
        val audius = Track("au_D7KyD", "Free song", source = Track.SOURCE_AUDIUS)
        val r = LikeSync.merge(local = listOf(audius), remote = emptyList(), base = emptySet())
        assertEquals(listOf(audius), r.liked)
        assertTrue(r.toLike.isEmpty(), "only YouTube songs can be liked on YouTube")
    }
}
