package com.keval.music.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/** Search-as-you-type suggestions (YouTube's suggest endpoint; free, no API key, no quota). */
class SuggestApi(
    private val http: OkHttpClient = YouTubeApi.defaultClient(),
    private val base: String = "https://suggestqueries.google.com/complete/search",
) {
    fun suggest(query: String, limit: Int = 8): List<String> {
        val q = query.trim()
        if (q.length < 2) return emptyList()
        val url = base.toHttpUrl().newBuilder()
            .addQueryParameter("client", "firefox")
            .addQueryParameter("ds", "yt")
            .addQueryParameter("q", q)
            .build()
        return try {
            http.newCall(Request.Builder().url(url).build()).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                parse(resp.body?.string().orEmpty(), limit)
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    companion object {
        /** Response shape: `["query", ["suggestion 1", "suggestion 2", ...], ...]`. */
        fun parse(body: String, limit: Int = 8): List<String> = try {
            val arr = Json.parseToJsonElement(body) as JsonArray
            (arr.getOrNull(1) as? JsonArray).orEmpty()
                .mapNotNull { runCatching { it.jsonPrimitive.content }.getOrNull() }
                .map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(limit)
        } catch (e: Exception) {
            emptyList()
        }
    }
}
