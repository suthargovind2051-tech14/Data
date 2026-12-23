package com.keval.vids

import android.app.Application
import com.keval.music.core.vids.CarTree
import com.keval.music.core.vids.VideoCatalog
import com.keval.vids.car.LibrarySource
import com.keval.vids.data.Feeds
import com.keval.vids.data.Library
import com.keval.vids.data.YtAccount
import com.keval.vids.data.Settings
import com.keval.vids.data.Updater
import com.keval.vids.player.VidsPlayer
import okhttp3.OkHttpClient
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit

open class VidsApp : Application() {
    lateinit var catalog: VideoCatalog
        private set
    lateinit var library: Library
        private set
    lateinit var settings: Settings
        private set
    /** Your YouTube account: likes, playlists, subscriptions and comments. */
    lateinit var account: YtAccount
        private set

    /** What fills Home, Shorts and Subscriptions everywhere. */
    lateinit var feeds: Feeds
        private set
    /** The menus shown in the car (Android Auto). */
    lateinit var car: CarTree
        private set

    /** New versions of the app, from the updates folder. */
    lateinit var updater: Updater
        private set

    /** One player for the whole app (the watch page, the mini player, background play, the car). */
    val player: VidsPlayer by lazy { VidsPlayer(this, catalog, library, settings, account) }

    override fun onCreate() {
        super.onCreate()
        app = this
        val http = client()
        val country = Locale.getDefault().country.takeIf { it.length == 2 } ?: "IN"
        catalog = catalog(http, country)
        library = Library(File(filesDir, "library.json"))
        settings = Settings(this)
        account = YtAccount(this, library, http).also { a ->
            a.playing = { player.playing.value }
            a.recordHistory = { settings.ytHistory.value }
        }
        feeds = Feeds(catalog, library, account)
        updater = Updater(this, settings, http)
        car = CarTree(LibrarySource(catalog, library, account, feeds))
    }

    /** The connection to YouTube (tests put a stand-in here). */
    protected open fun client(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    protected open fun catalog(http: OkHttpClient, country: String) = VideoCatalog(http, country, "en")

    companion object {
        lateinit var app: VidsApp
            private set
    }
}
