package com.keval.music.core.vids

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OutboxTest {
    private val file = File.createTempFile("outbox", ".json").also { it.delete() }
    private var now = 1_000_000_000L
    private fun box() = Outbox(file) { now }
    private fun Outbox.watch(id: String): Long { now += 1000; return opened(id, "T $id", 600, 0.0).also { part(it, 0.0, 10.0) } }
    private fun Outbox.tell(key: Long) { startTold(key); data.seen.first { it.key == key }.parts.forEach { partTold(key, it) } }

    @Test fun stretchesJoinAndWhatGrowsMeanwhileStays() {
        val b = box(); val k = b.watch("a")
        val p = b.data.seen[0].parts[0]
        b.part(k, 10.0, 20.0)
        b.partTold(k, p)
        assertEquals(listOf(SeenPart(10.0, 20.0)), b.data.seen[0].parts)
        b.part(k, 100.0, 110.0)
        assertEquals(2, b.data.seen[0].parts.size)
    }

    @Test fun survivesAnotherStart() {
        val b = box(); b.watch("a"); b.changed(Change.RATING, "x", Change.LIKE); b.changed(Change.RATING, "x", Change.NONE); b.settle()
        val c = box()
        assertTrue(c.waiting)
        assertEquals("a", c.data.seen.single().id)
        assertEquals(Change.NONE, c.data.changes.single().value, "only the newest counts")
        file.writeText("not json")
        assertFalse(box().waiting, "a damaged file starts afresh")
    }

    @Test fun arrivedOrNot() {
        val b = box(); val a = b.watch("a"); b.tell(a)
        now += 1000
        b.listed(listOf("x"), false, now)
        assertEquals(Reached.SENT, b.data.seen[0].state, "YouTube gets a little time")
        now += Outbox.PATIENCE_MS + 1
        b.listed((1..80).map { "x$it" } + "a", false, now)
        assertEquals(Reached.PAGE, b.data.seen[0].state, "an old viewing far down proves nothing")
        b.pageDone(a); now += Outbox.PATIENCE_MS + 1
        b.listed(listOf("x"), false, now)
        assertEquals(Reached.MISSED, b.data.seen[0].state)
        assertEquals("1 video sent, but YouTube's history doesn't show it", Outbox.line(b.data))
        now += 1000; b.listed(listOf("x", "a"), false, now)
        assertEquals(Reached.LISTED, b.data.seen[0].state, "late is fine too")
    }

    @Test fun keepsWhatWaitsAndForgetsOldNews() {
        val b = box()
        repeat(60) { b.tell(b.watch("d$it")) }
        val w = b.watch("w")
        assertEquals(41, b.data.seen.size)
        assertEquals(w, b.data.seen.last().key)
        now += 31 * 86_400_000L
        b.changed(Change.SUB, "c", Change.ON)
        assertFalse(b.data.seen.any { it.id == "w" }, "a month is long enough")
    }

    @Test fun changesCountUntilYouTubesListsKnowThem() {
        val b = box(); b.changed(Change.LATER, "v", Change.ON)
        val asked = now
        now += 10; b.changeDone(b.nextChange()!!)
        assertEquals(mapOf("v" to Change.ON), b.pending(Change.LATER, asked), "a list asked for before it was taken")
        assertEquals(emptyMap(), b.pending(Change.LATER, now + 1))
        assertFalse(b.waiting)
    }

    @Test fun whereYouStopped() {
        val v = Video("a", "A", durationSec = 1000, watched = 40)
        assertEquals(402_000, WatchHistory.position(v, 402_000), "ours is the exact one")
        assertEquals(400_000, WatchHistory.position(v, 100_000))
        assertEquals(400_000, WatchHistory.position(v, 0))
        assertEquals(7, WatchHistory.position(v.copy(watched = -1), 7))
        val here = listOf(Watched(v.copy(watched = -1), 100_000, at = 50))
        assertEquals(400_000, WatchHistory.merge(here, listOf(v), since = 100)[0].positionMs)
        assertEquals(100_000, WatchHistory.merge(here, listOf(v), since = 100, unsent = setOf("a"))[0].positionMs)
        assertEquals(100_000, WatchHistory.merge(here, listOf(v), since = 10)[0].positionMs, "watched here after the last sync")
    }
}
