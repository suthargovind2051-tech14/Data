package com.keval.music.core.vids

import kotlin.test.Test
import kotlin.test.assertEquals

class LinkTimeTest {
    @Test fun reads() {
        assertEquals(211, LinkTime.of("https://youtu.be/abcdefghijk?t=211"))
        assertEquals(211, LinkTime.of("https://youtu.be/abcdefghijk?si=x1&t=211s"))
        assertEquals(211, LinkTime.of("https://www.youtube.com/watch?v=abcdefghijk&t=3m31s"))
        assertEquals(3_723, LinkTime.of("https://m.youtube.com/watch?v=abcdefghijk#t=1h2m3s"))
        assertEquals(9, LinkTime.of("https://www.youtube.com/embed/abcdefghijk?start=9"))
        listOf("https://youtu.be/abcdefghijk", "https://youtu.be/abcdefghijk?t=0", "https://youtu.be/abcdefghijk?t=", "https://www.youtube.com/watch?v=t=123456789", "https://youtu.be/x?t=999999999999999999999").forEach { assertEquals(null, LinkTime.of(it), it) }
    }

    @Test fun writes() {
        assertEquals("https://youtu.be/abcdefghijk?t=211", LinkTime.link("abcdefghijk", 211))
        assertEquals("https://youtu.be/abcdefghijk", LinkTime.link("abcdefghijk"))
        assertEquals(211, LinkTime.of(LinkTime.link("abcdefghijk", 211)))
    }
}
