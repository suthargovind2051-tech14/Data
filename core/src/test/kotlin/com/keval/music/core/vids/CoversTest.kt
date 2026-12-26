package com.keval.music.core.vids

import kotlin.test.Test
import kotlin.test.assertEquals

class CoversTest {
    private val tiny = "https://lh3.googleusercontent.com/abc=w60-h60-l90-rj"

    @Test fun tinyCoversAreAskedForLarger() {
        val v = Video("dQw4w9WgXcQ", "Song", thumb = tiny)
        assertEquals("https://lh3.googleusercontent.com/abc=w544-h544-l90-rj", v.image)
        assertEquals("https://lh3.googleusercontent.com/abc=w1200-h1200-l90-rj", v.largeImage)
        assertEquals("https://lh3.googleusercontent.com/abc=w720-h720", v.copy(thumb = "https://lh3.googleusercontent.com/abc=w720-h720").image)
    }

    @Test fun otherPicturesStay() {
        listOf("https://i.ytimg.com/vi/dQw4w9WgXcQ/hq720.jpg?sqp=x", "https://yt3.ggpht.com/abc=s88-c-k", "https://lh3.googleusercontent.com/abc=w320-h180", "https://example.com/a=w60-h60").forEach { assertEquals(it, Video("dQw4w9WgXcQ", "", thumb = it).image) }
        assertEquals("https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg", Video("dQw4w9WgXcQ", "").image)
        assertEquals("https://i.ytimg.com/vi/dQw4w9WgXcQ/maxresdefault.jpg", Video("dQw4w9WgXcQ", "").largeImage)
    }
}
