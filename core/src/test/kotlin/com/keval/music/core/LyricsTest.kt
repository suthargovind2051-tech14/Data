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
                assertTrue(request.getHeader("User-Agent")!!.startsWith("Duet/"))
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

    private fun timed(vararg l: String) = Lyrics(l.mapIndexed { i, t -> LyricLine(i * 5_000L, t) })
    private val hindi = timed("चाँद को देखूँ", "गंगा के किनारे", "बैठ के")
    private val punjabi = timed("ਤੇਰਾ ਪਿਆਰ", "ਮੇਰਾ ਦਿਲ", "ਰਾਤ")
    private val urdu = timed("چاند کو", "گنگا کے", "بیٹھ کے")
    private val latin = timed("chaand ko dekhoon", "ganga ke kinare", "baith ke")

    @Test
    fun hindiLettersComeFirst() {
        assertEquals(listOf(Script.HINDI, Script.INDIAN, Script.URDU, Script.ENGLISH), listOf(hindi, punjabi, urdu, latin).map { it.script })
        assertEquals(hindi, Letters.HINDI.best(listOf(urdu, latin, punjabi, hindi))); assertEquals(latin, Letters.HINDI.best(listOf(urdu, latin)))
        // Punjabi becomes Hindi letters; the words stay the same and keep their times.
        Letters.HINDI.best(listOf(urdu, punjabi, latin))!!.let { assertEquals("तेरा पिआर", it.synced[0].text); assertEquals(5_000, it.synced[1].timeMs) }
        // Urdu only when there's nothing else, and as it is.
        assertEquals(urdu, Letters.HINDI.best(listOf(urdu))); assertEquals(urdu, Letters.ENGLISH.best(listOf(urdu))); assertNull(Letters.HINDI.best(emptyList()))
        // A song in English stays in English.
        assertEquals(latin, Letters.HINDI.best(listOf(latin)))
    }

    @Test
    fun englishLetters() {
        assertEquals(latin, Letters.ENGLISH.best(listOf(hindi, latin)))
        Letters.ENGLISH.best(listOf(hindi, urdu))!!.let { assertEquals(Script.ENGLISH, it.script); assertTrue(it.synced[1].text.startsWith("Ganga ke kin"), it.synced[1].text) }
        assertTrue(Letters.both(listOf(punjabi))); assertTrue(!Letters.both(listOf(latin, urdu)))
        // Words that move with the song are better than a page of them.
        assertTrue(Letters.ENGLISH.best(listOf(Lyrics(plain = latin.text), hindi))!!.isSynced)
    }

    @Test
    fun wordsWithoutTimesBorrowThem() {
        val l = Letters.HINDI.best(listOf(latin, Lyrics(plain = hindi.text)))!!
        assertEquals(hindi.synced, l.synced)
        assertTrue(!Letters.HINDI.best(listOf(latin, Lyrics(plain = hindi.synced[0].text)))!!.isSynced, "not with another number of lines")
    }

    @Test
    fun whatTheServiceHasToday() {
        org.junit.jupiter.api.Assumptions.assumeTrue(System.getenv("LIVE_TESTS") == "1")
        for ((t, a, d) in listOf(Triple("Ganga Ke Kinare", "Bunny & Sagar", 227L), Triple("Kesariya", "Arijit Singh", 268L), Triple("Tere Liye", "Atif Aslam", 0L), Triple("Lover", "Diljit Dosanjh", 0L), Triple("Brown Munde", "AP Dhillon", 0L), Triple("Blinding Lights", "The Weeknd", 200L))) {
            val all = LyricsApi().all(Track("x", t, a, d)); val h = Letters.HINDI.best(all); val e = Letters.ENGLISH.best(all)
            println("LIVE $t: ${all.map { it.script.name.take(3) + if (it.isSynced) "+" else "" }} both ${Letters.both(all)} | ${h?.script} ${h?.isSynced} ${h?.text?.lines()?.filter { it.isNotBlank() }?.take(2)} | ${e?.script} ${e?.text?.lines()?.filter { it.isNotBlank() }?.take(2)}")
        }
    }
}
