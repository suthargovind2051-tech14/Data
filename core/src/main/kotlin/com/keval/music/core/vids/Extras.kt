package com.keval.music.core.vids

import com.keval.music.core.yt.YtParse
import com.keval.music.core.yt.YtSite
import com.keval.music.core.yt.obj
import com.keval.music.core.yt.str
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/** One message in a live chat. [sign] is "Owner", "Mod", "Member" or blank; [paid] is a Super Chat's amount. */
data class ChatLine(val id: String, val by: String, val text: String, val avatar: String = "", val sign: String = "", val paid: String = "", val verified: Boolean = false)

/** What the chat said since last time, where to ask next and in how many milliseconds. [note] is why not everybody may write. */
data class ChatPage(val lines: List<ChatLine>, val next: String?, val waitMs: Long, val gone: Set<String> = emptySet(), val note: String = "")

/** A channel's post: words, pictures, a poll or a video. */
data class Post(
    val id: String, val by: String, val avatar: String, val text: String, val time: String, val likes: String,
    val pictures: List<String> = emptyList(), val poll: List<Pair<String, String>> = emptyList(), val pollVotes: String = "", val video: Video? = null,
)

/** How often each part of a video is watched again: [heat] from 0 to 1 over [stepMs] pieces. */
data class Replayed(val heat: List<Float>, val stepMs: Long) {
    /**
     * Where to go from [ms]: just before the next part people come back to, when one clearly stands
     * out. The start is left out, since every video begins there.
     */
    fun next(ms: Long): Long? {
        if (heat.size < 10 || stepMs <= 0) return null
        val from = maxOf((ms / stepMs).toInt() + 2, heat.size / 20 + 1)
        val usual = heat.drop(heat.size / 20).sorted().let { it[it.size / 2] }
        for (i in from until heat.size - 1) {
            val h = heat[i]
            val near = (maxOf(0, i - 4)..minOf(heat.lastIndex, i + 4)).all { heat[it] <= h }
            if (near && h > 0.35f && h > usual * 1.35f) {
                // Back to where it starts to rise.
                var k = i; while (k > from && heat[k - 1] < heat[k]) k--
                return (k * stepMs).takeIf { it > ms + JUMP_MS }
            }
        }
        return null
    }
    private companion object { const val JUMP_MS = 8_000L }
}

@Serializable data class Said(val ms: Long, val text: String)

/** What YouTube's pages have beside the video itself. Asked as nobody; calls block. */
open class Extras(private val http: OkHttpClient, private val gl: String = "IN", private val hl: String = "en", private val base: String = YtSite.YOUTUBE.origin) {
    private val beside = object : LinkedHashMap<String, JsonObject>(8, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, JsonObject>) = size > 8 }

    private fun ask(endpoint: String, fill: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit): JsonObject {
        val body = buildJsonObject {
            putJsonObject("context") { putJsonObject("client") { put("clientName", YtSite.YOUTUBE.clientName); put("clientVersion", YtSite.YOUTUBE.clientVersion); put("hl", hl); put("gl", gl) } }
            fill()
        }
        val r = Request.Builder().url("$base/youtubei/v1/$endpoint?prettyPrint=false").post(body.toString().toRequestBody("application/json".toMediaType()))
            .header("Origin", YtSite.YOUTUBE.origin).header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36").build()
        http.newCall(r).execute().use { a ->
            if (!a.isSuccessful) throw IOException("YouTube: ${a.code}")
            return Json.parseToJsonElement(a.body?.string().orEmpty()) as? JsonObject ?: throw IOException("YouTube sent something unexpected.")
        }
    }
    private fun next(id: String): JsonObject = synchronized(beside) { beside[id] } ?: ask("next") { put("videoId", id) }.also { synchronized(beside) { beside[id] = it } }

    open fun about(id: String): About = ExtrasParse.about(next(id))
    open fun replayed(id: String): Replayed? = ExtrasParse.replayed(next(id))
    /** Where the chat of a live stream starts, or null when it has none. */
    open fun chat(id: String): String? = ExtrasParse.chatStart(ask("next") { put("videoId", id) })
    open fun chatPage(token: String): ChatPage = ExtrasParse.chat(ask("live_chat/get_live_chat") { put("continuation", token) })

    open fun posts(channelId: String): Feed<Post> {
        val r = ask("browse") { put("browseId", channelId); put("params", POSTS) }
        return feed(r)
    }
    private fun feed(r: JsonObject): Feed<Post> {
        val t = ExtrasParse.more(r)
        return Feed(ExtrasParse.posts(r), t?.let { k -> { feed(ask("browse") { put("continuation", k) }) } })
    }

    /** The words of a video, from its captions at [url]. */
    open fun transcript(url: String): List<Said> = http.newCall(Request.Builder().url(url).build()).execute().use { r ->
        if (!r.isSuccessful) throw IOException("Captions: ${r.code}")
        Transcript.read(r.body?.string().orEmpty())
    }

    private companion object { const val POSTS = "EgVwb3N0c_IGBAoCSgA%3D" }
}

