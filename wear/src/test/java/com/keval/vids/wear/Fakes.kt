package com.keval.vids.wear

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import com.keval.music.core.LyricLine
import com.keval.music.core.Lyrics
import com.keval.music.core.VideoSource
import com.keval.music.core.vids.Feed
import com.keval.music.core.vids.Hit
import com.keval.music.core.vids.MusicCatalog
import com.keval.music.core.vids.MusicFilter
import com.keval.music.core.vids.MusicItem
import com.keval.music.core.vids.MusicPage
import com.keval.music.core.vids.MusicShelf
import com.keval.music.core.vids.RefusedException
import com.keval.music.core.vids.SearchFilter
import com.keval.music.core.vids.Video
import com.keval.music.core.vids.VideoCatalog
import com.keval.music.core.vids.Watch
import com.keval.music.core.watch.ListAnswer
import com.keval.music.core.watch.PhoneNow
import com.keval.music.core.watch.Ask
import com.keval.music.core.watch.WatchLink
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.OkHttpClient
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class FakeAround : Around {
    override var moved: () -> Unit = {}
    override val buds = MutableStateFlow(true)
    override val online = MutableStateFlow(true)
    override val volume = MutableStateFlow(9)
    override val volumeMax = 15
    var wifi = 0
    override fun volume(step: Int) { volume.value = (volume.value + step).coerceIn(0, 15) }
    override suspend fun wifi() { wifi++ }
    override fun releaseWifi() { wifi = 0 }
}

class FakeLink : Link {
    override val near = MutableStateFlow(false)
    override val now = MutableStateFlow<PhoneNow?>(null)
    val sent = java.util.concurrent.CopyOnWriteArrayList<Pair<String, ByteArray>>()
    val asks get() = sent.filter { it.first == WatchLink.DO }.map { WatchLink.read<Ask>(it.second)!! }
    var lists: Map<String, List<Video>> = emptyMap()
    override suspend fun send(path: String, bytes: ByteArray): Boolean { if (near.value) sent += path to bytes; return near.value }
    override suspend fun open(id: String) = lists[id]?.let { ListAnswer(1, it) }
    override fun look() {}
}

/** YouTube's stand-in: every song and video is the same short sound from a file. */
class FakeVideos(private val sound: () -> File) : VideoCatalog(OkHttpClient()) {
    val asked = java.util.concurrent.CopyOnWriteArrayList<String>()
    var refuse = false
    val broken = HashSet<String>()
    /** Videos asked for the long way round, as the phone app does. */
    val long = java.util.concurrent.CopyOnWriteArrayList<String>()
    override fun links(id: String): Watch {
        asked += id
        if (refuse) throw RefusedException()
        if (id in broken) error("broken")
        val url = "file://" + sound().path
        return Watch(Video(id, "Title", "By"), "", -1, -1, emptyList(), emptyList(), listOf(VideoSource(360, 30, url, "video/mp4", "avc1", true, 0), VideoSource(1080, 30, "file:///none", "video/mp4", "avc1", true, 0)), url, "", 0, "", emptyList(), 0)
    }
    override fun watch(id: String): Watch = links(id).also { long += id }.copy(related = listOf(film(8), film(9)))
    override fun related(id: String): List<Video> = listOf(film(8), film(9))
    override fun search(query: String, filter: SearchFilter): Feed<Hit> = if (refuse) throw RefusedException() else Feed(listOf(Hit.V(film(1)), Hit.V(film(2))))
    override fun playlist(url: String): Feed<Video> = Feed(listOf(song(5), song(6)))
}

class FakeSongs : MusicCatalog(OkHttpClient()) {
    var radios = 0
    override fun radio(videoId: String): List<Video> { radios++; return (10..14).map(::song) }
    override fun searchPhone(query: String) = MusicPage(listOf(MusicShelf("", listOf(MusicItem.Song(song(1)), MusicItem.Song(song(2))))))
    override fun search(query: String, filter: MusicFilter) = searchPhone(query)
}

