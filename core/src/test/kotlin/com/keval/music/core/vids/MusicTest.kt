package com.keval.music.core.vids

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MusicTest {
    private fun art(n: String) = """{"musicThumbnailRenderer":{"thumbnail":{"thumbnails":[{"url":"https://lh3.googleusercontent.com/$n=w60-h60-l90-rj","width":60,"height":60}]}}}"""
    private fun run(t: String, page: String = "", id: String = "") = if (page.isEmpty()) """{"text":"$t"}""" else
        """{"text":"$t","navigationEndpoint":{"browseEndpoint":{"browseId":"$id","browseEndpointContextSupportedConfigs":{"browseEndpointContextMusicConfig":{"pageType":"$page"}}}}}"""
    private fun col(vararg runs: String) = """{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[${runs.joinToString(",")}]}}}"""
    private fun song(id: String, title: String, by: String, len: String = "5:22") = """{"musicResponsiveListItemRenderer":{"thumbnail":${art(id)},"playlistItemData":{"videoId":"$id"},
        "flexColumns":[${col(run(title))},${col(run("Song"), run(" • "), run(by, "MUSIC_PAGE_TYPE_ARTIST", "UCx"), run(" • "), run(len))}]}}"""
    private fun card(id: String, title: String, sub: String, type: String) = """{"musicTwoRowItemRenderer":{"title":{"runs":[{"text":"$title"}]},"subtitle":{"runs":[{"text":"$sub"}]},"thumbnailRenderer":${art(id)},
        "navigationEndpoint":{"browseEndpoint":{"browseId":"$id","params":"P","browseEndpointContextSupportedConfigs":{"browseEndpointContextMusicConfig":{"pageType":"$type"}}}}}}"""
    private fun shelf(title: String, vararg items: String) = """{"musicCarouselShelfRenderer":{"header":{"musicCarouselShelfBasicHeaderRenderer":{"title":{"runs":[{"text":"$title"}]}}},"contents":[${items.joinToString(",")}]}}"""
    private fun parse(s: String) = MusicParse.page(Json.parseToJsonElement(s) as JsonObject)

    @Test fun `home has its rows, moods and next page, without podcasts`() {
        val chip = { n: String -> """{"chipCloudChipRenderer":{"text":{"runs":[{"text":"$n"}]},"navigationEndpoint":{"browseEndpoint":{"browseId":"FEmusic_home","params":"$n!"}}}}""" }
        val p = parse("""{"chips":[${chip("Podcasts")},${chip("Romance")}],"contents":[
            ${shelf("Quick picks", song("aaaaaaaaaaa", "Kal Ho Naa Ho", "Sonu Nigam"), song("bbbbbbbbbbb", "Pretty Woman", "Shankar Mahadevan"))},
            ${shelf("Charts", card("VLPL1", "Trending 20", "Chart", "MUSIC_PAGE_TYPE_PLAYLIST"), card("MPSPx", "A talk", "Podcast", "MUSIC_PAGE_TYPE_PODCAST_SHOW_DETAIL_PAGE"), card("UCme", "Arijit Singh", "6M", "MUSIC_PAGE_TYPE_ARTIST"))}],
            "continuations":[{"nextContinuationData":{"continuation":"NEXT"}}]}""")
        assertEquals(listOf("Romance"), p.moods.map { it.title })
        assertEquals(listOf("Quick picks", "Charts"), p.shelves.map { it.title })
        assertTrue(p.shelves[0].rows); assertFalse(p.shelves[1].rows)
        val s = p.shelves[0].songs[0]
        assertEquals("Kal Ho Naa Ho|Sonu Nigam|322", "${s.title}|${s.channel}|${s.durationSec}")
        assertTrue("w544" in s.thumb, s.thumb)
        assertEquals(listOf("Trending 20", "Arijit Singh"), p.shelves[1].items.map { it.title })
        assertEquals(listOf(MusicItem.Kind.PLAYLIST, MusicItem.Kind.ARTIST), p.shelves[1].items.map { (it as MusicItem.Group).kind })
        assertEquals("NEXT", p.next)
    }

    private class Net(val answer: (String, String) -> String) : Interceptor {
        val asked = ArrayList<String>()
        override fun intercept(chain: Interceptor.Chain): Response {
            val r = chain.request(); val b = Buffer().also { r.body!!.writeTo(it) }.readUtf8()
            asked += b
            return Response.Builder().request(r).protocol(Protocol.HTTP_1_1).code(200).message("ok").body(answer(r.url.encodedPath, b).toResponseBody("application/json".toMediaType())).build()
        }
    }
    private fun catalog(net: Net) = MusicCatalog(OkHttpClient.Builder().addInterceptor(net).build())

    @Test fun `an album's songs get its cover and singer`() {
        val row = """{"musicResponsiveListItemRenderer":{"playlistItemData":{"videoId":"aaaaaaaaaaa"},"flexColumns":[${col(run("Darshan"))},${col()}],"fixedColumns":[{"musicResponsiveListItemFixedColumnRenderer":{"text":{"runs":[{"text":"3:10"}]}}}]}}"""
        val net = Net { _, _ -> """{"h":{"musicResponsiveHeaderRenderer":{"title":{"runs":[{"text":"Tera Sai"}]},"straplineTextOne":{"runs":[{"text":"Sonu Nigam"}]},"subtitle":{"runs":[{"text":"Single"}]},"thumbnail":${art("cover")}}},
            "c":{"musicShelfRenderer":{"contents":[$row]}}}""" }
        val p = catalog(net).open(MusicItem.Group("MPREb_1", "Tera Sai"))
        val v = p.songs.single()
        assertEquals("Darshan|Sonu Nigam|190", "${v.title}|${v.channel}|${v.durationSec}")
        assertTrue("cover" in v.thumb)
        assertEquals("Tera Sai", p.title)
    }

    @Test fun `charts are asked for this country, signed out without an account`() {
        val net = Net { _, _ -> "{}" }
        catalog(net).open(MusicItem.Group(MusicCatalog.CHARTS, "Charts"))
        assertTrue("\"selectedValues\":[\"IN\"]" in net.asked.single(), net.asked.single())
        assertEquals(emptyList<MusicShelf>(), catalog(net).library())
        assertEquals(1, net.asked.size)
    }

    private fun v(id: String) = Video(id, id)

    @Test fun `a song's list goes on as a radio and plays next what you ask`() {
        val up = UpNext().open(v("a")).inMix(listOf(v("a"), v("b"), v("c"), v("d")), "Album", MusicCatalog.RADIO + "a")
        assertTrue(up.song)
        assertEquals(listOf("a", "x", "b", "c", "d"), up.after(v("x")).queue.map { it.id })
        assertEquals(listOf("a", "d", "b", "c"), up.after(v("d")).queue.map { it.id })
        val on = up.open(v("b"))
        assertTrue(on.song)
        val mixed = on.shuffled()
        assertEquals(listOf("a", "b"), mixed.queue.take(2).map { it.id })
        assertEquals(setOf("c", "d"), mixed.left.map { it.id }.toSet())
        assertEquals("e", on.inMix(listOf(v("b"), v("e")), "Album", on.mix).queue.last().id)
        // A video picked elsewhere is a video again.
        assertFalse(on.open(v("z")).song)
    }

    @Test fun `a song and its music video take each other's place, and a song's list ends without videos`() {
        val up = UpNext().open(v("a")).inMix(listOf(v("a"), v("b")), "", MusicCatalog.RADIO + "a").suggest(listOf(v("z")))
        val seen = up.swap("a", v("film"))
        assertEquals("film", seen.current?.id)
        assertEquals(listOf("film", "b"), seen.queue.map { it.id })
        assertTrue(seen.song)
        assertEquals(listOf("a", "b"), seen.swap("film", v("a")).queue.map { it.id })
        assertEquals(null, up.open(v("b")).next()?.id)
    }

    @Test fun `what YouTube Music suggests while you type`() {
        val r = Json.parseToJsonElement("""{"contents":[{"searchSuggestionsSectionRenderer":{"contents":[
            {"searchSuggestionRenderer":{"suggestion":{"runs":[{"text":"kal ho"},{"text":" na ho"}]}}},
            {"historySuggestionRenderer":{"suggestion":{"runs":[{"text":"kal ho naa ho lofi"}]}}},
            {"searchSuggestionRenderer":{"suggestion":{"runs":[{"text":"kal ho na ho"}]}}}]}}]}""") as JsonObject
        assertEquals(listOf("kal ho naa ho lofi", "kal ho na ho"), MusicParse.suggestions(r))
        assertEquals(emptyList<String>(), MusicParse.suggestions(JsonObject(emptyMap())))
    }

    @Test fun `the rest of a row is behind its More button`() {
        val p = parse("""{"contents":[{"musicCarouselShelfRenderer":{"header":{"musicCarouselShelfBasicHeaderRenderer":{"title":{"runs":[{"text":"New albums"}]},
            "moreContentButton":{"buttonRenderer":{"navigationEndpoint":{"browseEndpoint":{"browseId":"FEmusic_new_releases_albums","params":"Q"}}}}}},
            "contents":[${card("MPRE1", "An album", "Album", "MUSIC_PAGE_TYPE_ALBUM")}]}},${shelf("Plain", card("MPRE2", "Another", "Album", "MUSIC_PAGE_TYPE_ALBUM"))}]}""")
        assertEquals("FEmusic_new_releases_albums|New albums|Q", p.shelves[0].more!!.let { "${it.id}|${it.title}|${it.params}" })
        assertEquals(null, p.shelves[1].more)
    }

    private fun row(id: String, title: String, by: String, type: String) = """{"itemSectionRenderer":{"contents":[${one(id, title, by, type)}]}}"""
    private fun one(id: String, title: String, by: String, type: String) = """{"musicResponsiveListItemRenderer":{"playlistItemData":{"videoId":"$id"},"overlay":{"x":{"watchEndpoint":{"videoId":"$id","watchEndpointMusicSupportedConfigs":{"watchEndpointMusicConfig":{"musicVideoType":"MUSIC_VIDEO_TYPE_$type"}}}}},
        "flexColumns":[{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"$title"}]}}},{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[${by.split(" • ").joinToString(""",{"text":" • "},""") { """{"text":"$it"}""" }}]}}}]}}"""
    private fun card(id: String, title: String, sub: String, type: String, more: String) = """{"musicCardShelfRenderer":{"title":{"runs":[{"text":"$title","navigationEndpoint":{"watchEndpoint":{"videoId":"$id","watchEndpointMusicSupportedConfigs":{"watchEndpointMusicConfig":{"musicVideoType":"MUSIC_VIDEO_TYPE_$type"}}}}}]},"subtitle":{"runs":[{"text":"$sub"}]},"contents":[{"messageRenderer":{"text":{"runs":[{"text":"More from YouTube"}]}}},$more]}}"""
    private fun items(json: String) = MusicParse.page(Json.parseToJsonElement("""{"contents":[$json]}""") as JsonObject).shelves.flatMap { it.items }
    private fun names(l: List<MusicItem>) = l.map { (it as? MusicItem.Song)?.video?.id?.trimEnd('_') ?: it.title }
    private fun singer(name: String, vararg songs: String) = """{"musicCardShelfRenderer":{"title":{"runs":[{"text":"$name","navigationEndpoint":{"browseEndpoint":{"browseId":"UCx"}}}]},"subtitle":{"runs":[{"text":"Artist"}]},"contents":[${songs.joinToString(",")}]}}"""
    private fun rel(id: String, title: String, by: String, plays: String) = row(id.padEnd(11, '_'), title, "Song • $by • $plays", "ATV")

    // As the phone app gets it.
    private fun tap(id: String, made: String) = """"onTap":{"innertubeCommand":{"watchEndpoint":{"videoId":"${id.padEnd(11, '_')}","x":{"musicVideoType":"MUSIC_VIDEO_TYPE_$made"}}}}"""
    private fun open(id: String) = """"onTap":{"innertubeCommand":{"browseEndpoint":{"browseId":"$id"}}},"nowPlayingItem":{"videoId":"${id.removePrefix("MPED").padEnd(11, '_')}"}"""
    private fun data(title: String, sub: String, tap: String, badge: String = "") = """{"title":"$title","subtitle":"$sub","thumbnail":{"image":{"sources":[{"url":"https://yt3.googleusercontent.com/$title=w60-h60-l90-rj"},{"url":"https://yt3.googleusercontent.com/$title=w120-h120-l90-rj"}]}},$tap${if (badge.isBlank()) "" else ""","subcategoryBadge":{"textContent":"$badge"}"""}}"""
    private fun phone(top: String, more: List<String>, vararg rows: String, meant: String = "") = MusicParse.phone(Json.parseToJsonElement("""{"contents":[${if (meant.isBlank()) "" else """{"didYouMeanRenderer":{"correctedQuery":{"runs":[{"text":"$meant"}]}}},"""}
        {"elementRenderer":{"model":{"musicTopResultCardShelfModel":{"shelfData":{"undercardHeader":{"content":"MORE FROM YOUTUBE"},"cardItems":[{"headerData":$top${more.joinToString("") { """},{"listItemData":$it""" }}}]}}}}}
        ${rows.joinToString("") { """,{"elementRenderer":{"model":{"musicListItemWrapperModel":{"musicListItemData":$it}}}}""" }}]}""") as JsonObject)
    private fun MusicPage.all() = shelves.flatMap { it.items }
    private val slowed = data("Tum Hi Ho (Slowed + Reverb)", "Vansh Lofi • 5:16", tap("slow", "UGC"), "REMIX")

    /** The owner's screenshots of 26 December 2026: "Search results difference from yt music i need same". */
    @Test fun `tum hi ho as in the app, never a cover nobody plays`() {
        val p = phone(data("Tum Hi Ho", "Episode • Mar 23, 2013 • Arijit Singh", open("MPEDofficial")), listOf(slowed, data("Tum Hi Ho - Live by Arijit Singh", "Aap Ki Farmaish • 2:50", tap("live", "UGC"), "LIVE")),
            data("AGAR TUM SAATH HO", "Song • Arijit Singh & Alka Yagnik", tap("agar", "ATV")), data("Tum Hi Ho", "Song • Arijit Singh", tap("arijit", "ATV")), data("Tum Hi Ho", "Song • Mohammed Irfan", tap("irfan", "ATV")))
        val l = MusicParse.found(p.all(), "tum hi ho", p.meant, items(rel("irfan", "Tum Hi Ho", "Mohammed Irfan", "2M plays") + "," + rel("arijit", "Tum Hi Ho", "Arijit Singh", "1.3B plays")))
        assertEquals(listOf("arijit", "slow", "live", "agar", "official", "irfan"), names(l)); val s = l.map { it as MusicItem.Song }
        assertEquals("1.3B plays", s[0].plays); assertEquals(MusicItem.Place.CARD, s[0].place); assertEquals(listOf("Remix", "Live"), s.subList(1, 3).map { it.label }); assertEquals(316, s[1].video.durationSec)
        assertEquals(MusicItem.Made.EPISODE, s[4].made); assertEquals("Arijit Singh", s[4].sub); assertTrue("=w544-h544" in s[3].art)
        assertEquals(false, MusicParse.sure(p.all(), "tum hi ho"))
    }

    @Test fun `the spelling YouTube Music means counts as much as the one that was typed`() {
        val p = phone(data("Kal Ho Naa Ho (Original Motion Picture Soundtrack)", "Album • Shankar Ehsaan Loy", open("MPREkal")), emptyList(), data("Kal Ho Naa Ho Full Video", "Video • Shreya Ghoshal & Sonu Nigam", tap("full", "OMV")), data("Kal Ho Na Ho Violin", "Song • Sonu Singh KDM", tap("violin", "ATV")), meant = "kal ho naa ho")
        val l = MusicParse.found(p.all(), "kal ho na ho", p.meant, items(rel("nobody", "Kal Ho Na Ho", "Kamran Bari", "237 plays") + "," + rel("real", "Kal Ho Naa Ho", "Shankar Ehsaan Loy & Sonu Nigam", "595M plays")))
        assertEquals(listOf("real", "Kal Ho Naa Ho (Original Motion Picture Soundtrack)", "full", "violin"), names(l)); assertEquals("kal ho naa ho", p.meant)
    }

    @Test fun `the song of the video on top, by the same singer`() {
        val p = phone(data("Cigarette", "Video • Mr. Doss & Farhan Khan • 3:41", tap("vid", "OMV")), emptyList(), data("Cigarettes After Sex", "Artist • 78.9M monthly audience", open("UCcas")), data("CIGARETTE | Legacy", "Video • Farhan Khan", tap("legacy", "OMV")))
        val others = items(rel("tsew", "Cigarette", "Tsew The Kid", "11M plays") + "," + rel("farhan", "Cigarette", "Farhan Khan & Mr Doss", "9.9M plays"))
        assertEquals(listOf("farhan", "Cigarettes After Sex", "vid", "legacy"), names(MusicParse.found(p.all(), "cigarette", "", others)))
        // Not when hardly anybody plays theirs.
        assertEquals("tsew", names(MusicParse.found(p.all(), "cigarette", "", items(rel("tsew", "Cigarette", "Tsew The Kid", "11M plays") + "," + rel("farhan", "Cigarette", "Farhan Khan", "900 plays")))).first())
    }

    @Test fun `what stands on top already stays, a song or the singer`() {
        val song = phone(data("Barsaat", "Song • Banjaare & Roni • 3:06 • 473M plays", tap("barsaat", "ATV")), listOf(slowed), data("Barsaat", "Song • Hasan", tap("hasan", "ATV")))
        assertTrue(MusicParse.sure(song.all(), "barsaat")); assertEquals(song.all(), MusicParse.found(song.all(), "barsaat", "", items(rel("hasan", "Barsaat", "Hasan", "900M plays"))))
        val singer = phone(data("Arijit Singh", "689M monthly audience", open("UCarijit")), listOf(data("Zaalima", "Song • 1.2B plays", tap("zaalima", "ATV"))), data("Tum Hi Ho", "Song • Arijit Singh", tap("tum", "ATV")))
        assertTrue(MusicParse.sure(singer.all(), "arijit singh")); val l = MusicParse.found(singer.all(), "arijit singh"); assertEquals(listOf("Arijit Singh", "zaalima", "tum"), names(l)); assertEquals("Arijit Singh", (l[1] as MusicItem.Song).sub)
        assertEquals(listOf("slow", "tum"), names(MusicParse.found(phone(slowed, emptyList(), data("Tum Hi Ho", "Song • Arijit Singh", tap("tum", "ATV"))).all(), "tum hi ho slowed", "", items(rel("nobody", "Tum Hi Ho (Slowed)", "X", "400 plays")))))
        assertEquals(emptyList<MusicItem>(), MusicParse.found(emptyList(), "x")); assertTrue(MusicParse.phone(JsonObject(emptyMap())).empty)
    }

    @Test fun `podcasts only where they belong`() {
        val j = Json.parseToJsonElement("""{"contents":[{"musicCarouselShelfRenderer":{"header":{"h":{"title":{"runs":[{"text":"Popular shows"}]}}},"contents":[{"musicTwoRowItemRenderer":{"title":{"runs":[{"text":"A show"}]},"subtitle":{"runs":[{"text":"Somebody"}]},"navigationEndpoint":{"browseEndpoint":{"browseId":"MPSPPL1"}}}}]}},
            {"musicCarouselShelfRenderer":{"header":{"h":{"title":{"runs":[{"text":"Popular episodes"}]}}},"contents":[{"musicMultiRowListItemRenderer":{"onTap":{"watchEndpoint":{"videoId":"episode____"}},"title":{"runs":[{"text":"One"}]},"subtitle":{"runs":[{"text":"257K views"},{"text":" • "}]},"playbackProgress":{"musicPlaybackProgressRenderer":{"durationText":{"runs":[{"text":" • "},{"text":"1 hr 12 min"}]}}}}}]}}]}""") as JsonObject
        val p = MusicParse.page(j, podcasts = true)
        assertEquals(MusicItem.Kind.PODCAST, (p.shelves[0].items[0] as MusicItem.Group).kind)
        (p.shelves[1].items[0] as MusicItem.Song).let { assertEquals(4_320, it.video.durationSec); assertEquals("257K views · 1 hr 12 min", it.plays) }
        assertTrue(MusicParse.page(j).shelves.isEmpty())
    }
}
