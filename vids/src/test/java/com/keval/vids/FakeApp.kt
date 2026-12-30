package com.keval.vids

import com.keval.music.core.VideoSource
import com.keval.music.core.vids.Channel
import com.keval.music.core.vids.ChannelPage
import com.keval.music.core.vids.ChannelTab
import com.keval.music.core.vids.Comment
import com.keval.music.core.vids.Feed
import com.keval.music.core.vids.Hit
import com.keval.music.core.vids.MusicItem
import com.keval.music.core.vids.MusicPage
import com.keval.music.core.vids.MusicShelf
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
import okhttp3.ResponseBody.Companion.asResponseBody
import coil3.asImage
import okio.Buffer
import okio.buffer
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
    val drive = FakeDrive()

    /** Times the app would have been ended for good. */
    @Volatile var ends = 0
    override fun end() { ends++ }

    override fun onCreate() {
        FakeKeys.install()
        super.onCreate()
        // Tests that are about it switch it on.
        settings.preview.value = false
    }

    override fun client(): OkHttpClient = OkHttpClient.Builder().addInterceptor(drive).addInterceptor(youTube).build()
    val wire = FakeWire()
    override fun wire(): com.keval.vids.watch.Wire = wire
    val music = FakeMusic()
    val beside = FakeExtras()
    override val extras get() = beside
    override fun musicCatalog(http: OkHttpClient, country: String): com.keval.music.core.vids.MusicCatalog = music
    override fun catalog(http: OkHttpClient, country: String): VideoCatalog = videos.also { it.http = http }

    fun signIn() = account.onWebSignIn("SID=abc; SAPISID=sap; __Secure-3PSID=x")
}

fun video(id: String, title: String = "Video $id", channel: String = "Channel", sec: Long = 600) =
    Video(id.padEnd(11, '_'), Samples.title(id, title), Samples.channel(id, channel), "https://www.youtube.com/channel/UC$channel", durationSec = sec, views = 1_200_000, uploaded = "3 days ago")

val Hit.v: Video get() = (this as Hit.V).video

/** Chats, posts and graphs, made up. */
class FakeExtras : com.keval.music.core.vids.Extras(OkHttpClient()) {
    @Volatile var says: String? = null
    @Volatile var note = ""
    override fun replayed(id: String): com.keval.music.core.vids.Replayed? = if (says == null) null else com.keval.music.core.vids.Replayed(List(100) { i -> (0.25f + 0.1f * kotlin.math.sin(i / 3f) + (if (i in 55..61) 0.6f - 0.12f * kotlin.math.abs(i - 58) else 0f)).coerceIn(0f, 1f) }, 3_000)
    override fun chat(id: String) = says
    override fun chatPage(token: String) = com.keval.music.core.vids.ChatPage(
        if (token != "start") emptyList() else listOf("Mohit_Plays" to "AAP GIAN NHI HAAP NOOB H", "Sunaina" to "sunaina ko bula lo please", "Gaming Star" to "ROOM ID 3001860938", "Ravi" to "nice match 🔥🔥", "Asha" to "hello from Pune", "Night Owl" to "what phone do you use for the stream? it looks so smooth on my side")
            .mapIndexed { i, (by, t) -> com.keval.music.core.vids.ChatLine("c$i", "@$by", t, sign = listOf("", "Member", "Owner", "Mod", "", "")[i], paid = if (i == 4) "₹40.00" else "") }, "next", 60_000, note = note)
    override fun posts(channelId: String) = Feed(listOf(
        com.keval.music.core.vids.Post("p1", "Channel", "", "Behind the scenes of the new video.\nWhich part did you like most?", "2 days ago", "133K", listOf("https://yt3.ggpht.com/a")),
        com.keval.music.core.vids.Post("p2", "Channel", "", "What should we build next?", "5 days ago", "12K", poll = listOf("A boat" to "", "A tree house" to ""), pollVotes = "48K votes")))
    override fun transcript(url: String) = (0..30).map { com.keval.music.core.vids.Said(it * 11_000L, listOf("Hello and welcome back to the workshop", "today we build a small wooden boat", "first we choose the right planks", "and then we bend them over steam")[it % 4]) }
}

class FakeCatalog : VideoCatalog(OkHttpClient()) {
    var http: OkHttpClient? = null
    @Volatile var offline = false
    val opened = CopyOnWriteArrayList<String>()

    /** The next videos are live streams. */
    @Volatile var live = false
    @Volatile var captions = emptyList<com.keval.music.core.vids.Caption>()
    @Volatile var glances: com.keval.music.core.vids.Glances? = null
    /** Where a video's sound really comes from, for tests that load it. */
    @Volatile var sound: ((String) -> String)? = null
    /** A tunnel: requests fail the way they do without a signal. */
    @Volatile var noSignal = false
    /** Videos that were taken down. */
    val gone = CopyOnWriteArrayList<String>()

