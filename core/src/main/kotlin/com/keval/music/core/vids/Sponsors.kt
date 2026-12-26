package com.keval.music.core.vids

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.security.MessageDigest

/** A part of a video to jump over, in milliseconds. */
data class Skip(val from: Long, val to: Long)

/**
 * Where a video's sponsor parts are, from SponsorBlock (https://sponsor.ajay.app), a public list
 * its users make. Only the first four signs of the scrambled video id are sent, which hundreds of
 * videos share, so the list never learns what you watch.
 */
class Sponsors(private val http: OkHttpClient, private val base: String = "https://sponsor.ajay.app") {
    /** The sponsor parts of [id]; empty when nobody marked any. Fails when the list can't be read. */
    fun of(id: String, durationSec: Long): List<Skip> {
        val url = "$base/api/skipSegments/${prefix(id)}?category=sponsor&actionType=skip"
        http.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (r.code == 404) return emptyList()
            if (!r.isSuccessful) throw java.io.IOException("SponsorBlock: ${r.code}")
            return read(r.body?.string().orEmpty(), id, durationSec)
        }
    }

    companion object {
        /** Shorter ones aren't worth the jump. */
        private const val LEAST_MS = 1_500L

        fun prefix(id: String): String = MessageDigest.getInstance("SHA-256").digest(id.toByteArray()).take(2).joinToString("") { "%02x".format(it) }

        private fun JsonElement?.number() = (this as? JsonPrimitive)?.doubleOrNull
        private fun JsonElement?.word() = (this as? JsonPrimitive)?.content

        fun read(json: String, id: String, durationSec: Long): List<Skip> {
            val all = runCatching { Json.parseToJsonElement(json) as? JsonArray }.getOrNull() ?: return emptyList()
            val mine = all.firstOrNull { ((it as? JsonObject)?.get("videoID")).word() == id } as? JsonObject ?: return emptyList()
            val parts = (mine["segments"] as? JsonArray).orEmpty().mapNotNull { e ->
                val o = e as? JsonObject ?: return@mapNotNull null
                if (o["category"].word() != "sponsor" || o["actionType"].word().let { it != null && it != "skip" } || (o["votes"].number() ?: 0.0) < 0) return@mapNotNull null
                // Marked on a version of the video that has been cut since.
                val then = o["videoDuration"].number() ?: 0.0
                if (then > 0 && durationSec > 0 && kotlin.math.abs(then - durationSec) > 3) return@mapNotNull null
                val t = (o["segment"] as? JsonArray)?.map { it.number() ?: return@mapNotNull null } ?: return@mapNotNull null
                if (t.size != 2) return@mapNotNull null
                val end = if (durationSec > 0) minOf(t[1], durationSec.toDouble()) else t[1]
                Skip((t[0].coerceAtLeast(0.0) * 1000).toLong(), (end * 1000).toLong()).takeIf { it.to - it.from >= LEAST_MS }
            }.sortedBy { it.from }
            val out = ArrayList<Skip>()
            for (p in parts) {
                val last = out.lastOrNull()
                if (last != null && p.from <= last.to + 500) out[out.lastIndex] = last.copy(to = maxOf(last.to, p.to)) else out += p
            }
            // Most of a video can't be its sponsor: then the marks are wrong.
            return if (durationSec > 0 && out.sumOf { it.to - it.from } > durationSec * 1000 * 0.7) emptyList() else out
        }
    }
}

/** YouTube's small pictures of a video, many on a sheet: what's at a moment, before you go there. */
data class Glances(val sheets: List<String>, val width: Int, val height: Int, val across: Int, val down: Int, val count: Int, val everyMs: Int) {
    /** One picture: its sheet, and where on it. */
    data class At(val sheet: String, val x: Int, val y: Int)

    fun at(ms: Long): At? {
        if (everyMs <= 0 || across <= 0 || down <= 0 || count <= 0) return null
        val n = (ms / everyMs).coerceIn(0, count - 1L).toInt()
        val sheet = sheets.getOrNull(n / (across * down)) ?: return null
        val k = n % (across * down)
        return At(sheet, k % across * width, k / across * height)
    }

    companion object {
        /** The size to use: sharp enough for a small picture, without loading more than needed. */
        fun pick(all: List<Glances>): Glances? = all.filter { it.everyMs > 0 && it.count > 1 && it.sheets.isNotEmpty() && it.width > 0 && it.height > 0 }
            .let { l -> l.filter { it.width <= 340 }.maxByOrNull { it.width } ?: l.minByOrNull { it.width } }
    }
}
