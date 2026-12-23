package com.keval.music.core.radio

import com.keval.music.core.Track
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RadioSessionTest {
    private fun server(vararg bodies: String) = MockWebServer().apply { bodies.forEach { enqueue(MockResponse().setBody(it)) }; start() }
    private val first = javaClass.getResource("/radio/radio_first.json")!!.readText()
    private val more = javaClass.getResource("/radio/radio_more.json")!!.readText()

    @Test fun youTubeMusicsRadioAloneWhileItAnswers() {
        val s = server(first, more, more)
        try {
            val radio = YtmRadio(OkHttpClient(), base = s.url("/").toString().trimEnd('/'))
            val seed = Track("BddP6PYo2gs", "Kesariya", "Arijit Singh", 268)
            // YouTube's general related videos wander off; they aren't mixed into a working radio.
            val session = RadioSession(radio, seed, backup = { listOf(Track("zzzzzzzzzzz", "Only Related", "Someone", 200)) })
            val q = session.next(10)
            assertEquals("Apna Bana Le", q.first().title, "the radio's own order: ${q.map { it.title }}")
            assertTrue(q.none { it.title == "Only Related" }, "nothing from the related videos")
            assertTrue(q.none { it.title == "Kesariya" }, "never the song you started")
            assertEquals(10, q.size)
        } finally { s.shutdown() }
    }

    @Test fun keepsPlayingWhenYouTubeMusicFails() {
        val s = MockWebServer().apply { enqueue(MockResponse().setResponseCode(500)); enqueue(MockResponse().setResponseCode(500)); enqueue(MockResponse().setResponseCode(500)); start() }
        try {
            val radio = YtmRadio(OkHttpClient(), base = s.url("/").toString().trimEnd('/'))
            val seed = Track("BddP6PYo2gs", "Kesariya", "Arijit Singh", 268)
            val session = RadioSession(radio, seed, backup = { (1..12).map { Track("rel" + it.toString().padStart(8, '0'), "Related $it", "Singer $it", 200) } })
            assertEquals(5, session.next(5).size, "the app's own related songs fill in")
        } finally { s.shutdown() }
    }
}
