package com.keval.vids

import com.keval.music.core.VideoSource
import com.keval.music.core.vids.Channel
import com.keval.music.core.vids.ChannelPage
import com.keval.music.core.vids.ChannelTab
import com.keval.music.core.vids.Comment
import com.keval.music.core.vids.Feed
import com.keval.music.core.vids.Hit
import com.keval.music.core.vids.PlaylistItem
import com.keval.music.core.vids.SearchFilter
import com.keval.music.core.vids.Video
import com.keval.music.core.vids.VideoCatalog
import com.keval.music.core.vids.VidsException
import com.keval.music.core.vids.Watch
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import java.io.InputStream
import java.io.OutputStream
import java.security.Key
import java.security.KeyStoreSpi
import java.security.Provider
import java.security.SecureRandom
import java.security.Security
import java.security.cert.Certificate
import java.security.spec.AlgorithmParameterSpec
import java.util.Collections
import java.util.Date
import java.util.concurrent.CopyOnWriteArrayList
import javax.crypto.KeyGeneratorSpi
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

/**
 * The app with a stand-in for YouTube: no test here ever talks to the real one, so no account
 * is touched. The stand-in keeps a history, a home and a subscriptions list, and remembers what
 * it was asked.
 */
class FakeApp : VidsApp() {
    val youTube = FakeYouTube()
    val videos = FakeCatalog()

    override fun onCreate() {
        FakeKeys.install()
        super.onCreate()
    }

    override fun client(): OkHttpClient = OkHttpClient.Builder().addInterceptor(youTube).build()
    override fun catalog(http: OkHttpClient, country: String): VideoCatalog = videos.also { it.http = http }

    fun signIn() = account.onWebSignIn("SID=abc; SAPISID=sap; __Secure-3PSID=x")
}

fun video(id: String, title: String = "Video $id", channel: String = "Channel", sec: Long = 600) =
    Video(id.padEnd(11, '_'), title, channel, "https://www.youtube.com/channel/UC$channel", durationSec = sec, views = 1_200_000, uploaded = "3 days ago")

class FakeCatalog : VideoCatalog(OkHttpClient()) {
    var http: OkHttpClient? = null
    @Volatile var offline = false
    val opened = CopyOnWriteArrayList<String>()

    private fun net() { if (offline) throw VidsException("Check your internet connection.") }
    override fun kiosk(id: String?): Feed<Video> { net(); return Feed((1..12).map { video("k${id?.takeLast(4)}$it", "Popular $it") }) }
    override fun search(query: String, filter: SearchFilter): Feed<Hit> {
        net()
        if (query == "nothing at all") return Feed(emptyList())
        return Feed((1..8).map { Hit.V(video("q$it", "$query result $it")) } + Hit.C(Channel("https://www.youtube.com/channel/UCfound", "Found channel")))
    }
    override fun suggestions(query: String) = listOf("$query one", "$query two")
    override fun watch(id: String): Watch {
        net()
        opened += id
        val v = Video(id, "Full title of $id", "Full channel", "https://www.youtube.com/channel/UCfull", durationSec = 300)
        val source = VideoSource(720, 30, "https://r1.googlevideo.com/v?id=$id", "video/mp4", "avc1.4d401f", false, Long.MAX_VALUE)
        return Watch(v, "About it", 1200, 5000, emptyList(), (1..6).map { video("rel$it", "Everyone's next $it") }, listOf(source), "https://r1.googlevideo.com/a?id=$id", "audio/mp4", 128, "", emptyList(), 0)
    }
    override fun comments(id: String): Feed<Comment> = Feed(emptyList())
    override fun channel(url: String): ChannelPage { net(); return ChannelPage(Channel(url, "Channel"), "", "", listOf(ChannelTab.VIDEOS, ChannelTab.SHORTS)) }
    override fun channelTab(page: ChannelPage, tab: String): Feed<Hit> = Feed((1..5).map { Hit.V(video("$tab$it".take(8), "${if (tab == ChannelTab.SHORTS) "Short" else "Upload"} $it")) })
    override fun playlist(url: String): Feed<Video> = Feed((1..4).map { video("pub$it") })
    override fun latest(channel: Channel): List<Video> = (1..3).map { video("new$it", channel = channel.name) }
}