val NAMES = listOf("Evening on the Ghats", "Paper Boats", "Slow Train Home", "Rang", "Night Bus", "Side B", "Long Way to Jaipur", "Aakhri Dhoop")
fun song(n: Int) = Video("song%07d".format(n), NAMES.getOrElse(n) { "Song $n" }, listOf("Mira and the Hills", "Open Road", "Curious Atlas")[n % 3], thumb = Art.of(n), durationSec = 240)
fun film(n: Int) = Video("film%07d".format(n), listOf("Kite makers of the old city", "Sailing home at sunset", "Moonrise over the valley").getOrElse(n) { "Film $n" }, "Curious Atlas", thumb = Art.of(n + 3), durationSec = 760)
fun own(n: Int) = "local:$n"

/** Covers drawn for the tests. */
object Art {
    private val dir = File(System.getProperty("java.io.tmpdir"), "duet-art").apply { mkdirs() }
    private val colours = listOf(0xFF8D5358, 0xFF13639B, 0xFFBB3527, 0xFF552660, 0xFF214B5B, 0xFFA35220, 0xFFA02C4D).map { it.toInt() }
    fun of(n: Int): String {
        val f = File(dir, "a$n.png")
        if (!f.exists()) {
            val b = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888); val c = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.shader = LinearGradient(0f, 0f, 160f, 160f, colours[n % colours.size], 0xFFF2C9A0.toInt(), Shader.TileMode.CLAMP); c.drawRect(0f, 0f, 160f, 160f, p)
            p.shader = null; p.color = 0x66FFFFFF; c.drawCircle(110f, 52f, 26f, p); p.color = 0x88000000.toInt(); c.drawCircle(60f, 190f, 90f, p)
            f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        return "file://${f.path}"
    }
}

/** A quiet sound of [sec] seconds. */
fun wav(f: File, sec: Int = 30): File {
    val rate = 8_000; val n = rate * sec * 2
    val b = ByteBuffer.allocate(44 + n).order(ByteOrder.LITTLE_ENDIAN)
    b.put("RIFF".toByteArray()).putInt(36 + n).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16).put("data".toByteArray()).putInt(n)
    f.writeBytes(b.array()); return f
}

class FakeWatch : WatchApp() {
    override fun onCreate() { super.onCreate(); org.robolectric.Shadows.shadowOf(this).declareComponentUnbindable(android.content.ComponentName(this, PlayService::class.java)) }
    val air = FakeAround()
    val phone = FakeLink()
    val sound by lazy { wav(File(cacheDir, "sound.wav"), 300) }
    val tube by lazy { FakeVideos { sound } }
    val tunes = FakeSongs()
    override fun surroundings(): Around = air
    override fun way(): Link = phone
    override fun videos() = tube
    override fun songs() = tunes
    override fun words(v: Video): List<Lyrics> = if (v.id == song(6).id) listOf(Lyrics(listOf(LyricLine(0, "\u0928\u0926\u0940 \u0915\u0947 \u0915\u093f\u0928\u093e\u0930\u0947"), LyricLine(60_000, "\u0928\u093e\u0935 \u0938\u094b\u0924\u0940 \u0939\u0948"), LyricLine(120_000, "\u0930\u093e\u0924 \u092d\u0930")))) else listOf(Lyrics(listOf(LyricLine(0, "The river keeps the light we left"), LyricLine(60_000, "and carries it a little way"), LyricLine(120_000, "Stay until the lamps go out"))))
}

/** The stand-in sound card swallows a whole song at once. Without it the song goes by the clock. */
fun FakeWatch.byTheClock() { player.exo.trackSelectionParameters = player.exo.trackSelectionParameters.buildUpon().setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_AUDIO, true).build() }

/** Lets the app work until [what] is so. */
fun until(what: String, ms: Long = 8_000, so: () -> Boolean) {
    val end = System.currentTimeMillis() + ms
    while (!so()) {
        if (System.currentTimeMillis() > end) throw AssertionError("Not in time: $what")
        org.robolectric.shadows.ShadowLooper.idleMainLooper(20, java.util.concurrent.TimeUnit.MILLISECONDS); Thread.sleep(5)
    }
}
