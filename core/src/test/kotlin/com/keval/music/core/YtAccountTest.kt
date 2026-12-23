package com.keval.music.core

import com.keval.music.core.vids.YtAccountApi
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class YtAccountTest {
    private lateinit var server: MockWebServer
    private lateinit var api: YtAccountApi

    @BeforeTest
    fun start() {
        server = MockWebServer()
        server.start()
        api = YtAccountApi(base = server.url("/youtube/v3/").toString())
    }

    @AfterTest
    fun stop() = server.shutdown()

    private fun reply(body: String, code: Int = 200) = server.enqueue(MockResponse().setResponseCode(code).setBody(body))

    @Test
    fun readsYourChannel() {
        reply("""{"items":[{"id":"UCabcdefghijklmnopqrstuv","snippet":{"title":"Keval","customUrl":"@keval","thumbnails":{"high":{"url":"https://img/a.jpg"}}},"contentDetails":{"relatedPlaylists":{"likes":"LLabc"}}}]}""")
        val me = api.me("tok")
        assertEquals("Keval", me.title)
        assertEquals("@keval", me.handle)
        assertEquals("LLabc", me.likesPlaylist)
        val req = server.takeRequest()
        assertEquals("Bearer tok", req.getHeader("Authorization"))
        assertTrue(req.path!!.contains("mine=true"))
    }

    @Test
    fun readsSubscriptionsAcrossPages() {
        reply("""{"items":[{"id":"s1","snippet":{"title":"Roads","resourceId":{"channelId":"UC1111111111111111111111"}}}],"nextPageToken":"p2"}""")
        reply("""{"items":[{"id":"s2","snippet":{"title":"Skyframe","resourceId":{"channelId":"UC2222222222222222222222"}}}]}""")
        val subs = api.subscriptions("tok")
        assertEquals(listOf("Roads", "Skyframe"), subs.map { it.channel.name })
        assertEquals("https://www.youtube.com/channel/UC1111111111111111111111", subs[0].channel.url)
        assertEquals("s2", subs[1].id)
        server.takeRequest()
        assertTrue(server.takeRequest().path!!.contains("pageToken=p2"))
    }

    @Test
    fun subscribesAndUnsubscribes() {
        reply("""{"id":"newsub"}""")
        assertEquals("newsub", api.subscribe("tok", "UC1111111111111111111111"))
        val post = server.takeRequest()
        assertEquals("POST", post.method)
        assertTrue(post.body.readUtf8().contains("\"channelId\":\"UC1111111111111111111111\""))
        reply("", 204)
        api.unsubscribe("tok", "newsub")
        val del = server.takeRequest()
        assertEquals("DELETE", del.method)
        assertTrue(del.path!!.contains("id=newsub"))
    }

    @Test
    fun ratesAndReadsRatings() {
        reply("", 204)
        api.rate("tok", "abcdefghijk", "like")
        val r = server.takeRequest()
        assertEquals("POST", r.method)
        assertTrue(r.path!!.contains("videos/rate") && r.path!!.contains("rating=like"))
        reply("""{"items":[{"videoId":"abcdefghijk","rating":"like"},{"videoId":"bbbbbbbbbbb","rating":"none"}]}""")
        assertEquals(mapOf("abcdefghijk" to "like", "bbbbbbbbbbb" to "none"), api.ratings("tok", listOf("abcdefghijk", "bbbbbbbbbbb")))
    }

    @Test
    fun readsLikedVideosWithDetails() {
        reply("""{"items":[{"contentDetails":{"videoId":"abcdefghijk"}},{"contentDetails":{"videoId":"bbbbbbbbbbb"}}]}""")
        reply("""{"items":[
            {"id":"bbbbbbbbbbb","snippet":{"title":"Second","channelTitle":"B","channelId":"UC2222222222222222222222"},"contentDetails":{"duration":"PT1M5S"},"statistics":{"viewCount":"12"}},
            {"id":"abcdefghijk","snippet":{"title":"First","channelTitle":"A","channelId":"UC1111111111111111111111"},"contentDetails":{"duration":"PT18M42S"},"statistics":{"viewCount":"1200000"}}
        ]}""")
        val vids = api.playlistVideos("tok", "LLabc")
        assertEquals(listOf("First", "Second"), vids.map { it.title })
        assertEquals(18 * 60 + 42L, vids[0].durationSec)
        assertEquals(1_200_000L, vids[0].views)
    }

    @Test
    fun playlistsCommentsAndReplies() {
        reply("""{"items":[{"id":"PLx","snippet":{"title":"Road trip"},"contentDetails":{"itemCount":7},"status":{"privacyStatus":"private"}}]}""")
        val lists = api.playlists("tok")
        assertEquals("Road trip", lists[0].name)
        assertEquals(7L, lists[0].count)
        assertEquals("Private", lists[0].by)
        assertEquals("PLx", YtAccountApi.playlistId(lists[0].url))
        server.takeRequest()

        reply("""{"id":"item1"}""")
        api.addToPlaylist("tok", "PLx", "abcdefghijk")
        assertTrue(server.takeRequest().body.readUtf8().contains("\"playlistId\":\"PLx\""))

        reply("""{"id":"PLnew"}""")
        assertEquals("PLnew", api.createPlaylist("tok", "Watch on TV"))
        assertTrue(server.takeRequest().body.readUtf8().contains("\"privacyStatus\":\"private\""))

        reply("""{"id":"c1"}""")
        assertEquals("c1", api.comment("tok", "abcdefghijk", "Great drive"))
        assertTrue(server.takeRequest().body.readUtf8().contains("\"textOriginal\":\"Great drive\""))

        reply("""{"id":"c2"}""")
        assertEquals("c2", api.reply("tok", "c1", "Thanks"))
        assertTrue(server.takeRequest().body.readUtf8().contains("\"parentId\":\"c1\""))
    }

    @Test
    fun explainsErrors() {
        reply("""{"error":{"code":403,"message":"quota","errors":[{"reason":"quotaExceeded"}]}}""", 403)
        val e = assertFailsWith<YtAccountApi.ApiException> { api.me("tok") }
        assertEquals("quotaExceeded", e.reason)
        assertTrue(e.message!!.contains("daily limit"))
        reply("""{"error":{"code":401,"message":"bad"}}""", 401)
        assertEquals(401, assertFailsWith<YtAccountApi.ApiException> { api.me("tok") }.code)
        assertEquals("UC1111111111111111111111", YtAccountApi.channelId("https://www.youtube.com/channel/UC1111111111111111111111"))
    }
}