class FakeYouTube : Interceptor {
    /** The account's history, newest first. */
    val history = CopyOnWriteArrayList((1..120).map { "hist$it".padEnd(11, '_') })
    val asked = CopyOnWriteArrayList<String>()
    @Volatile var ended = false

    private fun item(id: String, title: String, extra: String = "") = """{"videoRenderer":{"videoId":"$id","title":{"simpleText":"$title"},"ownerText":{"runs":[{"text":"Coke Studio","navigationEndpoint":{"browseEndpoint":{"browseId":"UCcoke"}}}]},
        "lengthText":{"simpleText":"4:05"},"shortViewCountText":{"simpleText":"1.2M views"},"publishedTimeText":{"simpleText":"2 days ago"}$extra}}"""
    private fun next(token: String) = """{"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"$token"}}}}"""
    private fun menu(id: String) = ""","menu":{"menuRenderer":{"items":[{"menuServiceItemRenderer":{"text":{"simpleText":"Remove from watch history"},"serviceEndpoint":{"feedbackEndpoint":{"feedbackToken":"RM:$id"}}}}]}}"""

    private fun list(name: String, title: String, page: Int, pages: Int) =
        """{"x":[${(1..20).joinToString(",") { item("$name$page$it".padEnd(11, '_'), "$title ${(page - 1) * 20 + it}") }}${if (page < pages) "," + next("$name:${page + 1}") else ""}]}"""

    private fun historyPage(from: Int): String {
        val part = history.drop(from).take(50)
        val more = history.size > from + 50
        return """{"x":[${(part.map { item(it, "Watched $it", menu(it)) } + listOfNotNull(if (more) next("history:${from + 50}") else null)).joinToString(",")}],
          "side":{"buttonRenderer":{"text":{"simpleText":"Clear all watch history"},"navigationEndpoint":{"feedbackEndpoint":{"feedbackToken":"CLEAR"}}}}}"""
    }

