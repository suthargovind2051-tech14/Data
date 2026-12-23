package com.keval.music.core

import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class AudiusTest {
    private val good = MockWebServer()
    private val dead = MockWebServer()

    private val tracksJson = """
        {"data":[
          {"id":"D7KyD","title":"Night Drive","duration":201,"artwork":{"150x150":"https://x/150.jpg","480x480":"https://x/480.jpg"},
           "user":{"name":"Synth Kid","handle":"synthkid"},"permalink":"/synthkid/night-drive","is_streamable":true},
          {"id":"gone1","title":"Deleted","duration":10,"user":{"name":"x"},"is_delete":true},
          {"id":"priv1","title":"Not streamable","duration":10,"user":{"name":"x"},"is_streamable":false}
        ]}"""

    @BeforeTest fun start() {
        dead.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = MockResponse().setResponseCode(503)
        }
        good.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val url = request.requestUrl!!
                assertEquals("VibeMusic", url.queryParameter("app_name"))
                return when (url.encodedPath) {
                    "/" -> MockResponse().setBody("""{"data":["${dead.url("").toString().trimEnd('/')}"]}""")
                    "/v1/tracks/search" -> MockResponse().setBody(tracksJson)
                    "/v1/tracks/trending/underground" -> MockResponse().setBody(tracksJson)
                    "/v1/tracks/trending" -> {
                        assertEquals("Lo-Fi", url.queryParameter("genre"))
                        MockResponse().setBody(tracksJson)
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        good.start(); dead.start()
    }

    @AfterTest fun stop() { good.shutdown(); dead.shutdown() }

    private fun api(hosts: List<String>) = AudiusApi(
        directory = "http://127.0.0.1:9/none",
        fallbackHosts = hosts,
    )

    @Test fun mapsTracksAndSkipsUnplayable() {
        val t = api(listOf(good.url("").toString().trimEnd('/'))).search("night").single()
        assertEquals(
            Track("au_D7KyD", "Night Drive", "Synth Kid", 201, Track.SOURCE_AUDIUS, "https://x/480.jpg", "https://audius.co/synthkid/night-drive"),
            t,
        )
        assertEquals("D7KyD", t.sourceId)
        assertTrue(!t.isYouTube)
    }

    @Test fun failsOverToAWorkingHostAndBuildsStreamUrl() {
        val goodHost = good.url("").toString().trimEnd('/')
        val api = api(listOf(dead.url("").toString().trimEnd('/'), goodHost))
        assertEquals(1, api.trending("Lo-Fi").size)
        assertEquals(1, api.underground().size)
        assertEquals("$goodHost/v1/tracks/D7KyD/stream?app_name=VibeMusic", api.streamUrl(Track("au_D7KyD", "x", source = Track.SOURCE_AUDIUS)))
    }

    @Test fun explainsWhenOffline() {
        val e = assertFailsWith<java.io.IOException> { api(listOf("http://127.0.0.1:9")).search("x") }
        assertTrue(e.message!!.contains("unreachable"))
    }

    @Test fun audiusTracksSurviveSharing() {
        val t = Track("au_D7KyD", "Night Drive", "Synth Kid", 201, Track.SOURCE_AUDIUS, "https://x/480.jpg", "https://audius.co/a/b")
        val back = ShareCodes.parsePlaylist(ShareCodes.playlistLink("Mix", listOf(t, Track("dQw4w9WgXcQ", "Yt"))))!!
        assertEquals(listOf(t, Track("dQw4w9WgXcQ", "Yt")), back.tracks)
    }
}
