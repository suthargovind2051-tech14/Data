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

    @Test fun anotherChannelOfTheAccountIsNamedInEveryCall() {
        val server = MockWebServer()
        server.start()
        try {
            val stats = server.url("/api/stats/playback?docid=aaaaaaaaaaa").toString()
            server.enqueue(MockResponse().setBody("""{"playbackTracking":{"videostatsPlaybackUrl":{"baseUrl":"$stats"},"videostatsWatchtimeUrl":{"baseUrl":"$stats"}}}"""))
            repeat(3) { server.enqueue(MockResponse().setBody("{}")) }
            val at = server.url("/").toString().trimEnd('/')
            val songs = YtWeb(OkHttpClient(), YtSite.MUSIC, { cookies }, base = at, page = "P1")
            val v = songs.viewing("aaaaaaaaaaa")!!
            songs.viewingStarted(v); songs.viewingWatched(v, 0.0, 9.0, 10)
            val ask = server.takeRequest()
            assertEquals("P1", ask.getHeader("X-Goog-PageId"))
            assertEquals("P1", Json.parseToJsonElement(ask.body.readUtf8()).jsonObject["context"]!!.jsonObject["user"]!!.jsonObject["onBehalfOfUser"]!!.jsonPrimitive.content)
            repeat(2) { server.takeRequest().let { r -> assertEquals("P1", r.getHeader("X-Goog-PageId")); assertTrue(r.getHeader("Authorization")!!.startsWith("SAPISIDHASH")) } }
            // The main channel is asked for as before, without any of it.
            YtWeb(OkHttpClient(), YtSite.MUSIC, { cookies }, base = at).like("aaaaaaaaaaa")
            val plain = server.takeRequest()
            assertEquals(null, plain.getHeader("X-Goog-PageId")); assertTrue("onBehalfOfUser" !in plain.body.readUtf8())
        } finally {
            server.shutdown()
        }
    }

    @Test fun readsTheChannelsOfAnAccount() {
        fun item(name: String, tokens: String, more: String = "") = """{"accountItem":{"accountName":{"simpleText":"$name"}$more,"serviceEndpoint":{"selectActiveIdentityEndpoint":{"supportedTokens":[$tokens]}}}}"""
        val l = YtParse.profiles(Json.parseToJsonElement("""{"contents":[
            ${item("Me", """{"datasyncIdToken":{"datasyncIdToken":"42||"}},{"accountSigninToken":{"signinUrl":"/signin?authuser=0"}}""", ""","isSelected":true""")},
            ${item("Songs", """{"pageIdToken":{"pageId":"77"}}""")},
            ${item("Other", """{"datasyncIdToken":{"datasyncIdToken":"88||42"}}""", ""","hasChannel":false""")}]}"""))
        assertEquals(listOf("", "77", "88"), l.map { it.pageId })
        assertEquals(listOf(true, false, false), l.map { it.main })
        assertEquals("https://www.youtube.com/signin?authuser=0", l[0].signIn)
        assertEquals(listOf(true, true, false), l.map { it.hasChannel })
        // The website's page names them differently, and may only have the id in the link.
        val page = Json.parseToJsonElement("""{"channelSwitcherPageRenderer":{"contents":[{"gridRenderer":{"items":[
            {"accountItemRenderer":{"accountName":{"simpleText":"Me"},"serviceEndpoint":{"selectActiveIdentityEndpoint":{"supportedTokens":[{"accountSigninToken":{"signinUrl":"/signin?authuser=0"}}]}}}},
            {"accountItemRenderer":{"accountName":{"simpleText":"Secret name"},"serviceEndpoint":{"selectActiveIdentityEndpoint":{"supportedTokens":[{"accountSigninToken":{"signinUrl":"/signin?authuser=0&pageid=99"}}]}}}}]}}]}}""")
        assertEquals(listOf("", "99"), YtParse.profiles(page).map { it.pageId })
        assertTrue("signinUrl" in YtParse.profileShape(page))
        assertTrue("Secret" !in YtParse.profileShape(page) && "99" !in YtParse.profileShape(page), "a report holds no names or ids")
    }

    @Test fun aChannelMissingInOneListIsFoundInAnother() {
        val server = MockWebServer()
        val me = """{"accountItem":{"accountName":{"simpleText":"Me"},"isSelected":true}}"""
        server.enqueue(MockResponse().setBody("""{"x":[$me]}"""))
        server.enqueue(MockResponse().setBody(")]}'\n{\"data\":{\"x\":[$me,{\"accountItem\":{\"accountName\":{\"simpleText\":\"Songs\"},\"e\":{\"pageId\":\"77\"}}}]}}"))
        server.start()
        try {
            val l = YtWeb(OkHttpClient(), YtSite.YOUTUBE, { cookies }, base = server.url("/").toString().trimEnd('/')).channels()
            assertEquals(listOf("", "77"), l.map { it.pageId })
            server.takeRequest()
            assertEquals("/getAccountSwitcherEndpoint", server.takeRequest().path)
        } finally {
            server.shutdown()
        }
    }
}