    private fun answer(path: String, body: String): String {
        val id = Regex(""""browseId":"([^"]+)"""").find(body)?.groupValues?.get(1)
        val token = Regex(""""continuation":"([^"]+)"""").find(body)?.groupValues?.get(1)
        return when {
            path.endsWith("account_menu") -> """{"activeAccountHeaderRenderer":{"accountName":{"simpleText":"Test Person"},"channelHandle":{"simpleText":"@test"}}}"""
            path.endsWith("feedback") -> {
                val t = Regex(""""feedbackTokens":\["([^"]+)"""").find(body)!!.groupValues[1]
                if (t == "CLEAR") history.clear() else history.remove(t.removePrefix("RM:"))
                """{"isProcessed":true}"""
            }
            path.endsWith("/next") && token != null -> list("more", "More beside", token.substringAfter(':').toInt(), 3)
            path.endsWith("/next") -> """{"secondaryResults":${list("mine", "Picked for you", 1, 1).dropLast(2)},${next("beside:1")}]},"likeStatus":"INDIFFERENT","autoplayVideo":{"watchEndpoint":{"videoId":"${"mine13".padEnd(11, '_')}"}}}"""
            path.endsWith("reel_item_watch") -> """{"sequenceContinuation":"S1"}"""
            path.endsWith("reel_watch_sequence") -> """{"entries":[${(1..6).joinToString(",") { """{"reelWatchEndpoint":{"videoId":"${"short$it".padEnd(11, '_')}"}}""" }}]}"""
            path.endsWith("/player") -> "{}"
            token?.startsWith("history:") == true -> historyPage(token.substringAfter(':').toInt())
            token?.startsWith("home:") == true -> list("home", "Suggested", token.substringAfter(':').toInt(), 5)
            token == "TOPIC" -> list("topic", "Bollywood", 1, 1)
            token?.startsWith("subs:") == true -> list("subs", "New upload", token.substringAfter(':').toInt(), 3)
            id == "FEwhat_to_watch" -> """{"chips":[{"chipCloudChipRenderer":{"text":{"simpleText":"Bollywood"},"continuationCommand":{"token":"TOPIC"}}}],"list":${list("home", "Suggested", 1, 5)}}"""
            id == "FEsubscriptions" -> list("subs", "New upload", 1, 3)
            id == "FEhistory" -> historyPage(0)
            id == "FEchannels" -> """{"x":[{"channelRenderer":{"channelId":"UCcoke","title":{"simpleText":"Coke Studio"}}}]}"""
            id == "FEplaylist_aggregation" -> """{"x":[{"gridPlaylistRenderer":{"playlistId":"PLtrip","title":{"simpleText":"Road Trip"},"videoCountText":{"simpleText":"20 videos"}}}]}"""
            id == "VLLL" -> list("like", "Liked", 1, 1)
            id == "VLWL" -> list("later", "Saved", 1, 1)
            id == "VLPLtrip" -> list("trip", "Road song", 1, 1)
            else -> "{}"
        }
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        val req = chain.request()
        val body = Buffer().also { req.body?.writeTo(it) }.readUtf8()
        asked += req.url.encodedPath + " " + Regex(""""(browseId|continuation|feedbackTokens|videoId)":\[?"([^"]+)"""").find(body)?.groupValues?.get(2).orEmpty()
        val code = if (ended) 401 else 200
        val text = if (req.url.host.endsWith("youtube.com") && "/youtubei/" in req.url.encodedPath) answer(req.url.encodedPath, body) else ""
        return Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(code).message("x").body(text.toResponseBody("application/json".toMediaType())).build()
    }
}

/** Android's key store isn't on the test machine; keys are kept in memory instead. */
object FakeKeys : Provider("AndroidKeyStore", 1.0, "test") {
    private fun readResolve(): Any = FakeKeys
    val held = HashMap<String, Key>()
    fun install() {
        if (Security.getProvider("AndroidKeyStore") != null) return
        put("KeyStore.AndroidKeyStore", Store::class.java.name)
        put("KeyGenerator.AES", Gen::class.java.name)
        Security.addProvider(this)
    }

    class Gen : KeyGeneratorSpi() {
        override fun engineInit(r: SecureRandom?) = Unit
        override fun engineInit(p: AlgorithmParameterSpec?, r: SecureRandom?) = Unit
        override fun engineInit(n: Int, r: SecureRandom?) = Unit
        override fun engineGenerateKey(): SecretKey = SecretKeySpec(ByteArray(32) { it.toByte() }, "AES").also { held["yt_session"] = it }
    }

    class Store : KeyStoreSpi() {
        override fun engineGetKey(alias: String, p: CharArray?): Key? = held[alias]
        override fun engineGetCertificateChain(a: String?): Array<Certificate>? = null
        override fun engineGetCertificate(a: String?): Certificate? = null
        override fun engineGetCreationDate(a: String?): Date? = null
        override fun engineSetKeyEntry(a: String?, k: Key?, p: CharArray?, c: Array<out Certificate>?) = Unit
        override fun engineSetKeyEntry(a: String?, k: ByteArray?, c: Array<out Certificate>?) = Unit
        override fun engineSetCertificateEntry(a: String?, c: Certificate?) = Unit
        override fun engineDeleteEntry(a: String?) = Unit
        override fun engineAliases() = Collections.enumeration(held.keys)
        override fun engineContainsAlias(a: String?) = a in held
        override fun engineSize() = held.size
        override fun engineIsKeyEntry(a: String?) = true
        override fun engineIsCertificateEntry(a: String?) = false
        override fun engineGetCertificateAlias(c: Certificate?): String? = null
        override fun engineStore(s: OutputStream?, p: CharArray?) = Unit
        override fun engineLoad(s: InputStream?, p: CharArray?) = Unit
    }
}
