package com.keval.vids

import com.keval.vids.data.LastHome
import okio.Path.Companion.toOkioPath
import coil3.request.crossfade
import coil3.request.allowRgb565
import android.app.Application
import com.keval.music.core.vids.CarTree
import com.keval.music.core.vids.VideoCatalog
import com.keval.vids.car.LibrarySource
import com.keval.vids.car.SongsSource
import com.keval.music.core.vids.CarMenus
import com.keval.music.core.vids.CarSongs
import com.keval.vids.data.Feeds
import com.keval.vids.data.Songs
import com.keval.music.core.LyricsApi
import com.keval.music.core.vids.MusicCatalog
import com.keval.vids.data.country
import com.keval.vids.data.Library
import com.keval.vids.data.YtAccount
import com.keval.vids.data.Settings
import com.keval.vids.data.Updater
import com.keval.vids.player.VidsPlayer
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

open class VidsApp : Application() {
    lateinit var catalog: VideoCatalog
        private set
    lateinit var library: Library
        private set
    lateinit var settings: Settings
        private set
    /** One pool of connections for everything. */
    lateinit var http: OkHttpClient
        private set
    /** Your YouTube account: likes, playlists, subscriptions and comments. */
    lateinit var account: YtAccount
        private set

    /** What fills Home, Shorts and Subscriptions everywhere. */
    lateinit var feeds: Feeds
        private set
    /** What fills the Music side. */
    lateinit var songs: Songs
        private set
    /** The menus shown in the car (Android Auto): the Music side. */
    lateinit var car: CarMenus
        private set
    /** Finds what's asked for by voice on the Video side. */
    lateinit var videoMenus: CarTree
        private set

    /** New versions of the app, from the updates folder. */
    lateinit var updater: Updater
        private set

    /** One player for the whole app (the watch page, the mini player, background play, the car). */
    val scope = kotlinx.coroutines.MainScope()
    /** Play on TV: the phone's end, and the TV's. */
    val remote by lazy { com.keval.vids.tv.TvRemote(this) }
    val receiver by lazy { com.keval.vids.tv.TvReceiver(this) }
    /** The watch app's other end. */
    val watchSide by lazy { com.keval.vids.watch.WatchSide(this, wire()) }
    protected open fun wire(): com.keval.vids.watch.Wire = com.keval.vids.watch.GoogleWire(this)
    /** What you heard, month by month; only on this device. */
    val months by lazy { com.keval.music.core.vids.Months(File(filesDir, "months.json")) { java.time.YearMonth.now().toString() }.also { m -> heardMonths.value = m.all; m.onChange = { heardMonths.value = it } } }
    /** Live chats, posts and what people watch again. */
    open val extras by lazy { com.keval.music.core.vids.Extras(http, country(this)) }
    /** How long you watched, day by day. */
    val clock by lazy { com.keval.vids.data.Clock(File(filesDir, "clock.txt")) }
    val heardMonths = kotlinx.coroutines.flow.MutableStateFlow<List<com.keval.music.core.vids.Month>>(emptyList())
    private val made = lazy {
        VidsPlayer(this, catalog, library, settings, account) { songs.catalog }.also { p ->
            val list = com.keval.music.core.vids.Sponsors(http)
            p.sponsors = list::of
            p.heard = { v, ms -> months.heard(v, ms) }
            p.graph = extras::replayed
            p.fetchWords = { url -> http.newCall(okhttp3.Request.Builder().url(url).header("User-Agent", com.keval.vids.player.Sources.USER_AGENT).build()).execute().use { r -> if (!r.isSuccessful) throw java.io.IOException("Captions: ${r.code}"); r.body?.string().orEmpty() } }
            p.ticked = { ms, song -> clock.played(ms, song, android.os.SystemClock.elapsedRealtime()) }
            com.keval.vids.widget.PlayerWidget.follow(this, p, scope); com.keval.vids.widget.RecordWidget.follow(this, p, scope)
            p.toTv = { !p.inCar && remote.on }
            p.elsewhere = { v, l, ms, song, title -> !p.inCar && remote.send(v, l, ms ?: 0, song, title) }
        }
    }
    val player: VidsPlayer by made
    /** The player, when something needed it already. */
    val playerNow: VidsPlayer? get() = if (made.isInitialized()) player else null
    /** Answers out loud what was asked for with the app's own microphone. */
    val speaker by lazy { com.keval.vids.player.Speaker(this) }

