package com.keval.music.core.radio

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class RadioParseTest {
    private fun fixture(name: String): JsonObject = Json.parseToJsonElement(javaClass.getResource("/radio/$name")!!.readText()).jsonObject

    @Test fun readsTheFirstPageOfARealRadio() {
        val page = RadioParse.page(fixture("radio_first.json"))
        assertEquals(25, page.songs.size)
        assertEquals("BddP6PYo2gs", page.songs.first().videoId)
        assertNotNull(page.next, "there's a next page")
        val byId = page.songs.associateBy { it.videoId }
        assertEquals("Kesariya", byId["BddP6PYo2gs"]!!.title)
        assertEquals("Kudmayi", byId["3qpxJEp4Ec4"]!!.title)
        assertEquals("Tum Ho Toh", byId["8SYPKQMW_2Q"]!!.title)
        assertEquals("Pasoori", byId["5Eqb_-j3FDA"]!!.title)
        assertEquals("Chammak Challo", byId["oAVhUAaVCVQ"]!!.title)
        assertEquals("Heeriye", byId["RLzC55ai0eo"]!!.title)
        assertEquals("Sajni", byId["k3g_WjLCsXM"]!!.title)
        assertEquals("Maan Meri Jaan", byId["VuG7ge_8I2Y"]!!.title)
        assertTrue(page.songs.all { it.durationSec > 0 }, "every song has its length")
    }

    @Test fun readsTheNextPage() {
        val page = RadioParse.page(fixture("radio_more.json"))
        assertTrue(page.songs.size >= 45)
        assertNotNull(page.next)
    }

    @Test fun prefersTheSongVersionOverItsVideo() {
        val o = Json.parseToJsonElement(
            """{"playlistPanelVideoWrapperRenderer":{
              "primaryRenderer":{"playlistPanelVideoRenderer":{"videoId":"VIDEO000001","title":{"runs":[{"text":"Kesariya (Official Video) | Brahmastra"}]},
                "longBylineText":{"runs":[{"text":"Sony Music India"}]},"lengthText":{"runs":[{"text":"4:28"}]},
                "navigationEndpoint":{"watchEndpoint":{"watchEndpointMusicSupportedConfigs":{"watchEndpointMusicConfig":{"musicVideoType":"MUSIC_VIDEO_TYPE_OMV"}}}}}},
              "counterpart":[{"counterpartRenderer":{"playlistPanelVideoRenderer":{"videoId":"SONG0000001","title":{"runs":[{"text":"Kesariya (From \"Brahmastra\")"}]},
                "longBylineText":{"runs":[{"text":"Pritam, Arijit Singh"},{"text":" • "},{"text":"Brahmastra"},{"text":" • "},{"text":"2022"}]},"lengthText":{"runs":[{"text":"4:28"}]},
                "navigationEndpoint":{"watchEndpoint":{"watchEndpointMusicSupportedConfigs":{"watchEndpointMusicConfig":{"musicVideoType":"MUSIC_VIDEO_TYPE_ATV"}}}}}}}]}}""",
        ).jsonObject
        val t = RadioParse.item(o)!!
        assertEquals("SONG0000001", t.videoId)
        assertEquals("Pritam, Arijit Singh", t.artist)
        assertEquals(268L, t.durationSec)
        assertEquals("kesariya", TitleClean.key(t.title), "the song and its video are one song")
    }
}