    private fun net() {
        if (noSignal) throw VidsException("Check your internet connection.", java.net.UnknownHostException("www.youtube.com"))
        if (offline) throw VidsException("Check your internet connection.")
    }
    override fun kiosk(id: String?): Feed<Video> { net(); return Feed((1..12).map { video("k${id?.takeLast(4)}$it", "Popular $it") }) }
    override fun search(query: String, filter: SearchFilter): Feed<Hit> {
        net()
        if (query == "nothing at all") return Feed(emptyList())
        return Feed((1..8).map { Hit.V(video("q$it", "$query result $it")) } + Hit.C(Channel("https://www.youtube.com/channel/UCfound", "Found channel")))
    }
    override fun suggestions(query: String) = listOf("$query one", "$query two")
    /** YouTube refuses the connection. */
    @Volatile var refuse = false
    override fun watch(id: String): Watch {
        net()
        if (refuse) throw com.keval.music.core.vids.RefusedException()
        if (gone.any { id.startsWith(it) }) throw VidsException("This video can't be played here.")
        opened += id
        val v = Video(id, Samples.title(id, "Full title of $id"), Samples.channel(id, "Full channel"), "https://www.youtube.com/channel/UCfull", durationSec = 300)
        if (live) return Watch(v.copy(live = true, durationSec = 0, views = 236), "", 1000, 5000, emptyList(), emptyList(), emptyList(), "", "", 0, "https://manifest.googlevideo.com/live", emptyList(), 0)
        sound?.let { url -> return Watch(v, "", 0, 0, emptyList(), emptyList(), emptyList(), url(id), "audio/wav", 128, "", emptyList(), 0) }
        val source = VideoSource(720, 30, "https://r1.googlevideo.com/v?id=$id", "video/mp4", "avc1.4d401f", false, Long.MAX_VALUE)
        return Watch(v, "About it", 1200, 5000, emptyList(), (1..6).map { video("rel$it", "Everyone's next $it") }, listOf(source), "https://r1.googlevideo.com/a?id=$id", "audio/mp4", 128, "", captions, 0, glances = glances)
    }
    val linked = CopyOnWriteArrayList<String>()
    override fun links(id: String): Watch { linked += id; val was = opened.toList(); return watch(id).also { opened.clear(); opened.addAll(was) }.let { w -> w.copy(sources = w.sources.map { it.copy(height = 360) }) } }
    override fun related(id: String): List<Video> = watch(id).related.also { opened.remove(id) }
    override fun comments(id: String): Feed<Comment> = Feed(emptyList())
    override fun channel(url: String): ChannelPage { net(); return ChannelPage(Channel(url, "Channel"), "", "", listOf(ChannelTab.VIDEOS, ChannelTab.SHORTS)) }
    override fun channelTab(page: ChannelPage, tab: String): Feed<Hit> = Feed((1..5).map { Hit.V(video("$tab$it".take(8), "${if (tab == ChannelTab.SHORTS) "Short" else "Upload"} $it")) })
    override fun playlist(url: String): Feed<Video> = Feed((1..4).map { video("pub$it") })
    override fun latest(channel: Channel): List<Video> = (1..3).map { video("new$it", channel = channel.name) }
}