    /** YouTube Music (a stand-in in tests). */
    open fun musicCatalog(http: OkHttpClient, country: String): MusicCatalog = MusicCatalog(http, { account.musicWeb }, country)

    /** Goes up when Home has to be loaded again, because a setting changed what's on it. */
    val homeAgain = kotlinx.coroutines.flow.MutableStateFlow(0)
    /** The app's screens that are open now. */
    @Volatile var screens = 0
    /** Ends the process, once what was written down is on disk, unless the app was opened again. */
    fun endSoon() {
        android.os.Handler(mainLooper).postDelayed({ if (screens == 0) end() }, 800)
    }
    protected open fun end() { android.os.Process.killProcess(android.os.Process.myPid()) }

    override fun onCreate() {
        super.onCreate()
        app = this
        http = client()
        val country = country(this)
        catalog = catalog(http, country)
        library = Library(File(filesDir, "library.json"))
        settings = Settings(this)
        library.quiet = { settings.private.value }
        account = YtAccount(this, library, http, country).also { a ->
            a.playing = { player.playing.value }
            a.recordHistory = { settings.ytHistory.value }
            a.quiet = { settings.private.value }
            a.recordSongs = { settings.musicHistory.value }
            a.watching = { player.video.value?.id }
        }
        if (account.music.wasNowhere) settings.musicHistory.value = false
        feeds = Feeds(catalog, library, account, LastHome(File(filesDir, "home.json"))).also { it.videosOnly = { settings.videosOnly.value } }
        songs = Songs(musicCatalog(http, country), library, account, LyricsApi(http), country).also { it.letters = { settings.letters.value } }
        pictures(http)
        // Asking Android which videos it can decode takes a moment the first time: done before the first video needs it.
        kotlin.concurrent.thread(name = "warm-up", priority = Thread.MIN_PRIORITY) { com.keval.vids.player.Codecs.warm() }
        updater = Updater(this, settings, http)
        watchSide.start()
        com.keval.vids.data.News.plan(this, settings.updateNews.value)
        val beside = java.util.concurrent.Executors.newFixedThreadPool(3) { r -> Thread(r, "car").apply { isDaemon = true } }
        videoMenus = CarTree(LibrarySource(catalog, library, account, feeds), beside = { work -> beside.execute(work) })
        car = CarSongs(SongsSource(songs, library, account), beside = { work -> beside.execute(work) })
    }

    /**
     * Pictures share the app's connections, stay in memory and on disk (so lists you've seen draw at
     * once, also offline), and fade in unless animations are off or the device is a slow one.
     */
    private fun pictures(http: OkHttpClient) {
        val slow = (getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager).isLowRamDevice
        coil3.SingletonImageLoader.setSafe { ctx ->
            coil3.ImageLoader.Builder(ctx)
                .components { add(com.keval.vids.data.SharpPictures()); add(coil3.network.okhttp.OkHttpNetworkFetcherFactory(callFactory = { http })) }
                .memoryCache { coil3.memory.MemoryCache.Builder().maxSizePercent(ctx, if (slow) 0.12 else 0.22).build() }
                .diskCache { coil3.disk.DiskCache.Builder().directory(File(cacheDir, "pictures").toOkioPath()).maxSizeBytes(160L * 1024 * 1024).build() }
                .apply {
                    val still = android.provider.Settings.Global.getFloat(contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
                    if (!slow && !still) crossfade(160)
                    if (slow) allowRgb565(true)
                }
                .build()
        }
    }

    /** The connection to YouTube (tests put a stand-in here). */
    protected open fun client(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    protected open fun catalog(http: OkHttpClient, country: String) = VideoCatalog(http, country, "en", extras)

    companion object {
        lateinit var app: VidsApp
            private set
    }
}
