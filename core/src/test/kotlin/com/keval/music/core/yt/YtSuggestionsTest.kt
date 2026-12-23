package com.keval.music.core.yt

import com.keval.music.core.vids.VidsText
import com.keval.music.core.vids.feedOf
import com.keval.music.core.vids.toVideo
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.jsonArray
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** YouTube's own lists and clearing history, against a stand-in server (never the real YouTube). */
class YtSuggestionsTest {
    private val server = MockWebServer()
    private val cookies = "SID=abc; SAPISID=sap"
    private lateinit var web: YtWeb

    @BeforeTest fun up() { server.start(); web = YtWeb(OkHttpClient(), YtSite.YOUTUBE, { cookies }, base = server.url("/").toString().trimEnd('/')) }
    @AfterTest fun down() = server.shutdown()

    private fun answer(vararg bodies: String) = bodies.forEach { server.enqueue(MockResponse().setBody(it)) }
    private fun RecordedRequest.json() = Json.parseToJsonElement(body.readUtf8()).jsonObject

    private fun lockup(id: String, badge: String = "12:34", menu: String = "") = """{"lockupViewModel":{"contentId":"$id","contentType":"LOCKUP_CONTENT_TYPE_VIDEO",
      "contentImage":{"thumbnailViewModel":{"image":{"sources":[{"url":"https://i.ytimg.com/vi/$id/hq720.jpg"}]},"overlays":[{"thumbnailOverlayBadgeViewModel":{"thumbnailBadges":[{"thumbnailBadgeViewModel":{"text":"$badge"}}]}}]}},
      "metadata":{"lockupMetadataViewModel":{"title":{"content":"Title $id"},"image":{"decoratedAvatarViewModel":{"avatar":{"avatarViewModel":{"image":{"sources":[{"url":"https://yt3.ggpht.com/$id"}]}}}}},
      "metadata":{"contentMetadataViewModel":{"metadataRows":[{"metadataParts":[{"text":{"content":"Some Channel"}}]},{"metadataParts":[{"text":{"content":"1.2M views"}},{"text":{"content":"3 days ago"}}]}]}}$menu}}}}"""

    private val home = """{"contents":{"twoColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"richGridRenderer":{
      "header":{"feedFilterChipBarRenderer":{"contents":[
        {"chipCloudChipRenderer":{"text":{"runs":[{"text":"All"}]},"isSelected":true}},
        {"chipCloudChipRenderer":{"text":{"runs":[{"text":"Bollywood"}]},"navigationEndpoint":{"continuationCommand":{"token":"CHIP1"}}}}]}},
      "contents":[
        {"richItemRenderer":{"content":{"adSlotRenderer":{"x":{"videoRenderer":{"videoId":"advertadver","title":{"simpleText":"Buy"}}}}}}},
        {"richItemRenderer":{"content":${lockup("aaaaaaaaaaa")}}},
        {"richSectionRenderer":{"content":{"richShelfRenderer":{"contents":[
          {"richItemRenderer":{"content":{"shortsLockupViewModel":{"entityId":"shorts-shelf-item-sssssssssss","onTap":{"innertubeCommand":{"reelWatchEndpoint":{"videoId":"sssssssssss"}}},
            "overlayMetadata":{"primaryText":{"content":"A Short"},"secondaryText":{"content":"4.5M views"}},"thumbnailViewModel":{"thumbnailViewModel":{"image":{"sources":[{"url":"https://i.ytimg.com/s.jpg"}]}}}}}}},
          {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"SHELF"}}}}]}}}},
        {"richItemRenderer":{"content":{"videoRenderer":{"videoId":"bbbbbbbbbbb","title":{"runs":[{"text":"Live one"}]},"ownerText":{"runs":[{"text":"News","navigationEndpoint":{"browseEndpoint":{"browseId":"UCn"}}}]},
          "badges":[{"metadataBadgeRenderer":{"style":"BADGE_STYLE_TYPE_LIVE_NOW","label":"LIVE"}}],"shortViewCountText":{"runs":[{"text":"12K"},{"text":" watching"}]}}}}},
        {"richItemRenderer":{"content":${lockup("ccccccccccc", "Upcoming")}}},
        {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"PAGE2"}}}}]}}}}]}}}"""

