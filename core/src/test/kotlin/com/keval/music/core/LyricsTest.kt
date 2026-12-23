package com.keval.music.core

import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LyricsTest {
    @Test fun parsesLrcWithOffsetAndRepeats() {
        val lines = LrcParser.parse(
            """
            [ar:Someone]
            [offset:+500]
            [00:12.50]First line
            [00:15.2][01:02.345]Chorus
            not a lyric
            [00:20]
            """.trimIndent(),
        )
        assertEquals(listOf(12_000L, 14_700L, 19_500L, 61_845L), lines.map { it.timeMs })
        assertEquals("Chorus", lines[1].text)
        assertEquals("", lines[2].text)
    }

    @Test fun findsCurrentLine() {
        val l = Lyrics(listOf(LyricLine(1000, "a"), LyricLine(5000, "b"), LyricLine(9000, "c")))
        assertEquals(-1, l.lineAt(500))
        assertEquals(0, l.lineAt(1000))
        assertEquals(1, l.lineAt(8999))
        assertEquals(2, l.lineAt(60_000))
    }

    @Test fun cleansTitles() {
        assertEquals("Blinding Lights", LyricsApi.cleanTitle("Blinding Lights (Remastered 2021)"))
        assertEquals("Song", LyricsApi.cleanTitle("Song feat. Other Person"))
        assertEquals("Kesariya", LyricsApi.cleanTitle("Kesariya | Brahmastra"))
    }

    @Test fun usesExactMatchThenFallsBackToSearch() {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val url = request.requestUrl!!
                assertTrue(request.getHeader("User-Agent")!!.startsWith("VibeMusic"))
                return when (url.encodedPath) {
                    "/api/get" -> if (url.queryParameter("track_name") == "Exact")
                        MockResponse().setBody("""{"syncedLyrics":"[00:01.00]Hello\n[00:02.00]there\n[00:03.00]friend","plainLyrics":"Hello"}""")
                    else MockResponse().setResponseCode(404)
                    "/api/search" -> MockResponse().setBody(
                        """[{"trackName":"probe","artistName":"x","duration":200,"syncedLyrics":"[00:01.00]probe"},
                            {"trackName":"Other","artistName":"Artist","duration":500,"syncedLyrics":"[00:01.00]Wrong length\n[00:02.00]a\n[00:03.00]b"},
                            {"trackName":"Other","artistName":"Artist","duration":201,"plainLyrics":"Plain only lyrics that are long enough to count"},
                            {"trackName":"Other (Live)","artistName":"Artist","duration":199,"syncedLyrics":"[00:02.00]Right one\n[00:03.00]b\n[00:04.00]c"},
                            {"trackName":"Junk","artistName":"Artist","duration":1,"syncedLyrics":"[00:01.00]probe"}]""",
                    )
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        val api = LyricsApi(base = server.url("/api/").toString())
        assertEquals("Hello", api.fetch(Track("aaaaaaaaaaa", "Exact", "Artist", 100))!!.synced.first().text)
        assertEquals("Right one", api.fetch(Track("aaaaaaaaaaa", "Other", "Artist", 200))!!.synced.first().text)
        // A junk entry whose name doesn't match the song is never used.
        assertNull(api.fetch(Track("aaaaaaaaaaa", "Junk Song Title", "Nobody", 0)))
        server.shutdown()
    }

    @Test fun offlineReturnsNull() {
        assertNull(LyricsApi(base = "http://127.0.0.1:9/api/").fetch(Track("aaaaaaaaaaa", "x", "y")))
    }
}
