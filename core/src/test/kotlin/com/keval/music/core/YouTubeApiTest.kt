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

class YouTubeApiTest {
    private val server = MockWebServer()
    private lateinit var api: YouTubeApi

    @BeforeTest fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.requestUrl!!
                return when (path.encodedPath) {
                    "/yt/search" -> if (path.queryParameter("q") == "quota") MockResponse().setResponseCode(403).setBody(
                        """{"error":{"code":403,"message":"quota","errors":[{"reason":"quotaExceeded"}]}}""")
                    else MockResponse().setBody("""
                        {"nextPageToken":"NEXT","items":[
                          {"id":{"videoId":"aaaaaaaaaaa"},"snippet":{"title":"Artist A - Song A (Official Video)","channelTitle":"ArtistAVEVO"}},
                          {"id":{"videoId":"bbbbbbbbbbb"},"snippet":{"title":"Song B","channelTitle":"Band B - Topic"}},
                          {"id":{"videoId":"ccccccccccc"},"snippet":{"title":"Blocked","channelTitle":"X"}}]}""")
                    "/yt/videos" -> MockResponse().setBody("""
                        {"items":[
                          {"id":"aaaaaaaaaaa","snippet":{"title":"Artist A - Song A (Official Video)","channelTitle":"ArtistAVEVO"},"contentDetails":{"duration":"PT3M5S"},"status":{"embeddable":true}},
                          {"id":"bbbbbbbbbbb","snippet":{"title":"Song B","channelTitle":"Band B - Topic"},"contentDetails":{"duration":"PT4M"},"status":{"embeddable":true}},
                          {"id":"ccccccccccc","snippet":{"title":"Blocked","channelTitle":"X"},"contentDetails":{"duration":"PT1M"},"status":{"embeddable":false}}]}""")
                    "/oembed" -> MockResponse().setBody("""{"title":"Pasted &amp; Found","author_name":"Someone - Topic"}""")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        api = YouTubeApi(
            apiBase = server.url("/yt/").toString(),
            oembedBase = server.url("/oembed").toString(),
            extraHeaders = mapOf("X-Android-Package" to "com.keval.music"),
        )
    }

    @AfterTest fun stop() = server.shutdown()

    @Test fun searchReturnsCleanPlayableTracks() {
        val page = api.search("anything", "KEY")
        assertEquals("NEXT", page.nextPageToken)
        // The non-embeddable video is dropped.
        assertEquals(2, page.tracks.size)
        assertEquals(Track("aaaaaaaaaaa", "Song A", "Artist A", 185), page.tracks[0])
        assertEquals(Track("bbbbbbbbbbb", "Song B", "Band B", 240), page.tracks[1])
        val req = server.takeRequest()
        assertEquals("10", req.requestUrl!!.queryParameter("videoCategoryId"))
        assertEquals("true", req.requestUrl!!.queryParameter("videoEmbeddable"))
        assertEquals("com.keval.music", req.getHeader("X-Android-Package"))
    }

    @Test fun pastedLinkWorksWithoutKey() {
        assertEquals(Track("ddddddddddd", "Pasted & Found", "Someone"), api.resolveVideo("ddddddddddd", null))
    }

    @Test fun quotaErrorIsFriendly() {
        val e = assertFailsWith<YouTubeApiException> { api.search("quota", "KEY") }
        assertEquals("quotaExceeded", e.reason)
        assertTrue(e.message!!.contains("limit"))
    }

    @Test fun missingKeyIsExplained() {
        assertFailsWith<YouTubeApiException> { api.search("x", "") }
    }
}
