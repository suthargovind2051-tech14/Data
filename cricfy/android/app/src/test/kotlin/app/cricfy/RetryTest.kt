package app.cricfy

import app.cricfy.data.Net
import app.cricfy.data.Offline
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.*
import org.junit.Test
import java.net.InetSocketAddress

class RetryTest {
    /** The answer gets lost on the way. Sending the same thing again must carry the same key, and a different thing a new one. */
    @Test fun aLostAnswerNeverDoesItTwice() {
        val keys = mutableListOf<String>(); val tokens = mutableListOf<String?>(); var lose = true
        val s = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply { createContext("/") { x -> keys += x.requestHeaders.getFirst("Idempotency-Key"); tokens += x.requestHeaders.getFirst("Authorization"); x.requestBody.readBytes(); if (lose) x.close() else { val b = """{"ok":true}""".toByteArray(); x.sendResponseHeaders(200, b.size.toLong()); x.responseBody.use { it.write(b) } } }; start() }
        try {
            val base = "http://127.0.0.1:${s.address.port}/v1/"; val net = Net({ "secret" }) { "" }; net.use(base); val api = net.api(base); val a = buildJsonObject { put("x", 1) }; val b = buildJsonObject { put("x", 2) }
            runBlocking { assertTrue(runCatching { api.read(a) }.exceptionOrNull() is Offline); lose = false; api.read(a); api.read(a); api.read(b) }
            val k = keys.distinct(); assertEquals(3, k.size); assertEquals(keys[0], keys[keys.size - 3]); assertTrue(tokens.all { it == "Bearer secret" })
            // Another address never gets the login.
            tokens.clear(); net.http.newCall(okhttp3.Request.Builder().url("http://localhost:${s.address.port}/x").build()).execute().close(); assertEquals(listOf<String?>(null), tokens)
        } finally { s.stop(0) }
    }
}