/** YouTube Music's pages, made up. */
class FakeMusic : com.keval.music.core.vids.MusicCatalog(OkHttpClient()) {
    @Volatile var offline = false
    @Volatile var empty = false
    val radios = CopyOnWriteArrayList<String>()
    private val names = listOf("Kal Ho Naa Ho" to "Sonu Nigam", "Evening on the Ghats" to "Mira and the Hills", "Slow Train Home" to "Open Road", "Monsoon Letters" to "Curious Atlas", "Paper Boats" to "The Workshop", "City of Lamps" to "Boundary Line", "Night Bus" to "Slow Trains", "First Rain" to "Mira and the Hills")
    private val lists = listOf("Old Hindi favourites", "Long drive", "Rainy evening", "New this week", "Party", "Unplugged", "Dance hits")
    private fun net() { if (offline) throw java.io.IOException("offline") }
    fun song(i: Int, from: String = "song") = names[i % names.size].let { (t, by) -> Video("$from$i".padEnd(11, '_'), if (i < names.size) t else "$t ${i / names.size + 1}", by, thumb = "https://lh3.googleusercontent.com/$from$i=w544-h544", durationSec = 322L - i) }
    private fun songs(title: String, from: String, n: Int = 12) = MusicShelf(title, (0 until n).map { MusicItem.Song(song(it, from)) }, rows = true)
    private fun cards(title: String, id: String, sub: String = "Playlist") = MusicShelf(title, lists.mapIndexed { i, t -> MusicItem.Group("$id$i", t, sub, "https://lh3.googleusercontent.com/$id$i=w544-h544") })
    override fun home(mood: MusicItem.Group?): MusicPage {
        net()
        if (empty) return MusicPage(emptyList())
        if (mood != null) return MusicPage(listOf(cards("${mood.title} playlists", "VLmood")))
        return MusicPage(listOf(cards("Mixed for you", "VLmix"), cards("New albums", "MPREnew", "Album")), moods = listOf("Romance", "Party time", "Commute", "Relax", "Workout", "Sad", "Focus").map { MusicItem.Group("FEmusic_home", it, params = it) }, next = "more")
    }
    override fun more(token: String) = MusicPage(listOf(cards("More to play", "VLmore")))
    override fun explore(): MusicPage { net(); return MusicPage(listOf(MusicShelf("Moods and genres", listOf("Chill", "Bollywood", "Party", "Sleep", "Punjabi").map { MusicItem.Group("FEmusic_moods_and_genres_category", it, params = it) }), songs("Trending", "trend"), cards("New releases", "MPREx", "Album"))) }
    override fun open(g: MusicItem.Group): MusicPage {
        net()
        if (g.id == CHARTS) return MusicPage(listOf(cards("Video charts", "VLchart", "Chart")))
        if (g.kind == MusicItem.Kind.PAGE) return MusicPage(listOf(cards("${g.title} playlists", "VLcat")), title = g.title)
        return MusicPage(listOf(songs("", "in${g.id}".filter(Char::isLetterOrDigit).take(8)), cards("You might also like", "MPREalso", "Album")), title = g.title, sub = "Mira and the Hills", about = "12 songs • 1 hour", art = g.art)
    }
    val asked = CopyOnWriteArrayList<String>()
    override fun search(query: String, filter: com.keval.music.core.vids.MusicFilter): MusicPage { net(); asked += query; if (query == "nothing at all") return MusicPage(emptyList()); if (query == "gehra hua") return gehra(); return MusicPage(listOf(MusicShelf("", listOf(MusicItem.Song(song(0, "found").copy(title = "$query song")), MusicItem.Group("MPREf", "$query album", "Album", "x"), MusicItem.Group("UCf", "$query singer", "Artist", "x"), MusicItem.Group("VLf", "$query list", "Playlist", "x")), rows = true))) }
    @Volatile var plain: MusicPage? = null
    override fun searchPlain(query: String): MusicPage = plain ?: search(query, com.keval.music.core.vids.MusicFilter.ALL)
    override fun searchPhone(query: String): MusicPage = plain ?: search(query, com.keval.music.core.vids.MusicFilter.ALL)
    override fun podcasts(): MusicPage { net(); return MusicPage(listOf(
        MusicShelf("Popular shows", listOf("Morning stories", "The long talk", "Cricket today", "Science at night").mapIndexed { i, t -> MusicItem.Group("MPSPshow$i", t, "Somebody", "https://lh3.googleusercontent.com/show$i=w544-h544") }),
        MusicShelf("Popular episodes", (1..3).map { MusicItem.Song(Video("episode$it".padEnd(11, '_'), "Episode $it: how rivers find their way to the sea", thumb = "https://i.ytimg.com/vi/e$it/hq.jpg"), made = MusicItem.Made.EPISODE, plays = "257K views · 1 hr") }))) }
    /** As YouTube Music answers: its video on top, other versions beside it, the song below. */
    private fun gehra(): MusicPage {
        fun x(id: String, title: String, by: String, made: MusicItem.Made, place: MusicItem.Place = MusicItem.Place.LIST) = MusicItem.Song(Video(id.padEnd(11, '_'), title, by, thumb = if (made == MusicItem.Made.SONG) "https://lh3.googleusercontent.com/$id=w544-h544" else ""), made = made, place = place, label = if (place == MusicItem.Place.MORE) (if ("Slowed" in title) "Remix" else if ("Acoustic" in title) "Cover" else "Live") else "")
        val (s, v, u) = Triple(MusicItem.Made.SONG, MusicItem.Made.VIDEO, MusicItem.Made.UPLOAD); val more = MusicItem.Place.MORE
        return MusicPage(listOf(MusicShelf("Top result", listOf(x("gvideo", "Gehra Hua", "Arijit Singh, Armaan Khan", v, MusicItem.Place.CARD), x("gslow", "Gehra Hua (Slowed + Reverb)", "SR Lofi", u, more), x("glive", "Gehra Hua, live in Mumbai", "Shashwat Sachdev", v, more), x("gcover", "Gehra Hua, Female Acoustic", "Shruti", u, more)), rows = true),
            MusicShelf("", listOf(x("gsong", "Gehra Hua (From the film)", "Shashwat Sachdev, Arijit Singh", s), x("gvocal", "Gehra Hua, Vocals Only", "Arijit Singh", s), x("gup", "Gehra Hua lyrics", "Somebody", u), MusicItem.Group("UCarijit", "Arijit Singh", "Artist • 689M monthly audience", "x"), MusicItem.Group("MPREg", "The film", "Album • Shashwat Sachdev", "x")), rows = true)))
    }
    override fun radio(videoId: String): List<Video> { radios += videoId; return (0 until 10).map { song(it, "r${radios.size}x") } }
    override fun related(videoId: String) = listOf(songs("You might also like", "rel", 5), cards("Similar artists", "UCsim", "Artist"))
    override fun words(videoId: String) = "Har ghadi badal rahi hai\nRoop zindagi"
    override fun library(): List<MusicShelf> = listOf(cards("Playlists", "VLmine").copy(more = MusicItem.Group("FEmusic_liked_playlists", "Playlists")))
    /** Music videos, by the song they belong to. */
    val clips = java.util.concurrent.ConcurrentHashMap<String, String>()
    /** Every song has one. */
    @Volatile var filmed = false
    override fun clip(videoId: String): String = clips[videoId] ?: if (filmed) "c" + videoId.dropLast(1) else ""
    val looked = CopyOnWriteArrayList<String>()
    override fun suggestions(text: String): List<String> { net(); looked += text; return listOf("$text song", "$text live") }
}