    @Test fun homeIsYouTubesOwnWithTopicsShortsAndMorePages() {
        answer(home, """{"onResponseReceivedActions":[{"appendContinuationItemsAction":{"continuationItems":[{"richItemRenderer":{"content":${lockup("ddddddddddd")}}}]}}]}""",
            """{"onResponseReceivedActions":[{"reloadContinuationItemsCommand":{"continuationItems":[{"richItemRenderer":{"content":${lockup("eeeeeeeeeee")}}}]}}]}""")
        val page = web.home()
        assertEquals("FEwhat_to_watch", server.takeRequest().json()["browseId"]!!.jsonPrimitive.content)
        assertEquals(listOf("aaaaaaaaaaa", "bbbbbbbbbbb"), page.videos.map { it.id }, "no adverts, nothing that hasn't started")
        assertEquals("PAGE2", page.next, "the list's own next page, not a topic's or a shelf's")
        assertEquals(listOf(WebChip("Bollywood", "CHIP1")), page.chips)
        val s = page.shorts.single()
        assertEquals("sssssssssss", s.id); assertEquals("A Short", s.title); assertTrue(s.short); assertEquals("https://i.ytimg.com/s.jpg", s.thumb)
        val v = page.videos[0].toVideo(now = 10 * 86_400_000L)
        assertEquals("Some Channel", v.channel); assertEquals(754, v.durationSec); assertEquals(1_200_000, v.views); assertEquals("3 days ago", v.uploaded)
        assertEquals("https://yt3.ggpht.com/aaaaaaaaaaa", v.channelAvatar); assertEquals(7 * 86_400_000L, v.uploadedAt)
        val live = page.videos[1].toVideo()
        assertTrue(live.live); assertFalse(v.live); assertEquals(12_000, live.views)

        val feed = feedOf(page, web::nextPage)
        assertTrue(feed.hasMore)
        assertEquals(listOf("ddddddddddd"), feed.more().items.map { it.id })
        assertEquals("PAGE2", server.takeRequest().json()["continuation"]!!.jsonPrimitive.content)
        assertFalse(feedOf(web.nextPage("CHIP1"), web::nextPage).hasMore)
    }

    @Test fun suggestionsBesideAVideo() {
        answer("""{"contents":{"twoColumnWatchNextResults":{"results":{"x":[{"videoRenderer":{"videoId":"notthisone0","title":{"simpleText":"n"}}}],"likeStatus":"LIKE"},
          "secondaryResults":{"secondaryResults":{"results":[{"compactVideoRenderer":{"videoId":"rrrrrrrrrrr","title":{"simpleText":"R"},"lengthText":{"simpleText":"3:05"}}},${lockup("qqqqqqqqqqq")},
          {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"REL2"}}}}]}},
          "autoplay":{"autoplay":{"sets":[{"autoplayVideo":{"watchEndpoint":{"videoId":"qqqqqqqqqqq"}}}]}}}}}""", """{"onResponseReceivedEndpoints":[{"appendContinuationItemsAction":{"continuationItems":[${lockup("ttttttttttt")}]}}]}""")
        val n = web.next("zzzzzzzzzzz")
        assertEquals(listOf("rrrrrrrrrrr", "qqqqqqqqqqq"), n.related.videos.map { it.id })
        assertEquals("LIKE", n.rating); assertEquals("qqqqqqqqqqq", n.autoplayId); assertEquals("REL2", n.related.next)
        assertEquals("ttttttttttt", web.nextRelated("REL2").videos.single().id)
        server.takeRequest()
        assertEquals("/youtubei/v1/next?prettyPrint=false", server.takeRequest().path)
    }

    @Test fun shortsForYou() {
        answer("""{"sequenceContinuation":"SEQ1"}""", """{"entries":[{"command":{"reelWatchEndpoint":{"videoId":"sh1","thumbnail":{"thumbnails":[{"url":"https://i.ytimg.com/sh1.jpg"}]}}}},{"command":{"reelWatchEndpoint":{"videoId":"sh2"}}}],
          "continuationEndpoint":{"continuationCommand":{"token":"SEQ2"}}}""")
        val p = web.shortsStart()
        assertEquals(listOf("sh1", "sh2"), p.shorts.map { it.id }); assertEquals("SEQ2", p.next)
        server.takeRequest()
        assertEquals("SEQ1", server.takeRequest().json()["sequenceParams"]!!.jsonPrimitive.content)
    }

