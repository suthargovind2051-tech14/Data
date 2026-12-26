package com.keval.music.core.vids

import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNull

class SponsorsTest {
    private fun part(from: Any, to: Any, votes: Int = 3, length: Int = 600, category: String = "sponsor", action: String = "skip") = """{"category":"$category","actionType":"$action","segment":[$from,$to],"videoDuration":$length,"votes":$votes}"""
    private fun list(vararg p: String, id: String = "dQw4w9WgXcQ") = """[{"videoID":"aaaaaaaaaaa","segments":[${part(1, 99)}]},{"videoID":"$id","segments":[${p.joinToString(",")}]}]"""
    private fun read(json: String, sec: Long = 600) = Sponsors.read(json, "dQw4w9WgXcQ", sec)

    @Test fun onlyThisVideosParts() {
        assertEquals(listOf(Skip(10_500, 40_000), Skip(100_000, 130_000)), read(list(part(100, 130), part(10.5, 40))))
        assertEquals(emptyList(), read(list(part(1, 50), id = "bbbbbbbbbbb")))
        assertEquals(listOf(Skip(10_000, 60_000)), read(list(part(10, 40), part(39, 60), part(12, 20))), "parts that overlap are one")
    }

    @Test fun whatIsntToBeTrusted() {
        assertEquals(emptyList(), read(list(part(10, 40, votes = -1), part(50, 60, category = "intro"), part(50, 60, action = "mute"), part(70, 71), part(200, 230, length = 500))))
        assertEquals(emptyList(), read(list(part(0, 590))), "nearly all of it")
        assertEquals(listOf(Skip(580_000, 600_000)), read(list(part(580, 640))), "never beyond the end")
        listOf("", "{}", "[]", "[1]", """[{"videoID":"dQw4w9WgXcQ"}]""", """[{"videoID":"dQw4w9WgXcQ","segments":[{"category":"sponsor","segment":["a",2]}]}]""").forEach { assertEquals(emptyList(), read(it), it) }
    }

    @Test fun theListNeverHearsWhichVideo() {
        val s = MockWebServer(); s.start()
        try {
            val api = Sponsors(OkHttpClient(), s.url("/").toString().trimEnd('/'))
            s.enqueue(MockResponse().setBody(list(part(10, 40)))); s.enqueue(MockResponse().setResponseCode(404)); s.enqueue(MockResponse().setResponseCode(500))
            assertEquals(listOf(Skip(10_000, 40_000)), api.of("dQw4w9WgXcQ", 600))
            val asked = s.takeRequest().path!!
            assertEquals(false, "dQw4w9WgXcQ" in asked); assertEquals("/api/skipSegments/${Sponsors.prefix("dQw4w9WgXcQ")}", asked.substringBefore('?')); assertEquals(4, Sponsors.prefix("dQw4w9WgXcQ").length)
            assertEquals(emptyList(), api.of("dQw4w9WgXcQ", 600)); assertFails { api.of("dQw4w9WgXcQ", 600) }
        } finally { s.shutdown() }
    }

    @Test fun thePictureOfAMoment() {
        val g = Glances(listOf("a", "b"), 160, 90, 5, 5, 40, 2_000)
        assertEquals(Glances.At("a", 0, 0), g.at(0)); assertEquals(Glances.At("a", 160, 90), g.at(12_500)); assertEquals(Glances.At("b", 0, 0), g.at(50_000))
        assertEquals(g.at(78_000), g.at(9_999_999), "the last one stays"); assertNull(g.copy(everyMs = 0).at(5)); assertNull(g.copy(sheets = listOf("a")).at(60_000))
        assertEquals(320, Glances.pick(listOf(g, g.copy(width = 320), g.copy(width = 48), g.copy(width = 640)))!!.width); assertNull(Glances.pick(emptyList()))
    }
}