object ExtrasParse {
    private fun JsonObject.long(k: String) = (this[k] as? JsonPrimitive)?.longOrNull
    /** Words with their emoji; YouTube's own pictures of faces stay as their short names. */
    private fun words(e: JsonElement?): String {
        val runs = (e as? JsonObject)?.get("runs") as? JsonArray ?: return YtParse.text(e)
        return runs.joinToString("") { x ->
            val o = x as? JsonObject ?: return@joinToString ""
            o.str("text") ?: o.obj("emoji")?.let { m -> if ((m["isCustomEmoji"] as? JsonPrimitive)?.content == "true") ((m["shortcuts"] as? JsonArray)?.firstOrNull() as? JsonPrimitive)?.content.orEmpty() else m.str("emojiId").orEmpty() }.orEmpty()
        }
    }

    fun replayed(r: JsonObject): Replayed? {
        var found: Replayed? = null
        YtParse.walk(r) { k, v ->
            if (found == null && k == "markersList" && (v as? JsonObject)?.str("markerType") == "MARKER_TYPE_HEATMAP") {
                val m = (v["markers"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
                val step = m.firstOrNull()?.long("durationMillis") ?: 0
                val h = m.map { ((it["intensityScoreNormalized"] as? JsonPrimitive)?.doubleOrNull ?: 0.0).toFloat().coerceIn(0f, 1f) }
                if (h.size >= 10 && step > 0) found = Replayed(h, step)
            }
            found == null
        }
        return found
    }

    /** Likes, the channel, the day, chapters and suggestions, off a video's page. */
    fun about(r: JsonObject, now: Long = System.currentTimeMillis()): About {
        val first = YtParse.firstObject(r, "videoPrimaryInfoRenderer") ?: JsonObject(emptyMap())
        val owner = YtParse.firstObject(r, "videoOwnerRenderer") ?: JsonObject(emptyMap())
        // "like this video along with 19,606,066 other people"
        val likes = YtParse.all(first, "accessibilityText").mapNotNull { (it as? JsonPrimitive)?.content }.firstNotNullOfOrNull { LIKES.find(it)?.groupValues?.get(1)?.replace(",", "")?.toLongOrNull() } ?: -1
        val textual = YtParse.text(first["relativeDateText"])
        val at = DAY.find(YtParse.text(first["dateText"]))?.value?.let { d -> runCatching { java.time.LocalDate.parse(d, java.time.format.DateTimeFormatter.ofPattern("MMM d, yyyy", java.util.Locale.US)).atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli() }.getOrNull() } ?: VidsText.time(textual, now)
        val chapters = YtParse.all(r, "macroMarkersListItemRenderer").mapNotNull { m ->
            val o = m as? JsonObject ?: return@mapNotNull null
            val from = YtParse.firstObject(o, "watchEndpoint")?.let { (it["startTimeSeconds"] as? JsonPrimitive)?.longOrNull } ?: return@mapNotNull null
            Chapter(YtParse.text(o["title"]), from.toInt())
        }.distinctBy { it.startSec }.sortedBy { it.startSec }
        val side = YtParse.firstObject(r, "secondaryResults")
        return About(
            likes, YtParse.text(owner["subscriberCountText"]).let { if (it.isBlank()) -1 else VidsText.number(it) },
            YtParse.all(owner, "thumbnails").firstOrNull().let { it as? JsonArray }.orEmpty().filterIsInstance<JsonObject>().mapNotNull { t -> t.str("url")?.let { it to (t.long("width") ?: 0) } }
                .let { l -> l.filter { it.second >= 88 }.minByOrNull { it.second } ?: l.maxByOrNull { it.second } }?.first.orEmpty(),
            YtParse.all(owner, "style").any { (it as? JsonPrimitive)?.content.orEmpty().startsWith("BADGE_STYLE_TYPE_VERIFIED") },
            VidsText.uploaded(textual, at), at, chapters,
            side?.let { YtParse.videos(it) }.orEmpty().filter { !it.upcoming }.map { it.toVideo(now) }.distinctBy { it.id },
        )
    }
    private val LIKES = Regex("(?:along with|with) ([0-9,]+) other")
    private val DAY = Regex("[A-Z][a-z]{2} \\d{1,2}, \\d{4}")

    fun chatStart(r: JsonObject): String? {
        val c = YtParse.firstObject(r, "liveChatRenderer") ?: return null
        // The menu beside it ("Top chat", "Live chat") has only stubs that YouTube turns down.
        return c["continuations"]?.let { YtParse.firstString(it, "continuation") }
    }

    fun chat(r: JsonObject): ChatPage {
        val c = r.obj("continuationContents")?.obj("liveChatContinuation") ?: return ChatPage(emptyList(), null, 0)
        val lines = ArrayList<ChatLine>(); val gone = HashSet<String>()
        (c["actions"] as? JsonArray).orEmpty().forEach { a ->
            val o = a as? JsonObject ?: return@forEach
            (o.obj("removeChatItemAction") ?: o.obj("markChatItemAsDeletedAction"))?.str("targetItemId")?.let { gone += it }
            val (kind, i) = o.obj("addChatItemAction")?.obj("item")?.entries?.firstOrNull()?.let { it.key to (it.value as? JsonObject ?: return@forEach) } ?: return@forEach
            if (kind !in setOf("liveChatTextMessageRenderer", "liveChatPaidMessageRenderer", "liveChatMembershipItemRenderer")) return@forEach
            val icons = YtParse.all(JsonObject(mapOf("b" to (i["authorBadges"] ?: JsonArray(emptyList())))), "iconType").mapNotNull { (it as? JsonPrimitive)?.content }
            val member = "customThumbnail" in i["authorBadges"].toString()
            val sign = when { "OWNER" in icons -> "Owner"; "MODERATOR" in icons -> "Mod"; member -> "Member"; else -> "" }
            val text = words(i["message"]).ifBlank { if (kind == "liveChatMembershipItemRenderer") words(i["headerSubtext"]) else "" }
            val paid = YtParse.text(i["purchaseAmountText"])
            if (text.isBlank() && paid.isBlank()) return@forEach
            lines += ChatLine(i.str("id").orEmpty(), YtParse.text(i["authorName"]), text, YtParse.thumb(i["authorPhoto"]), sign, paid, "VERIFIED" in icons)
        }
        val n = ((c["continuations"] as? JsonArray)?.firstOrNull() as? JsonObject)?.values?.firstOrNull() as? JsonObject
        val shut = YtParse.firstObject(c, "liveChatRestrictedParticipationRenderer")?.get("message").let(YtParse::text)
        return ChatPage(lines, n?.str("continuation"), (n?.long("timeoutMs") ?: 5_000).coerceIn(1_000, 5_000), gone, shut)
    }

    fun posts(r: JsonObject): List<Post> = YtParse.all(r, "backstagePostRenderer").filterIsInstance<JsonObject>().mapNotNull { o ->
        val id = o.str("postId") ?: return@mapNotNull null
        val a = o.obj("backstageAttachment")
        val pics = a?.let { YtParse.all(it, "backstageImageRenderer") }.orEmpty().map { YtParse.thumb((it as? JsonObject)?.get("image")) }.filter { it.isNotBlank() }
        val poll = a?.obj("pollRenderer")
        val vid = a?.obj("videoRenderer")
        val video = vid?.str("videoId")?.let { Video(it, YtParse.text(vid["title"]), YtParse.text(vid["ownerText"]), thumb = YtParse.thumb(vid["thumbnail"]), durationSec = YtParse.seconds(YtParse.text(vid["lengthText"]))) }
        Post(
            id, YtParse.text(o["authorText"]), YtParse.thumb(o["authorThumbnail"]), words(o["contentText"]), YtParse.text(o["publishedTimeText"]), YtParse.text(o["voteCount"]), pics,
            (poll?.get("choices") as? JsonArray).orEmpty().filterIsInstance<JsonObject>().map { YtParse.text(it["text"]) to YtParse.thumb(it["image"]) }, YtParse.text(poll?.get("totalVotes")), video,
        ).takeIf { it.text.isNotBlank() || pics.isNotEmpty() || it.poll.isNotEmpty() || video != null }
    }.distinctBy { it.id }

    fun more(r: JsonObject): String? = YtParse.all(r, "continuationItemRenderer").filterIsInstance<JsonObject>().firstOrNull { YtParse.firstObject(it, "continuationCommand") != null }?.let { YtParse.firstObject(it, "continuationCommand")?.str("token") }
}

/** Captions as something to read: what was said, and when. */
object Transcript {
    private val TIME = Regex("(?:(\\d+):)?(\\d{1,2}):(\\d{2})[.,](\\d{3})\\s*-->.*")
    private val TAG = Regex("<[^>]*>")

    fun read(vtt: String): List<Said> {
        val out = ArrayList<Said>()
        var at = -1L
        val lines = ArrayList<String>()
        fun done() {
            // Made by a machine, each caption says the last one again above the new words.
            val last = out.lastOrNull()?.text.orEmpty()
            val new = lines.map { it.trim() }.filter { it.isNotEmpty() && it != last && !last.endsWith(it) }
            if (at >= 0 && new.isNotEmpty()) out += Said(at, new.joinToString(" "))
            lines.clear()
        }
        vtt.lineSequence().forEach { l ->
            val m = TIME.matchEntire(l.trim())
            if (m != null) { done(); val (h, mi, s, ms) = m.destructured; at = ((h.toLongOrNull() ?: 0) * 3600 + mi.toLong() * 60 + s.toLong()) * 1000 + ms.toLong() }
            else if (at >= 0) lines += l.replace(TAG, "").replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&#39;", "'").replace("&quot;", "\"")
        }
        done()
        return out
    }

    /** Short captions put together into lines worth reading, a new one about every ten seconds. */
    fun lines(all: List<Said>, everyMs: Long = 10_000): List<Said> {
        val out = ArrayList<Said>()
        all.forEach { s -> val l = out.lastOrNull(); if (l != null && s.ms - l.ms < everyMs && l.text.length < 220) out[out.lastIndex] = l.copy(text = l.text + " " + s.text) else out += s }
        return out
    }
}
