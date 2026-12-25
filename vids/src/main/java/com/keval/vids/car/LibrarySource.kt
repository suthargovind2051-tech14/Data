package com.keval.vids.car

import com.keval.music.core.vids.CarSource
import com.keval.music.core.vids.Channel
import com.keval.music.core.vids.ChannelTab
import com.keval.music.core.vids.Feed
import com.keval.music.core.vids.Hit
import com.keval.music.core.vids.PlaylistItem
import com.keval.music.core.vids.Video
import com.keval.music.core.vids.VideoCatalog
import com.keval.music.core.vids.mapItems
import com.keval.vids.BuildConfig
import com.keval.vids.data.Feeds
import com.keval.vids.data.Library
import com.keval.vids.data.YtAccount
import kotlinx.coroutines.runBlocking

/** The car's menus read the same library, account and lists as the phone's screens. */
class LibrarySource(
    private val catalog: VideoCatalog,
    private val library: Library,
    private val account: YtAccount,
    private val feeds: Feeds,
) : CarSource {
    private val data get() = library.data.value
    override val appName = BuildConfig.APP_NAME
    override val signedIn get() = account.state.value.signedIn
    override val signInEnded get() = account.state.value.ended
    override val history get() = data.history
    override val videos get() = data.videos
    override val liked get() = data.liked
    override val later get() = data.later
    override val channels get() = data.subs
    override val playlists get() = data.ytPlaylists
    override val topics get() = feeds.topics.value.filter { it != Feeds.ALL }

    override fun suggestions(): Feed<Hit> = runBlocking { feeds.home(Feeds.ALL) }
    override fun lastSuggestions(): List<Hit> = feeds.lastHome(12 * 3_600_000L)
    override fun subscriptions(): Feed<Video> = runBlocking { feeds.subscriptions() }
    override fun topic(name: String): Feed<Hit> = runBlocking { feeds.home(name) }
    override fun playlist(item: PlaylistItem): Feed<Video> = feeds.playlist(item)
    override fun channel(channel: Channel): Feed<Video> = catalog.channelTab(catalog.channel(channel.url), ChannelTab.VIDEOS).mapItems { (it as? Hit.V)?.video }
    override fun search(query: String): Feed<Hit> = feeds.search(query)
    override fun rest(kind: String): Feed<Video>? = if (signedIn) account.savedFeed(kind) else null
}
