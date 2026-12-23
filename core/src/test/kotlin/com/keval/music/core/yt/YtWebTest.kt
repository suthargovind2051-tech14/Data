package com.keval.music.core.yt

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class YtWebTest {
    private fun fixture(name: String): JsonObject =
        Json.parseToJsonElement(javaClass.getResource("/yt/$name")!!.readText()).jsonObject

    private val cookies = "PREF=f6=40000000; SID=abc; HSID=h; SSID=s; APISID=a; SAPISID=sap123/xyz; __Secure-3PAPISID=sap123/xyz; LOGIN_INFO=li"

    @Test fun signsLikeTheWebsite() {
        assertEquals("sap123/xyz", YtAuth.sapisid(cookies))
        assertTrue(YtAuth.signedIn(cookies))
        assertFalse(YtAuth.signedIn("PREF=x; VISITOR_INFO1_LIVE=y"), "a visitor's cookies aren't a sign-in")
        assertFalse(YtAuth.signedIn(null))
        val expected = java.security.MessageDigest.getInstance("SHA-1").digest("1700000000 sap123/xyz https://music.youtube.com".toByteArray())
            .joinToString("") { "%02x".format(it) }
        assertEquals("SAPISIDHASH 1700000000_$expected", YtAuth.header("sap123/xyz", "https://music.youtube.com", 1_700_000_000))
        assertNull(YtAuth.cookie("a=1; b=", "b"), "an empty cookie counts as none")
    }

    @Test fun readsYouTubeMusicSongsFromARealPlaylistPage() {
        val songs = YtParse.songs(fixture("music_playlist.json"))
        assertTrue(songs.size >= 3)
        val first = songs.first()
        assertEquals("mw3kSNIxjqo", first.id)
        assertEquals("Patient Zero", first.title)
        assertEquals(listOf("Taylor Swift"), first.artists)
        assertEquals(313L, first.seconds)
        assertEquals("56B44F6D10557CC6", first.setVideoId)
        assertTrue(first.thumb.startsWith("https://"))
    }

    @Test fun readsTheNewerVideoLayoutAndItsNextPage() {
        val page = fixture("playlist_lockups.json")
        val videos = YtParse.videos(page)
        assertTrue(videos.size >= 3)
        val v = videos.first()
        assertEquals("RgKAFK5djSk", v.id)
        assertTrue(v.title.startsWith("Wiz Khalifa - See You Again"))
        assertEquals("Wiz Khalifa", v.channel)
        assertEquals(238L, v.seconds)
        assertTrue(v.thumb.startsWith("https://i.ytimg.com/vi/RgKAFK5djSk/"))
        assertNotNull(YtParse.continuation(page), "there's a next page")
    }

    @Test fun readsPlaylistsAndRatingsAndASignedOutHistory() {
        val lists = YtParse.playlists(fixture("channel_playlists.json"))
        assertTrue(lists.isNotEmpty())
        assertTrue(lists.first().title.isNotBlank())
        assertEquals("INDIFFERENT", YtParse.likeStatus(fixture("next_like.json")))
        assertEquals(emptyList(), YtParse.videos(fixture("history_signed_out.json")), "signed out, history has no videos")
    }

    @Test fun readsAccountChannelsPlaylistOptionsAndReplyKeys() {
        val menu = Json.parseToJsonElement(
            """{"actions":[{"openPopupAction":{"popup":{"multiPageMenuRenderer":{"header":{"activeAccountHeaderRenderer":{
              "accountName":{"simpleText":"Keval P"},"channelHandle":{"simpleText":"@keval"},"email":{"simpleText":"k@example.com"},
              "accountPhoto":{"thumbnails":[{"url":"https://yt3.ggpht.com/a=s48"},{"url":"https://yt3.ggpht.com/a=s88"}]}}},
              "sections":[{"multiPageMenuSectionRenderer":{"items":[{"compactLinkRenderer":{"navigationEndpoint":{"browseEndpoint":{"browseId":"UCabc123"}}}}]}}]}}}}]}""",
        ).jsonObject
        assertEquals(WebAccount("Keval P", "@keval", "https://yt3.ggpht.com/a=s88", "UCabc123", "k@example.com"), YtParse.account(menu))
        assertNull(YtParse.account(JsonObject(emptyMap())))

        val subs = Json.parseToJsonElement(
            """{"contents":{"x":[{"channelRenderer":{"channelId":"UC1","title":{"simpleText":"Coke Studio"},
              "thumbnail":{"thumbnails":[{"url":"//yt3.ggpht.com/c1"}]},"videoCountText":{"simpleText":"12M subscribers"}}},
              {"channelRenderer":{"channelId":"UC2","title":{"simpleText":"T-Series"}}}]}}""",
        ).jsonObject
        assertEquals(listOf(WebChannel("UC1", "Coke Studio", "https://yt3.ggpht.com/c1", "12M subscribers"), WebChannel("UC2", "T-Series")), YtParse.channels(subs))

        val options = Json.parseToJsonElement(
            """{"contents":[{"addToPlaylistRenderer":{"playlists":[
              {"playlistAddToOptionRenderer":{"playlistId":"WL","title":{"simpleText":"Watch later"},"containsSelectedVideos":"NONE"}},
              {"playlistAddToOptionRenderer":{"playlistId":"PLx","title":{"simpleText":"Road Trip"},"containsSelectedVideos":"ALL"}}]}}]}""",
        ).jsonObject
        assertEquals(listOf(WebPlaylist("WL", "Watch later", contains = false), WebPlaylist("PLx", "Road Trip", contains = true)), YtParse.addToOptions(options))

        val comments = Json.parseToJsonElement(
            """{"x":[{"commentViewModel":{"commentId":"Ugx1","toolbar":{"reply":{"createCommentReplyEndpoint":{"createReplyParams":"R1"}}}}},
              {"commentViewModel":{"commentId":"Ugx2"}}]}""",
        ).jsonObject
        val keys = HashMap<String, String>()
        YtParse.collectReplyParams(comments, keys)
        assertEquals(mapOf("Ugx1" to "R1"), keys)
        assertEquals(185L, YtParse.seconds("3:05"))
        assertEquals(3723L, YtParse.seconds("1:02:03"))
        assertEquals(0L, YtParse.seconds("LIVE"))
    }

    @Test fun callsAsYouWithTheSignatureAndFollowsPages() {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("""{"responseContext":{"visitorData":"V1"},"contents":[{"playlistVideoRenderer":{"videoId":"aaaaaaaaaaa","title":{"runs":[{"text":"One"}]},"lengthSeconds":"61","setVideoId":"S1"}},{"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"T2"}}}}]}"""))
        server.enqueue(MockResponse().setBody("""{"onResponseReceivedActions":[{"appendContinuationItemsAction":{"continuationItems":[{"playlistVideoRenderer":{"videoId":"bbbbbbbbbbb","title":{"simpleText":"Two"}}}]}}]}"""))
        server.enqueue(MockResponse().setResponseCode(401).setBody("{}"))
        server.start()
        try {
            val web = YtWeb(OkHttpClient(), YtSite.YOUTUBE, { cookies }, clock = { 1_700_000_000_000 }, base = server.url("/").toString().trimEnd('/'))
            val liked = web.liked()
            assertEquals(listOf("aaaaaaaaaaa", "bbbbbbbbbbb"), liked.map { it.id })
            assertEquals(61L, liked.first().seconds)
            assertEquals("S1", liked.first().setVideoId)
            val first = server.takeRequest()
            assertEquals("/youtubei/v1/browse?prettyPrint=false", first.path)
            assertEquals(cookies, first.getHeader("Cookie"))
            assertTrue(first.getHeader("Authorization")!!.startsWith("SAPISIDHASH 1700000000_"))
            assertEquals("https://www.youtube.com", first.getHeader("X-Origin"))
            val body = Json.parseToJsonElement(first.body.readUtf8()).jsonObject
            assertEquals("VLLL", body["browseId"]!!.jsonPrimitive.content)
            assertEquals("WEB", body["context"]!!.jsonObject["client"]!!.jsonObject["clientName"]!!.jsonPrimitive.content)
            val second = server.takeRequest()
            assertEquals("T2", Json.parseToJsonElement(second.body.readUtf8()).jsonObject["continuation"]!!.jsonPrimitive.content)
            assertEquals("V1", second.getHeader("X-Goog-Visitor-Id"), "the visitor id from the first answer goes along")
            val e = assertFailsWith<YtWebException> { web.like("aaaaaaaaaaa") }
            assertTrue(e.signedOut)
            assertFailsWith<YtWebException> { YtWeb(OkHttpClient(), YtSite.MUSIC, { null }).liked() }
        } finally {
            server.shutdown()
        }
    }

    @Test fun readsMusicLibraryPlaylistsAsAGridOrAList() {
        val grid = Json.parseToJsonElement(
            """{"contents":{"gridRenderer":{"items":[
              {"musicTwoRowItemRenderer":{"title":{"runs":[{"text":"New playlist"}]},"navigationEndpoint":{"createPlaylistEndpoint":{}}}},
              {"musicTwoRowItemRenderer":{"title":{"runs":[{"text":"Road Trip"}]},"subtitle":{"runs":[{"text":"Priya • 24 songs"}]},
                "navigationEndpoint":{"browseEndpoint":{"browseId":"VLPLroad"}}}}]}}}""",
        )
        assertEquals(listOf(WebPlaylist("PLroad", "Road Trip", "", 24, "Priya • 24 songs")), YtParse.musicPlaylists(grid))
        val list = Json.parseToJsonElement(
            """{"contents":{"musicShelfRenderer":{"contents":[
              {"musicResponsiveListItemRenderer":{"navigationEndpoint":{"browseEndpoint":{"browseId":"VLPLchai"}},"flexColumns":[
                {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Chai and rain"}]}}},
                {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Playlist"},{"text":" • "},{"text":"1,204 songs"}]}}}]}}]}}}""",
        )
        val l = YtParse.musicPlaylists(list).single()
        assertEquals("PLchai", l.id)
        assertEquals("Chai and rain", l.title)
        assertEquals(1204, l.count)
    }
}
