package com.keval.music.core.vids

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.OkHttpClient
import org.junit.jupiter.api.Assumptions.assumeTrue
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ExtrasTest {
    private fun o(s: String) = Json.parseToJsonElement(s) as JsonObject

    @Test fun `the graph, and where to jump`() {
        val heat = MutableList(100) { 0.3f }; heat[0] = 1f; heat[40] = 0.5f; heat[41] = 0.9f; heat[42] = 0.6f; heat[80] = 0.38f
        val r = ExtrasParse.replayed(o("""{"x":[{"markersList":{"markerType":"MARKER_TYPE_CHAPTERS","markers":[]}},{"markersList":{"markerType":"MARKER_TYPE_HEATMAP","markers":[${heat.joinToString(",") { """{"startMillis":"0","durationMillis":"2000","intensityScoreNormalized":$it}""" }}]}}]}"""))!!
        assertEquals(100, r.heat.size)
        assertEquals(78_000, r.next(0)); assertEquals(78_000, r.next(60_000)); assertNull(r.next(79_000), "already there"); assertNull(r.next(120_000), "nothing stands out after it")
        assertNull(Replayed(List(100) { 0.5f }, 2000).next(0)); assertNull(ExtrasParse.replayed(o("{}")))
    }

    @Test fun `a live chat's messages`() {
        val p = ExtrasParse.chat(o("""{"continuationContents":{"liveChatContinuation":{"continuations":[{"invalidationContinuationData":{"timeoutMs":10000,"continuation":"NEXT"}}],"actions":[
          {"addChatItemAction":{"item":{"liveChatTextMessageRenderer":{"id":"1","message":{"runs":[{"text":"hi "},{"emoji":{"emojiId":"😂"}},{"emoji":{"emojiId":"UC/x","isCustomEmoji":true,"shortcuts":[":wave:"]}}]},"authorName":{"simpleText":"@a"},"authorBadges":[{"liveChatAuthorBadgeRenderer":{"icon":{"iconType":"MODERATOR"}}}]}}}},
          {"addChatItemAction":{"item":{"liveChatPlaceholderItemRenderer":{"id":"x"}}}},{"addChatItemAction":{"item":{"liveChatViewerEngagementMessageRenderer":{"id":"w","message":{"runs":[{"text":"Welcome"}]}}}}},
          {"addChatItemAction":{"item":{"liveChatPaidMessageRenderer":{"id":"2","purchaseAmountText":{"simpleText":"₹40.00"},"authorName":{"simpleText":"@b"},"authorBadges":[{"liveChatAuthorBadgeRenderer":{"customThumbnail":{},"tooltip":"Member"}}]}}}},
          {"removeChatItemAction":{"targetItemId":"0"}}],"actionPanel":{"liveChatRestrictedParticipationRenderer":{"message":{"runs":[{"text":"Subscribers-only mode"}]}}}}}}"""))
        assertEquals(listOf("hi 😂:wave:", ""), p.lines.map { it.text }); assertEquals(listOf("Mod", "Member"), p.lines.map { it.sign }); assertEquals("₹40.00", p.lines[1].paid)
        assertEquals("NEXT", p.next); assertEquals(5_000, p.waitMs); assertEquals(setOf("0"), p.gone); assertEquals("Subscribers-only mode", p.note)
        assertNull(ExtrasParse.chat(o("{}")).next, "the stream is over")
        assertNull(ExtrasParse.chatStart(o("{}")))
    }

    @Test fun `a transcript from captions, also from a machine's that say everything twice`() {
        val l = Transcript.read("WEBVTT\nKind: captions\n\n00:00:01.000 --> 00:00:03.000 align:start\n \nhello<00:00:01.500><c> there</c>\n\n00:00:03.000 --> 00:00:03.010\nhello there\n \n\n00:00:03.010 --> 00:00:05.000\nhello there\nhow are &amp; you\n\n01:00:00.500 --> 01:00:02.000\nend")
        assertEquals(listOf(Said(1_000, "hello there"), Said(3_010, "how are & you"), Said(3_600_500, "end")), l)
        assertEquals(listOf(Said(1_000, "hello there how are & you"), Said(3_600_500, "end")), Transcript.lines(l))
    }

    @Test fun `a year out of its months`() {
        var month = "2026-11"; val m = Months(File.createTempFile("months", ".json").also { it.delete() }) { month }
        val a = Video("a", "A", "X"); val b = Video("b", "B", "Y")
        m.heard(a, 40_000); month = "2026-12"; m.heard(b, 35_000); m.heard(a, 50_000); month = "2027-01"; m.heard(b, 31_000)
        val y = Month.year(m.all, "2026")!!
        assertEquals("2026", y.key); assertEquals(3, y.times); assertEquals("a", y.top.first().video.id); assertEquals(90_000, y.top.first().ms); assertNull(Month.year(m.all, "2025"))
    }

    /** Against YouTube itself: LIVE_TESTS=1. */
    @Test fun `as YouTube answers today`() {
        assumeTrue(System.getenv("LIVE_TESTS") == "1")
        val x = Extras(OkHttpClient())
        assertNotNull(x.replayed("dQw4w9WgXcQ")).let { println("LIVE heat ${it.heat.size} x ${it.stepMs}, jump to ${it.next(0)}") }
        x.posts("UCX6OQ3DkcsbYNE6H8uQQuVA").let { f -> println("LIVE posts ${f.items.size}, more ${f.hasMore}: ${f.items.first().let { it.by + " / " + it.time + " / " + it.likes + " / " + it.pictures.size }}"); assertTrue(f.items.isNotEmpty() && f.items.first().pictures.first().startsWith("https")); println("LIVE posts, page 2: ${f.more().items.size}") }
        val id = System.getenv("LIVE_ID") ?: return
        var t = x.chat(id); println("LIVE chat starts: ${t != null}")
        repeat(2) { t?.let { k -> x.chatPage(k).let { p -> println("LIVE chat ${p.lines.size} lines, wait ${p.waitMs}, note '${p.note}'"); t = p.next }; Thread.sleep(3_000) } }
    }

    @Test fun `the search as YouTube Music answers today`() {
        assumeTrue(System.getenv("LIVE_TESTS") == "1")
        val m = MusicCatalog(OkHttpClient())
        for (q in listOf("tum hi ho", "kal ho na ho", "cigarette", "arijit singh", "gehra hua", "tum hi ho slowed", "barsaat", "main na main raha", "kesariya", "blinding lights", "channa mereya", "sad songs hindi")) {
            val p = m.searchPhone(q); val w = m.searchPlain(q); val items = p.shelves.flatMap { it.items }
            val sure = MusicParse.sure(items, q, p.meant)
            val songs = if (sure) emptyList() else m.search(p.meant.ifBlank { q }, MusicFilter.SONGS).shelves.flatMap { it.items }
            println("LIVE == $q" + (if (p.meant.isNotBlank()) " (did you mean ${p.meant})" else "") + " ${items.size} things, was: ${items.firstOrNull()?.let { it.title + " / " + it.sub + " / " + ((it as? MusicItem.Song)?.made ?: "") }}")
            MusicParse.found(items, q, p.meant, w.shelves.flatMap { it.items } + songs).take(8).forEach { i -> println("LIVE   " + if (i is MusicItem.Song) "${i.place} ${i.made} ${i.title} | ${i.sub} | ${i.video.durationSec}s ${i.plays} ${i.label}" else "${i.title} | ${i.sub}") }
        }
        m.podcasts().let { println("LIVE podcasts " + it.shelves.take(4).map { s -> s.title + " " + s.items.size }) ; val show = it.shelves.flatMap { s -> s.items }.filterIsInstance<MusicItem.Group>().first { g -> g.kind == MusicItem.Kind.PODCAST }; val o = m.open(show); println("LIVE show ${show.title}: ${o.title}, ${o.shelves.map { s -> s.title + " " + s.items.size }}, first ${o.songs.firstOrNull()?.title} ${o.songs.firstOrNull()?.durationSec}s") }
    }

    @Test fun `quick links from the short answer`() {
        val w = Links.read("abcdefghijk", """{"playerResponse":{"playabilityStatus":{"status":"OK"},"videoDetails":{"videoId":"abcdefghijk","title":"T","lengthSeconds":"268"},"streamingData":{"expiresInSeconds":"21540","adaptiveFormats":[
          {"itag":137,"url":"u1080","mimeType":"video/mp4; codecs=\"avc1.640028\"","height":1080,"fps":30},{"itag":134,"url":"u360","mimeType":"video/mp4; codecs=\"avc1.4d401e\"","height":360,"fps":30},{"itag":135,"mimeType":"video/mp4","height":480},
          {"itag":140,"url":"dub","bitrate":200000,"mimeType":"audio/mp4","audioTrack":{"audioIsDefault":false}},{"itag":251,"url":"snd","bitrate":160000,"mimeType":"audio/webm; codecs=\"opus\"","audioTrack":{"audioIsDefault":true}}]},
          "captions":{"playerCaptionsTracklistRenderer":{"captionTracks":[{"baseUrl":"https://www.youtube.com/api/timedtext?v=1&fmt=srv3","languageCode":"hi","kind":"asr","name":{"simpleText":"Hindi"}}]}}}}""", 0)!!
        assertEquals(listOf(1080, 360), w.sources.map { it.height }); assertEquals("avc1.4d401e", w.sources[1].codec); assertEquals("snd", w.audioUrl); assertEquals(268, w.video.durationSec)
        w.captions.single().let { assertTrue(it.auto); assertEquals("https://www.youtube.com/api/timedtext?v=1&fmt=vtt", it.url) }
        assertNull(Links.read("abcdefghijk", """{"playabilityStatus":{"status":"LOGIN_REQUIRED"}}""", 0)); assertNull(Links.read("other______", """{"playabilityStatus":{"status":"OK"},"videoDetails":{"videoId":"abcdefghijk"}}""", 0))
    }

    @Test fun `everything off the player's own answer`() {
        fun file(kind: String, rate: Int, more: String = "") = """{"url":"u$rate$kind","mimeType":"audio/$kind; codecs=\"x\"","bitrate":${rate}000$more}"""
        fun said(details: String, stream: String) = """{"playabilityStatus":{"status":"OK"},"videoDetails":{"videoId":"abcdefghijk","title":"T","author":"A","channelId":"UC1","shortDescription":"About it\n","viewCount":"77","lengthSeconds":"268"$details},
          "streamingData":{"expiresInSeconds":"100"$stream,"adaptiveFormats":[{"url":"p","mimeType":"video/mp4; codecs=\"avc1\"","height":720,"fps":30},${file("webm", 136)},${file("webm", 137, ""","isDrc":true""")},${file("webm", 200, ""","audioTrack":{"audioIsDefault":false}""")},${file("mp4", 130)},${file("webm", 65)},${file("webm", 49)}]},
          "storyboards":{"playerStoryboardSpecRenderer":{"spec":"https://i.ytimg.com/sb/x/storyboard3_L${'$'}L/${'$'}N.jpg?sqp=q|48#27#100#10#10#0#default#rs${'$'}A|160#90#108#5#5#2000#M${'$'}M#rs${'$'}B"}}}"""
        val w = Links.read("abcdefghijk", said("", ""), 0)!!
        assertEquals("u136webm", w.audioUrl); assertEquals("u130mp4", w.audioNormal); assertEquals("u65webm", w.audioLow); assertEquals(136, w.audioKbps)
        assertEquals("About it", w.description); assertEquals(77, w.video.views); assertEquals("https://www.youtube.com/channel/UC1", w.video.channelUrl)
        val g = assertNotNull(w.glances); assertEquals(5, g.sheets.size); assertEquals("https://i.ytimg.com/sb/x/storyboard3_L1/M4.jpg?sqp=q&sigh=rs\$B", g.sheets.last()); assertEquals(2000, g.everyMs)
        val l = Links.read("abcdefghijk", said(""","isLive":true""", ""","hlsManifestUrl":"h""""), 0)!!
        assertEquals("h", l.hls); assertTrue(l.video.live && l.sources.isEmpty() && l.audioUrl.isBlank()); assertEquals(0, l.video.durationSec)
    }

    @Test fun `what the page says beside the video`() {
        val a = ExtrasParse.about(o("""{"videoPrimaryInfoRenderer":{"x":{"accessibilityText":"like this video along with 19,606,066 other people"},"dateText":{"simpleText":"Premiered Oct 24, 2009"},"relativeDateText":{"simpleText":"17 years ago"}},
          "videoSecondaryInfoRenderer":{"owner":{"videoOwnerRenderer":{"thumbnail":{"thumbnails":[{"url":"s","width":48},{"url":"m","width":88},{"url":"l","width":176}]},"subscriberCountText":{"simpleText":"4.57M subscribers"},"badges":[{"metadataBadgeRenderer":{"style":"BADGE_STYLE_TYPE_VERIFIED"}}]}}},
          "p":[{"macroMarkersListItemRenderer":{"title":{"simpleText":"Two"},"onTap":{"watchEndpoint":{"startTimeSeconds":60}}}},{"macroMarkersListItemRenderer":{"title":{"simpleText":"One"},"onTap":{"watchEndpoint":{"startTimeSeconds":0}}}}]}"""))
        assertEquals(19_606_066, a.likes); assertEquals(4_570_000, a.subscribers); assertEquals("m", a.avatar); assertTrue(a.verified); assertEquals("17 years ago", a.uploaded); assertEquals(1256342400000, a.uploadedAt); assertEquals(listOf("One", "Two"), a.chapters.map { it.title })
        ExtrasParse.about(o("{}")).let { assertEquals(-1, it.likes); assertEquals(-1, it.subscribers); assertTrue(it.related.isEmpty()) }
    }

    @Test fun `how few requests opening a video takes`() {
        assumeTrue(System.getenv("LIVE_TESTS") == "1")
        val n = java.util.concurrent.CopyOnWriteArrayList<String>()
        val http = OkHttpClient.Builder().addInterceptor { c -> n += c.request().url.encodedPath.substringAfterLast('/'); c.proceed(c.request()) }.build()
        val x = Extras(http); val c = VideoCatalog(http, "IN", "en", x)
        val live = c.search("live news hindi", SearchFilter.VIDEOS).items.filterIsInstance<Hit.V>().firstOrNull { it.video.live }?.video?.id
        for (id in listOfNotNull("dQw4w9WgXcQ", "lYBUbBu4W08", "LXb3EKWsInQ", live)) {
            n.clear(); val t = System.nanoTime(); val r = runCatching { c.watch(id) }; val ms = (System.nanoTime() - t) / 1_000_000; runCatching { x.replayed(id) }
            println("LIVE $id ${ms}ms $n " + r.fold({ w -> "${w.video.copy(thumb = w.video.thumb.takeLast(30), channelAvatar = w.video.channelAvatar.take(20))} likes ${w.likes} subs ${w.subscribers} tops ${w.sources.take(2).map { "${it.height} ${it.codec} ${it.fps}" }} sound ${w.audioKbps} ${w.audioMime} n ${w.audioNormal.isNotBlank()} rel ${w.related.size} ${w.related.firstOrNull()?.let { it.title + "/" + it.channel + "/" + it.durationSec + "/" + it.views }} ch ${w.chapters.size} cap ${w.captions.size} hls ${w.hls.isNotBlank()} gl ${w.glances?.let { "${it.sheets.size} ${it.width}" }} desc ${w.description.take(30)}" }, { it.toString() }))
        }
    }

    @Test fun `how much sooner the short way is`() {
        assumeTrue(System.getenv("LIVE_TESTS") == "1")
        val c = VideoCatalog(com.keval.music.core.YouTubeApi.defaultClient(), "IN", "en")
        c.search("trailer hindi", SearchFilter.VIDEOS).items.filterIsInstance<Hit.V>().take(5).forEach { h -> val id = h.video.id
            fun <T> t(n: String, f: () -> T) { val a = System.nanoTime(); val r = runCatching(f); println("LIVE $id $n ${(System.nanoTime() - a) / 1_000_000}ms " + r.fold({ x -> (x as Watch).let { w -> "${w.sources.size} sizes, sound ${w.audioUrl.isNotBlank()}, ${w.captions.size} captions" } }, { it.message })) }
            t("short") { c.links(id) }; t("long") { c.watch(id) } }
    }

    @Test fun `YouTube's refusal is told apart from a video that needs a sign in`() {
        assertTrue(RefusedException.means(Exception("Couldn't open", Exception("YouTube probably temporarily blocked anonymous watch access with this IP, got error LOGIN_REQUIRED"))))
        assertTrue(RefusedException.means("""{"playabilityStatus":{"status":"LOGIN_REQUIRED","reason":"Sign in to confirm you’re not a bot"}}"""))
        assertEquals(false, RefusedException.means("""{"playabilityStatus":{"status":"LOGIN_REQUIRED","reason":"Sign in to confirm your age"}}""")); assertEquals(false, RefusedException.means(java.io.IOException("timeout")))
    }
}
