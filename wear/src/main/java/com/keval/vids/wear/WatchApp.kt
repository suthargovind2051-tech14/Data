package com.keval.vids.wear

import android.app.Application
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.allowRgb565
import com.keval.music.core.Lyrics
import com.keval.music.core.LyricsApi
import com.keval.music.core.Track
import com.keval.music.core.vids.MusicCatalog
import com.keval.music.core.vids.Video
import com.keval.music.core.vids.VideoCatalog
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.Path.Companion.toOkioPath
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

@OptIn(kotlinx.coroutines.FlowPreview::class)
open class WatchApp : Application() {
    val scope = MainScope()
    val http by lazy { client() }
    val store by lazy { Store(filesDir) }
    // YouTube's links only work from the address they were asked for from. A connection kept open from
    // before a change of network would ask from the old address, and the video would be refused.
    val around: Around by lazy { surroundings().also { a -> a.moved = {
        // At once where that's allowed, so that nothing is asked over the old way in between.
        if (android.os.Looper.myLooper() == mainLooper) kotlin.concurrent.thread { http.connectionPool.evictAll() } else http.connectionPool.evictAll()
    } } }
    val link: Link by lazy { way() }
    val catalog: VideoCatalog by lazy { videos() }
    val music: MusicCatalog by lazy { songs() }
    val player by lazy { WatchPlayer(this, catalog, music, store, around, scope, ::text) }
    val tv by lazy { Tv(this, scope, around) }
    val deck by lazy { Deck(player, store, link, tv, around, catalog, music, ::words, scope).also { follow(it) } }

    /** The tile and the watch face show the song or video of the moment. */
    private fun follow(d: Deck) {
        scope.launch {
            d.state.map { s -> Triple(s.video?.id, s.playing || s.loading, s.out) }.distinctUntilChanged().drop(1).debounce(400).collect { Face.refresh(this@WatchApp) }
        }
    }

    protected open fun client(): OkHttpClient = OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()
    protected open fun surroundings(): Around = RealAround(this)
    protected open fun way(): Link = RealLink(this, scope)
    protected open fun videos() = VideoCatalog(http, COUNTRY, "en")
    protected open fun songs() = MusicCatalog(http, { null }, COUNTRY)
    protected open fun words(v: Video): List<Lyrics> = LyricsApi(http).all(Track(v.id, v.title, v.channel, v.durationSec))

    /** A file of words from the web, such as captions. */
    protected open fun text(url: String): String =
        http.newCall(Request.Builder().url(url).header("User-Agent", Streams.USER_AGENT).build()).execute().use { r -> if (!r.isSuccessful) throw IOException("${r.code}"); r.body!!.string() }

    override fun onCreate() {
        super.onCreate()
        coil3.SingletonImageLoader.setSafe { c ->
            coil3.ImageLoader.Builder(c)
                .components { add(OkHttpNetworkFetcherFactory(callFactory = { http })) }
                .memoryCache { MemoryCache.Builder().maxSizePercent(c, 0.12).build() }
                .diskCache { DiskCache.Builder().directory(File(cacheDir, "pictures").toOkioPath()).maxSizeBytes(40L * 1024 * 1024).build() }
                .allowRgb565(true)
                .build()
        }
    }

    private companion object { const val COUNTRY = "IN" }
}