/** Made-up titles, so pictures of the screens look like the real thing. */
object Samples {
    @Volatile var on = false
    private val titles = listOf(
        "Monsoon drive through the Western Ghats", "One pot dal that tastes like home", "Building a wooden boat from scratch", "Last over thriller: every ball",
        "Night train to the mountains", "How bridges stay up", "Acoustic evening by the lake", "Street food after midnight", "A quiet morning in Udaipur",
        "Learning the tabla in 30 days", "The deepest lake on Earth", "Restoring a 1970s radio", "Ten minute stretch for long drives", "Kite makers of the old city",
        "Why the desert blooms", "Cycling across Ladakh", "The perfect masala chai", "Inside a paper mill", "Stars over the salt flats", "Small garden, big harvest",
    )
    private val channels = listOf("Open Road Diaries", "Mira's Kitchen", "Workshop Hours", "Boundary Line", "Slow Trains", "Curious Atlas")
    private fun at(id: String) = Math.floorMod(id.hashCode() * 31, 997)
    fun title(id: String, plain: String) = if (on) titles[at(id) % titles.size] else plain
    fun channel(id: String, plain: String) = if (on) channels[at(id) % channels.size] else plain
}

class FakeYouTube : Interceptor {
    /** The account's history, newest first. */
    val history = CopyOnWriteArrayList((1..120).map { "hist$it".padEnd(11, '_') })
    val asked = CopyOnWriteArrayList<String>()
    @Volatile var ended = false
    @Volatile var offline = false
    /** Hosts a blocker on the device stops. */
    val shut = CopyOnWriteArrayList<String>()
    /** Endpoints or lists that answer with an error of YouTube's. */
    val broken = CopyOnWriteArrayList<String>()

