package com.keval.music.core.vids

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class UpNextTest {
    private fun v(id: String, live: Boolean = false, short: Boolean = false) = Video(id, id, live = live, short = short)
    private fun UpNext.ids() = items.map { it.id }

    @Test fun aListPlaysThroughAndThenSuggestions() {
        val list = listOf(v("a"), v("b"), v("c"))
        var u = UpNext().open(v("b"), list, "liked")
        assertEquals(listOf("a", "b", "c"), u.ids())
        assertEquals(1, u.index)
        assertEquals("a", u.previous()?.id)
        assertEquals("c", u.next()?.id)
        u = u.open(u.next()!!).suggest(listOf(v("live", live = true), v("short", short = true), v("a"), v("s1"), v("s2")), v("s2"))
        assertEquals("liked", u.from, "still the same list")
        assertEquals("s2", u.next()?.id, "YouTube's own next one first")
        assertEquals(listOf("a", "b", "c", "s2", "live", "short", "s1"), u.ids(), "then the others in YouTube's order, without repeats")
        u = u.open(v("s2"))
        assertEquals("", u.from)
        assertEquals("c", u.previous()?.id)
    }

    @Test fun youTubesPickIsFollowedWhateverItIs() {
        val side = listOf(v("x"), v("y"))
        assertEquals("live", UpNext().open(v("a")).suggest(side, v("live", live = true)).next()?.id, "a live stream")
        assertEquals("sh", UpNext().open(v("a")).suggest(side, v("sh", short = true)).next()?.id, "a Short")
        assertEquals("p", UpNext().open(v("a")).suggest(side, v("p")).next()?.id, "one that isn't in the list beside the video")
        var u = UpNext().open(v("b")).open(v("a")).suggest(side, v("b"))
        assertEquals("b", u.next()?.id, "one you just came from")
        assertEquals("b", u.items[u.index + 1].id)
        u = UpNext().open(v("a")).suggest(listOf(v("l", live = true), v("s", short = true), v("x")), null)
        assertEquals("x", u.next()?.id, "without a pick, no live streams or Shorts")
    }

    @Test fun aMixGoesOnAsYouWatch() {
        var u = UpNext().open(v("a")).inMix(listOf(v("a"), v("b"), v("c")), "Mix - A", "RDa").suggest(listOf(v("x")), v("x"))
        assertEquals(listOf("b", "c"), u.left.map { it.id }); assertEquals(1, u.place); assertEquals("b", u.next()?.id)
        u = u.open(u.next()!!)
        assertEquals("Mix - A", u.title); assertEquals("RDa", u.mix)
        u = u.inMix(listOf(v("c"), v("d")), "Mix - A", "RDa")
        assertEquals(listOf("a", "b", "c", "d"), u.queue.map { it.id }); assertEquals(2, u.place)
        u = u.open(v("other"))
        assertEquals("", u.title); assertEquals("", u.mix); assertEquals(0, u.place)
    }

    @Test fun backAndForwardWithoutAList() {
        var u = UpNext().open(v("a")).suggest(listOf(v("b"), v("x")))
        assertNull(u.previous())
        u = u.open(u.next()!!).suggest(listOf(v("c")))
        u = u.open(u.next()!!).suggest(listOf(v("d")))
        assertEquals(listOf("a", "b", "c", "d"), u.ids())
        assertEquals(2, u.index)
        u = u.open(u.previous()!!)
        assertEquals("b", u.current?.id)
        assertEquals("a", u.previous()?.id, "going back again goes further back")
        assertEquals(u.items.size, u.items.distinctBy { it.id }.size)
    }

    @Test fun longListsShowTheirPartAroundWhatPlays() {
        val list = (0 until 500).map { v("n$it") }
        val u = UpNext().open(list[300], list, "history")
        assertEquals(80, u.items.size)
        assertEquals("n300", u.items[u.index].id)
        assertEquals("n301", u.next()?.id)
        assertEquals("n299", u.previous()?.id)
    }

    @Test fun addingAndFillingIn() {
        val u = UpNext().open(v("a")).fill(Video("a", "Full title")).add(listOf(v("b"), v("a")))
        assertEquals("Full title", u.items[0].title)
        assertEquals(listOf("a", "b"), u.ids())
        assertEquals(0, UpNext().items.size)
        assertEquals(-1, UpNext().index)
    }

    @Test fun aWrongClockIsNamed() {
        val e = javax.net.ssl.SSLHandshakeException("Chain validation failed").apply { initCause(java.security.cert.CertificateNotYetValidException("x")) }
        assertEquals("Check the date and time on this device.", VidsText.reason(e))
    }
}
