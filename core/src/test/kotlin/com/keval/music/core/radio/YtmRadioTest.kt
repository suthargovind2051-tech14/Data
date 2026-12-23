package com.keval.music.core.radio

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import com.keval.music.core.yt.YtSite
import com.keval.music.core.yt.YtWeb
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class YtmRadioTest {
    @Test fun asksForTheSongsRadioThenItsNextPage() {
        val server = MockWebServer()
        val first = javaClass.getResource("/radio/radio_first.json")!!.readText()
        server.enqueue(MockResponse().setBody(first.replaceFirst("{", """{"responseContext":{"visitorData":"VIS"},""")))
        server.enqueue(MockResponse().setBody(javaClass.getResource("/radio/radio_more.json")!!.readText()))
        server.start()
        try {
            val radio = YtmRadio(OkHttpClient(), base = server.url("/").toString().trimEnd('/'))
            val page = radio.start("BddP6PYo2gs")
            val r1 = server.takeRequest()
            assertEquals("/youtubei/v1/next?prettyPrint=false", r1.path)
            assertNull(r1.getHeader("Cookie"), "signed out: the general radio")
            val body = Json.parseToJsonElement(r1.body.readUtf8()).jsonObject
            assertEquals("RDAMVMBddP6PYo2gs", body["playlistId"]!!.jsonPrimitive.content)
            assertEquals("WEB_REMIX", body["context"]!!.jsonObject["client"]!!.jsonObject["clientName"]!!.jsonPrimitive.content)
            radio.more(page.next!!)
            val r2 = server.takeRequest()
            assertEquals(page.next, Json.parseToJsonElement(r2.body.readUtf8()).jsonObject["continuation"]!!.jsonPrimitive.content)
            assertEquals("VIS", r2.getHeader("X-Goog-Visitor-Id"))
        } finally { server.shutdown() }
    }

    @Test fun signedInTheRadioIsAskedAsYou() {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody(javaClass.getResource("/radio/radio_first.json")!!.readText()))
        server.start()
        try {
            val base = server.url("/").toString().trimEnd('/')
            val web = YtWeb(OkHttpClient(), YtSite.MUSIC, { "SAPISID=abc; SID=xyz" }, clock = { 1_700_000_000_000 }, base = base)
            val radio = YtmRadio(OkHttpClient(), account = { web }, base = base)
            val page = radio.start("BddP6PYo2gs")
            val r = server.takeRequest()
            assertEquals("SAPISID=abc; SID=xyz", r.getHeader("Cookie"), "signed in: personalised radio")
            assertTrue(r.getHeader("Authorization")!!.startsWith("SAPISIDHASH 1700000000_"))
            assertEquals("RDAMVMBddP6PYo2gs", Json.parseToJsonElement(r.body.readUtf8()).jsonObject["playlistId"]!!.jsonPrimitive.content)
            assertTrue(page.songs.isNotEmpty())
        } finally { server.shutdown() }
    }
}