    private fun item(id: String, title: String, extra: String = "") = """{"videoRenderer":{"videoId":"$id","title":{"simpleText":"${Samples.title(id, title)}"},"ownerText":{"runs":[{"text":"${Samples.channel(id, "Coke Studio")}","navigationEndpoint":{"browseEndpoint":{"browseId":"UCcoke"}}}]},
        "lengthText":{"simpleText":"4:05"},"shortViewCountText":{"simpleText":"1.2M views"},"publishedTimeText":{"simpleText":"2 days ago"}$extra}}"""
    /** Mixes, playlists and live streams between the videos, as YouTube has them. */
    @Volatile var mixes = false
    /** What YouTube would play next, when it isn't one of those beside the video. */
    @Volatile var pick: String? = null
    /** What was searched for, and with which filter. */
    val searched = CopyOnWriteArrayList<String>()
    /** The "this was watched" calls. */
    val pings = CopyOnWriteArrayList<okhttp3.HttpUrl>()
    /** YouTube hands out the links for them. */
    @Volatile var tracking = false
    /** Watch history is switched off in the account. */
    @Volatile var paused = false
    /** The code the links answer with, when they don't work. */
    @Volatile var refuse = 0
    /** How much of each video the account watched, as YouTube's red bar shows it. */
    val percent = java.util.concurrent.ConcurrentHashMap<String, Int>()
    val liked = CopyOnWriteArrayList((1..20).map { "like1$it".padEnd(11, '_') })
    /** Likes, subscriptions and Watch later changes it got. */
    val changes = CopyOnWriteArrayList<String>()
    /** The account's second channel: what it heard, played and likes. */
    val songHistory = CopyOnWriteArrayList<String>()
    val songLikes = CopyOnWriteArrayList<String>()
    val songPings = CopyOnWriteArrayList<okhttp3.HttpUrl>()
    /** What the main channel played in YouTube Music. */
    val mainSongs = CopyOnWriteArrayList<String>()
    val mainSongPings = CopyOnWriteArrayList<okhttp3.HttpUrl>()
    /** Liked music on the main channel. */
    val mainLikedSongs = CopyOnWriteArrayList((1..3).map { "old$it".padEnd(11, '_') })
    /** YouTube puts what the second channel plays into the main one's history. */
    @Volatile var mixesUp = false
    /** YouTube goes on as the main channel whatever it's told. */
    @Volatile var deaf = false
    private fun songRow(id: String) = """{"musicResponsiveListItemRenderer":{"playlistItemData":{"videoId":"$id"},"flexColumns":[{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Song $id"}]}}}]}}"""
    private fun songRows(l: List<String>) = """{"x":[${l.joinToString(",") { songRow(it) }}]}"""
    private fun profile(name: String, handle: String, page: String) = """{"accountItem":{"accountName":{"simpleText":"$name"},"channelHandle":{"simpleText":"$handle"},"isSelected":${page.isEmpty()},"hasChannel":true,
        "serviceEndpoint":{"selectActiveIdentityEndpoint":{"supportedTokens":[${if (page.isEmpty()) "" else """{"pageIdToken":{"pageId":"$page"}},"""}{"accountSigninToken":{"signinUrl":"/signin?action_handle_signin=true&authuser=0&next=%2F&pageid=$page"}}]}}}}"""
    /** Answers to the second channel; null when it's the same as for the main one. */
    private fun second(path: String, body: String): String? {
        val vid = Regex(""""videoId":"([^"]+)"""").find(body)?.groupValues?.get(1).orEmpty()
        return when {
            path.endsWith("account_menu") && !deaf -> """{"activeAccountHeaderRenderer":{"accountName":{"simpleText":"My Music"},"channelHandle":{"simpleText":"@mymusic"}}}"""
            "\"FEmusic_history\"" in body -> songRows(songHistory)
            "\"VLLM\"" in body -> songRows(songLikes)
            "/like/" in path -> { songLikes.remove(vid); if (path.endsWith("like/like")) songLikes.add(0, vid); "{}" }
            else -> null
        }
    }

    /** Lets answers about what's beside a video wait. */
    @Volatile var slow = 0L

    private fun mix(first: String) = """{"lockupViewModel":{"contentId":"RD$first","contentType":"LOCKUP_CONTENT_TYPE_PLAYLIST","contentImage":{"collectionThumbnailViewModel":{"primaryThumbnail":{"thumbnailViewModel":{"image":{"sources":[{"url":"https://i.ytimg.com/vi/$first/hq.jpg"}]}}}}},
        "metadata":{"lockupMetadataViewModel":{"title":{"content":"Mix - Evening drive"},"metadata":{"contentMetadataViewModel":{"metadataRows":[{"metadataParts":[{"text":{"content":"Coke Studio and more"}}]}]}}}},
        "rendererContext":{"commandContext":{"onTap":{"innertubeCommand":{"watchEndpoint":{"videoId":"$first","playlistId":"RD$first"}}}}}}}"""
    private fun panel(id: String) = """{"playlistPanelVideoRenderer":{"videoId":"$id","title":{"simpleText":"${Samples.title(id, "Mix song $id")}"},"longBylineText":{"runs":[{"text":"${Samples.channel(id, "Coke Studio")}"}]},"lengthText":{"simpleText":"4:05"}}}"""
    private fun next(token: String) = """{"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"$token"}}}}"""
    private fun bar(id: String) = percent[id]?.let { ""","thumbnailOverlays":[{"thumbnailOverlayResumePlaybackRenderer":{"percentDurationWatched":$it}}]""" }.orEmpty()
    private fun menu(id: String) = bar(id) + ""","menu":{"menuRenderer":{"items":[{"menuServiceItemRenderer":{"text":{"simpleText":"Remove from watch history"},"serviceEndpoint":{"feedbackEndpoint":{"feedbackToken":"RM:$id"}}}}]}}"""

    private fun list(name: String, title: String, page: Int, pages: Int, extra: (Int) -> String = { "" }) =
        """{"x":[${(1..20).joinToString(",") { extra(it) + item("$name$page$it".padEnd(11, '_'), "$title ${(page - 1) * 20 + it}") }}${if (page < pages) "," + next("$name:${page + 1}") else ""}]}"""

    private fun historyPage(from: Int): String {
        val part = history.drop(from).take(50)
        val more = history.size > from + 50
        return """{"x":[${(part.map { item(it, "Watched $it", menu(it)) } + listOfNotNull(if (more) next("history:${from + 50}") else null)).joinToString(",")}],
          "side":{"buttonRenderer":{"text":{"simpleText":"Clear all watch history"},"navigationEndpoint":{"feedbackEndpoint":{"feedbackToken":"CLEAR"}}}},
          "pause":{"buttonRenderer":{"text":{"simpleText":"${if (paused) "Turn on" else "Pause"} watch history"}}}}"""
    }

    private fun answer(path: String, body: String): String {
        val id = Regex(""""browseId":"([^"]+)"""").find(body)?.groupValues?.get(1)
        val token = Regex(""""continuation":"([^"]+)"""").find(body)?.groupValues?.get(1)
        val vid = Regex(""""(?:videoId|addedVideoId|removedVideoId)":"([^"]+)"""").find(body)?.groupValues?.get(1).orEmpty()
        return when {
            path.endsWith("account_menu") -> """{"activeAccountHeaderRenderer":{"accountName":{"simpleText":"Test Person"},"channelHandle":{"simpleText":"@test"}}}"""
            path.endsWith("accounts_list") -> """{"contents":[${profile("Test Person", "@test", "")},${profile("My Music", "@mymusic", PAGE)}]}"""
            id == "VLLM" -> songRows(mainLikedSongs)
            id == "FEmusic_history" -> songRows(mainSongs)
            path.endsWith("feedback") -> {
                val t = Regex(""""feedbackTokens":\["([^"]+)"""").find(body)!!.groupValues[1]
                if (t == "CLEAR") history.clear() else history.remove(t.removePrefix("RM:"))
                """{"isProcessed":true}"""
            }
            path.endsWith("/next") && "\"playlistId\":\"RD" in body -> {
                val at = Regex(""""videoId":"([^"]+)"""").find(body)?.groupValues?.get(1).orEmpty()
                val from = at.removePrefix("mixsong").trimEnd('_').toIntOrNull() ?: 0
                """{"contents":{"playlist":{"contents":[${(listOf(at) + (from + 1..from + 8).map { "mixsong$it".padEnd(11, '_') }).joinToString(",") { panel(it) }}]}}}"""
            }
            path.endsWith("/search") -> {
                searched += Regex(""""query":"([^"]+)"""").find(body)?.groupValues?.get(1).orEmpty() + Regex(""""params":"([^"]+)"""").find(body)?.let { " " + it.groupValues[1] }.orEmpty()
                if (searched.last().startsWith("nothing at all")) "{}" else if (token != null) list("found", "Yours", 2, 2) else """{"a":{"channelRenderer":{"channelId":"UCcoke","title":{"simpleText":"Coke Studio"}}},"b":${list("found", "Yours", 1, 2) { if (it == 3) mix("mixfirst___") + "," else "" }}}"""
            }
            path.endsWith("/next") && token != null -> list("more", "More beside", token.substringAfter(':').toInt(), 3)
            path.endsWith("/next") -> """{"secondaryResults":${list("mine", "Picked for you", 1, 1) { if (mixes && it == 2) mix("mixbeside__") + "," else "" }.dropLast(2)},${next("beside:1")}]},"likeStatus":"INDIFFERENT","autoplayVideo":{"watchEndpoint":{"videoId":"${pick ?: "mine13".padEnd(11, '_')}"}}}"""
            "/like/" in path && "\"WEB_REMIX\"" in body -> { mainLikedSongs.remove(vid); if (path.endsWith("like/like")) mainLikedSongs.add(0, vid); "{}" }
            "/like/" in path -> { changes += path.substringAfterLast('/') + " " + vid; liked.remove(vid); if (path.endsWith("like/like")) liked.add(0, vid); "{}" }
            "/subscription/" in path -> { changes += path.substringAfterLast('/') + " " + Regex(""""channelIds":\["([^"]+)"""").find(body)?.groupValues?.get(1); "{}" }
            path.endsWith("edit_playlist") -> { changes += (if ("ACTION_ADD" in body) "later " else "notlater ") + vid; "{}" }
            path.endsWith("reel_item_watch") -> """{"sequenceContinuation":"S1"}"""
            path.endsWith("reel_watch_sequence") -> """{"entries":[${(1..6).joinToString(",") { """{"reelWatchEndpoint":{"videoId":"${"short$it".padEnd(11, '_')}"}}""" }}]}"""
            path.endsWith("/player") -> if (tracking) """{"playbackTracking":{"videostatsPlaybackUrl":{"baseUrl":"https://s.youtube.com/api/stats/playback?docid=$vid&el=shorts&len=9"},"videostatsWatchtimeUrl":{"baseUrl":"https://s.youtube.com/api/stats/watchtime?docid=$vid&el=shorts&len=9"}}}""" else "{}"
            token?.startsWith("history:") == true -> historyPage(token.substringAfter(':').toInt())
            token?.startsWith("home:") == true -> list("home", "Suggested", token.substringAfter(':').toInt(), 5)
            token == "TOPIC" -> list("topic", "Bollywood", 1, 1)
            token?.startsWith("subs:") == true -> list("subs", "New upload", token.substringAfter(':').toInt(), 3)
            id == "FEwhat_to_watch" -> """{"chips":[{"chipCloudChipRenderer":{"text":{"simpleText":"Bollywood"},"continuationCommand":{"token":"TOPIC"}}}],"list":${list("home", "Suggested", 1, 5) { if (mixes && it == 3) mix("mixhome____") + "," else "" }}}"""
            id == "FEsubscriptions" -> list("subs", "New upload", 1, 3)
            id == "FEhistory" -> historyPage(0)
            id == "FEchannels" -> """{"x":[{"channelRenderer":{"channelId":"UCcoke","title":{"simpleText":"Coke Studio"}}}]}"""
            id == "FEplaylist_aggregation" -> """{"x":[{"gridPlaylistRenderer":{"playlistId":"PLtrip","title":{"simpleText":"Road Trip"},"videoCountText":{"simpleText":"20 videos"}}}]}"""
            id == "VLLL" -> """{"x":[${liked.joinToString(",") { v -> item(v, "Liked " + v.removePrefix("like1").trimEnd('_')) }}]}"""
            id == "VLWL" -> list("later", "Saved", 1, 1)
            id == "VLPLtrip" -> list("trip", "Road song", 1, 1)
            else -> "{}"
        }
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        val req = chain.request()
        val body = Buffer().also { req.body?.writeTo(it) }.readUtf8()
        val line = req.url.encodedPath + " " + Regex(""""(browseId|continuation|feedbackTokens|videoId)":\[?"([^"]+)"""").find(body)?.groupValues?.get(2).orEmpty()
        asked += line
        if (req.url.host in shut) throw java.net.UnknownHostException(req.url.host)
        if (offline) throw java.net.UnknownHostException("www.youtube.com")
        if ("/api/stats/" in req.url.encodedPath && !offline) {
            if (refuse > 0) return Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(refuse).message("x").body("".toResponseBody(null)).build()
            if (req.header("X-Goog-PageId") == PAGE) {
                songPings += req.url
                if (req.url.encodedPath.endsWith("playback")) req.url.queryParameter("docid")!!.let { id -> (if (mixesUp) history else songHistory).let { it.remove(id); it.add(0, id) } }
                return Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(204).message("x").body("".toResponseBody(null)).build()
            }
            if (req.url.queryParameter("c") == "WEB_REMIX") {
                check(req.header("Authorization") != null) { "signed, as YouTube Music's own page does" }
                mainSongPings += req.url
                if (req.url.encodedPath.endsWith("playback")) req.url.queryParameter("docid")!!.let { id -> mainSongs.remove(id); mainSongs.add(0, id); if (mixesUp) { history.remove(id); history.add(0, id) } }
                return Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(204).message("x").body("".toResponseBody(null)).build()
            }
            pings += req.url
            // What its player tells it goes into the account's history, unless that's paused.
            if (req.url.encodedPath.endsWith("playback") && !paused) req.url.queryParameter("docid")!!.let { id -> history.remove(id); history.add(0, id) }
            else if (!paused) req.url.queryParameter("docid")?.let { id -> percent[id] = (req.url.queryParameter("et")!!.toDouble() * 100 / (req.url.queryParameter("len")?.toDouble() ?: 245.0)).toInt() }
        }
        if (slow > 0 && req.url.encodedPath.endsWith("/next")) Thread.sleep(slow)
        val code = if (ended) 401 else if (broken.any { it in line }) 500 else 200
        val text = if (req.url.host.endsWith("youtube.com") && "/youtubei/" in req.url.encodedPath) ((if (req.header("X-Goog-PageId") == PAGE) {
            check("\"onBehalfOfUser\":\"$PAGE\"" in body) { "the header and the request name the same channel" }
            second(req.url.encodedPath, body)
        } else null) ?: answer(req.url.encodedPath, body)) else ""
        return Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(code).message("x").body(text.toResponseBody("application/json".toMediaType())).build()
    }
}

/** The second channel. */
const val PAGE = "117000000000000000001"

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

/** The updates folder: files by name, with ids made from their names. Can cut the line, answer with a page, or be private. */
class FakeDrive : Interceptor {
    val files = java.util.concurrent.ConcurrentHashMap<String, ByteArray>()
    val asked = CopyOnWriteArrayList<String>()
    @Volatile var shared = true
    @Volatile var offline = false
    /** Files (by name) that stop after this many bytes, once. */
    val cut = java.util.concurrent.ConcurrentHashMap<String, Int>()

    fun id(name: String) = "id_" + name.replace(Regex("[^A-Za-z0-9]"), "_")

    override fun intercept(chain: Interceptor.Chain): Response {
        val req = chain.request()
        val host = req.url.host
        if (!host.endsWith("google.com") || "drive" !in host) return chain.proceed(req)
        if (offline) throw java.net.UnknownHostException(host)
        val range = req.header("Range")
        asked += (req.url.queryParameter("id").orEmpty()) + (range?.let { " $it" }.orEmpty())
        fun answer(code: Int, type: String, body: okhttp3.ResponseBody, vararg h: Pair<String, String>) =
            Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(code).message("x").header("Content-Type", type).apply { h.forEach { header(it.first, it.second) } }.body(body).build()
        if (host == "drive.google.com") {
            val list = if (!shared) "<html><title>Sign in</title></html>" else """<div class="flip-entries">""" + files.keys.joinToString("") { """<div class="flip-entry" id="entry-${id(it)}"><div class="flip-entry-title">$it</div></div>""" } + "</div>"
            return answer(200, "text/html", list.toResponseBody("text/html".toMediaType()))
        }
        val name = files.keys.firstOrNull { id(it) == req.url.queryParameter("id") } ?: return answer(404, "text/html", "no".toResponseBody(null))
        val all = files[name]!!
        val from = range?.removePrefix("bytes=")?.substringBefore('-')?.toInt() ?: 0
        val part = all.copyOfRange(from, all.size)
        val stop = cut.remove(name)
        val source = if (stop == null) Buffer().write(part) else object : okio.Source {
            private var left = stop.toLong(); private val b = Buffer().write(part)
            override fun read(sink: Buffer, byteCount: Long): Long { if (left <= 0) throw java.io.IOException("cut"); val n = b.read(sink, minOf(left, byteCount)); left -= n; return n }
            override fun timeout() = okio.Timeout.NONE
            override fun close() {}
        }.buffer()
        val body = source.asResponseBody("application/octet-stream".toMediaType(), part.size.toLong())
        return if (from > 0) answer(206, "application/octet-stream", body, "Content-Range" to "bytes $from-${all.size - 1}/${all.size}") else answer(200, "application/octet-stream", body)
    }
}

/** Painted landscapes stand in for thumbnails. */
object Pictures {
    fun install(context: android.content.Context) {
        coil3.SingletonImageLoader.setUnsafe(coil3.ImageLoader.Builder(context).components {
            add(object : coil3.intercept.Interceptor {
                override suspend fun intercept(chain: coil3.intercept.Interceptor.Chain): coil3.request.ImageResult =
                    coil3.request.SuccessResult(paint(chain.request.data.toString()).asImage(), chain.request)
            })
        }.build())
    }

    private val skies = listOf(0xFF1B2A6B to 0xFFFF8A5C, 0xFF0B3D4F to 0xFF8FE3CF, 0xFF3A1C5A to 0xFFF6A6C1, 0xFF12406B to 0xFFBFE3FF, 0xFF5A2A12 to 0xFFFFD08A, 0xFF0A1A2F to 0xFF4C7BD9)
    private fun paint(what: String): android.graphics.Bitmap {
        // The same video has the same picture, large or small.
        val key = Regex("/vi/([^/]+)/").find(what)?.groupValues?.get(1) ?: what
        val r = java.util.Random(key.hashCode().toLong())
        val w = 640; val h = 360
        val (top, low) = skies[r.nextInt(skies.size)]
        val b = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(b)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        p.shader = android.graphics.LinearGradient(0f, 0f, 0f, h.toFloat(), top.toInt(), low.toInt(), android.graphics.Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p); p.shader = null
        p.color = 0xCCFFF3D6.toInt(); c.drawCircle(120f + r.nextInt(400), 90f + r.nextInt(90), 26f + r.nextInt(26), p)
        for (layer in 0..2) {
            val path = android.graphics.Path(); val base = 200f + layer * 55
            path.moveTo(0f, h.toFloat()); path.lineTo(0f, base)
            var x = 0f
            while (x < w) { val step = 60f + r.nextInt(90); path.quadTo(x + step / 2, base - 30 - r.nextInt(70), x + step, base + r.nextInt(24)); x += step }
            path.lineTo(w.toFloat(), h.toFloat()); path.close()
            val f = 0.55f - layer * 0.17f
            p.color = android.graphics.Color.rgb((android.graphics.Color.red(top.toInt()) * f).toInt(), (android.graphics.Color.green(top.toInt()) * f + 12).toInt(), (android.graphics.Color.blue(top.toInt()) * f + 10).toInt())
            c.drawPath(path, p)
        }
        return b
    }
}

/** A watch that writes down what it's told. */
class FakeWire : com.keval.vids.watch.Wire {
    var there = false
    val sent = java.util.concurrent.CopyOnWriteArrayList<Pair<String, ByteArray>>()
    val put = java.util.concurrent.CopyOnWriteArrayList<ByteArray>()
    override suspend fun watches(near: Boolean) = if (there) listOf("watch") else emptyList()
    override suspend fun send(to: String, path: String, bytes: ByteArray): Boolean { sent += path to bytes; return there }
    override suspend fun put(path: String, name: String, bytes: ByteArray): Boolean { put += bytes; return there }
    override suspend fun stream(to: String, path: String, write: (java.io.OutputStream) -> Unit): Boolean { val o = java.io.ByteArrayOutputStream(); write(o); sent += path to o.toByteArray(); return there }
}
