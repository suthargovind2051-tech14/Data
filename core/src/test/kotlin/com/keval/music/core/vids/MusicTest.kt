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
    private fun found(card: String, vararg rows: String) = MusicParse.found(MusicParse.page(Json.parseToJsonElement("""{"contents":[$card,${rows.joinToString(",")}]}""") as JsonObject).shelves.flatMap { it.items })

    /** As YouTube Music answered "gehra hua" on 26 December 2026: its music video on top, the song itself below. */
    @Test fun `a search has the song on top, other versions beside it, then the rest in order`() {
        val l = found(
            card("vid________", "Gehra Hua", "Video • Arijit Singh, Armaan Khan • 422M views • 3:51", "OMV", one("mix________", "Gehra Hua (Slowed + Reverb)", "SR Lofi • 175K views • 4:26", "UGC") + "," + one("cov________", "Gehra Hua - Female Acoustic", "Shruti • 2:34", "UGC")),
            row("vocals_____", "Gehra Hua - Vocals Only", "Song • Arijit Singh", "ATV"), row("song_______", "Gehra Hua (From 'Dhurandhar')", "Song • Shashwat Sachdev & Arijit Singh", "ATV"), row("up_________", "Gehra Hua lyrics", "Video • Somebody • 3.2M views", "UGC"), row("ep_________", "A talk", "Episode • Feb 14 • Somebody", "PODCAST_EPISODE"),
        ).map { it as MusicItem.Song }
        assertEquals(listOf("song", "mix", "cov", "vid", "vocals", "up"), l.map { it.video.id.trimEnd('_') })
        assertEquals(listOf(MusicItem.Place.CARD, MusicItem.Place.MORE, MusicItem.Place.MORE, MusicItem.Place.LIST, MusicItem.Place.LIST, MusicItem.Place.LIST), l.map { it.place })
        assertEquals(listOf("", "Remix", "Cover", "", "", ""), l.map { it.label })
        assertEquals(listOf(MusicItem.Made.SONG, MusicItem.Made.UPLOAD, MusicItem.Made.UPLOAD, MusicItem.Made.VIDEO, MusicItem.Made.SONG, MusicItem.Made.UPLOAD), l.map { it.made })
        assertEquals("Shashwat Sachdev & Arijit Singh", l[0].sub)
    }

    @Test fun `a search keeps YouTube Music's own top when that's a song, or when there's no song`() {
        val a = found(card("song_______", "Gehra Hua", "Song • Arijit Singh", "ATV", one("mix________", "Gehra Hua Remix", "X", "UGC")), row("other______", "Gehra Hua", "Song • DJ Sharma", "ATV"))
        assertEquals("song_______", (a[0] as MusicItem.Song).video.id)
        val b = found(card("vid________", "My holiday", "Video • Me", "UGC", one("mix________", "My holiday Remix", "X", "UGC")), row("other______", "Something else", "Song • Y", "ATV"))
        assertEquals("vid________", (b[0] as MusicItem.Song).video.id); assertEquals(MusicItem.Place.CARD, (b[0] as MusicItem.Song).place)
    }

    /** "tum hi ho", 26 December 2026. */
    @Test fun `an episode on top gives way to the song of that name`() {
        val top = """{"musicCardShelfRenderer":{"title":{"runs":[{"text":"Tum Hi Ho","navigationEndpoint":{"browseEndpoint":{"browseId":"MPEDUmqb9KENgmk"}}}]},"subtitle":{"runs":[{"text":"Episode • Apr 4, 2013 • Arijit Singh"}]},"buttons":[{"buttonRenderer":{"command":{"watchEndpoint":{"videoId":"Umqb9KENgmk"}}}}],"contents":[${one("slow_______", "Tum Hi Ho (Slowed)", "X", "UGC")}]}}"""
        val l = found(top, row("song_______", "Tum Hi Ho", "Song • Arijit Singh", "ATV")).map { it as MusicItem.Song }
        assertEquals(listOf("song_______", "slow_______", "Umqb9KENgmk"), l.map { it.video.id }); assertEquals("Arijit Singh", l[2].sub)
        assertEquals("Umqb9KENgmk", (found(top, row("other______", "Else", "Song • Y", "ATV"))[0] as MusicItem.Song).video.id)
    }
}
