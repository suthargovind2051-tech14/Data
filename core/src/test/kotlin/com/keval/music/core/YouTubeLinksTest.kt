package com.keval.music.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class YouTubeLinksTest {
    private val id = "dQw4w9WgXcQ"

    @Test fun parsesAllCommonLinkShapes() {
        listOf(
            "https://www.youtube.com/watch?v=$id",
            "https://youtube.com/watch?v=$id&t=42s",
            "https://m.youtube.com/watch?feature=share&v=$id",
            "https://youtu.be/$id",
            "https://youtu.be/$id?si=abcDEF123",
            "https://music.youtube.com/watch?v=$id&list=RDAMVM$id",
            "https://www.youtube.com/shorts/$id",
            "https://www.youtube.com/embed/$id",
            "https://www.youtube.com/live/$id?feature=share",
            "youtube.com/watch?v=$id",
        ).forEach { assertEquals(id, YouTubeLinks.videoId(it), it) }
    }

    @Test fun parsesPlaylists() {
        val p = YouTubeLinks.parse("https://www.youtube.com/playlist?list=PLFgquLnL59alCl_2TQvOiD5Vgm1hCaGSI")!!
        assertNull(p.videoId)
        assertEquals("PLFgquLnL59alCl_2TQvOiD5Vgm1hCaGSI", p.playlistId)
    }

    @Test fun rejectsNonYouTube() {
        assertNull(YouTubeLinks.parse("https://vimeo.com/123456"))
        assertNull(YouTubeLinks.parse("https://www.youtube.com/watch?v=short"))
        assertNull(YouTubeLinks.parse("not a link at all"))
        assertNull(YouTubeLinks.parse("https://evil.com/?v=$id&youtube.com"))
    }

    @Test fun findsLinkInSharedText() {
        assertEquals("https://youtu.be/$id", YouTubeLinks.findLink("Listen to this!! https://youtu.be/$id."))
        assertNull(YouTubeLinks.findLink("no links here https://example.com"))
    }

    @Test fun readsStartTime() {
        assertEquals(42, YouTubeLinks.startSeconds("https://youtu.be/$id?t=42"))
        assertEquals(90, YouTubeLinks.startSeconds("https://youtube.com/watch?v=$id&t=1m30s"))
        assertEquals(0, YouTubeLinks.startSeconds("https://youtu.be/$id"))
    }
}