    private fun historyPage(menu: Boolean = true, vararg ids: String) = """{"contents":[${ids.joinToString(",") { id ->
        """{"videoRenderer":{"videoId":"$id","title":{"simpleText":"$id"},"menu":{"menuRenderer":{"items":[
          {"menuServiceItemRenderer":{"text":{"runs":[{"text":"Save to Watch later"}]},"serviceEndpoint":{"feedbackEndpoint":{"feedbackToken":"WRONG"}}}},
          {"menuServiceItemRenderer":{"text":{"runs":[{"text":"Remove from watch history"}]},"serviceEndpoint":{"feedbackEndpoint":{"feedbackToken":"RM_$id"}}}}]}}}}"""
    }}],"secondary":{"browseFeedActionsRenderer":{"contents":[
      {"buttonRenderer":{"text":{"runs":[{"text":"Pause watch history"}]},"navigationEndpoint":{"confirmDialogEndpoint":{"content":{"confirmDialogRenderer":{"confirmButton":{"buttonRenderer":{"serviceEndpoint":{"feedbackEndpoint":{"feedbackToken":"PAUSE"}}}}}}}}}}
      ${if (menu) ""","x"""" else ""}
      ${if (menu) ""","y"""" else ""}
      ${if (menu) """,{"buttonRenderer":{"text":{"runs":[{"text":"Clear all watch history"}]},"navigationEndpoint":{"confirmDialogEndpoint":{"content":{"confirmDialogRenderer":{"confirmButton":{"buttonRenderer":{"serviceEndpoint":{"feedbackEndpoint":{"feedbackToken":"CLEAR"}}}}}}}}}}""" else ""}]}}}"""

    @Test fun clearingOnYouTubeUsesItsOwnButtonAndChecks() {
        answer(historyPage(true, "one", "two"), """{"feedbackResponses":[{"isProcessed":true}]}""", historyPage(true, "one", "two"), historyPage(true))
        web.clearHistory(waitMs = 1)
        server.takeRequest()
        val sent = server.takeRequest()
        assertEquals("/youtubei/v1/feedback?prettyPrint=false", sent.path)
        assertEquals("CLEAR", sent.json()["feedbackTokens"]!!.jsonArray.single().jsonPrimitive.content, "never the one that pauses history")
        assertEquals(4, server.requestCount, "looked again until it was gone")
    }

    @Test fun clearingSaysWhenItDidNotWork() {
        answer(historyPage(false, "one"))
        assertFailsWith<YtWebException> { web.clearHistory(1) }
        assertEquals(1, server.requestCount, "no button: nothing is sent")
        answer(historyPage(true, "one"), """{"feedbackResponses":[{"isProcessed":false}]}""")
        assertFailsWith<YtWebException> { web.clearHistory(1) }
        answer(historyPage(true, "one"), """{"feedbackResponses":[{"isProcessed":true}]}""", historyPage(true, "one"), historyPage(true, "one"), historyPage(true, "one"))
        assertFailsWith<YtWebException> { web.clearHistory(1) }
        answer(historyPage(true))
        web.clearHistory(1) // Nothing there: nothing to do.
    }

    @Test fun removingOneVideoFromYouTubeHistory() {
        answer(historyPage(true, "one", "two"), """{"feedbackResponses":[{"isProcessed":true}]}""")
        assertTrue(web.removeFromHistory("two"))
        server.takeRequest()
        assertEquals("RM_two", server.takeRequest().json()["feedbackTokens"]!!.jsonArray.single().jsonPrimitive.content)
        answer(historyPage(true, "one"))
        assertFalse(web.removeFromHistory("gone"))
        // The newer cards keep it in a sheet.
        val card = Json.parseToJsonElement(lockup("lll", menu = ""","menuButton":{"buttonViewModel":{"iconName":"MORE","onTap":{"innertubeCommand":{"showSheetCommand":{"sheetViewModel":{"listItems":[
          {"listItemViewModel":{"title":{"content":"Remove from watch history"},"rendererContext":{"commandContext":{"onTap":{"innertubeCommand":{"feedbackEndpoint":{"feedbackToken":"LOCK"}}}}}}}]}}}}}}""")).jsonObject
        assertEquals("LOCK", YtParse.removeHistoryToken(YtParse.item(card, "lll")!!))
        assertNull(YtParse.item(card, "zzz"))
    }

    @Test fun pastSearchesComeWithSuggestions() {
        answer("""window.google.ac.h(["lo",[["lofi hip hop",0,[512,433]],["love songs (new)",0,[512]]],{"k":1}])""")
        assertEquals(listOf("lofi hip hop", "love songs (new)"), web.searchSuggestions("lo"))
        assertEquals(cookies, server.takeRequest().getHeader("Cookie"))
        assertEquals(emptyList(), YtParse.suggestions("<html>"))
    }

    @Test fun numbersAndTimesFromYouTubesWords() {
        assertEquals(1_200_000, VidsText.number("1.2M views")); assertEquals(8_412, VidsText.number("8,412 views")); assertEquals(0, VidsText.number("No views"))
        assertEquals(-1, VidsText.number("")); assertEquals(1_250_000, VidsText.number("12.5 lakh views")); assertEquals(1, VidsText.number("1 view"))
        assertEquals(1000L * 86_400_000 - 7_200_000, VidsText.time("Streamed 2 hours ago", 1000L * 86_400_000)); assertEquals(0, VidsText.time("yesterday"))
    }
}
