package com.keval.vids.car

import com.keval.music.core.vids.Feed
import com.keval.music.core.vids.MusicFilter
import com.keval.music.core.vids.MusicItem
import com.keval.music.core.vids.MusicShelf
import com.keval.music.core.vids.SongSource
import com.keval.music.core.vids.Video
import com.keval.vids.BuildConfig
import com.keval.vids.data.Library
import com.keval.vids.data.Songs
import com.keval.vids.data.YtAccount
import kotlinx.coroutines.runBlocking

/** The car's music menus read the same lists as the Music side on the phone. */
class SongsSource(private val songs: Songs, private val library: Library, private val account: YtAccount) : SongSource {
    override val appName = BuildConfig.APP_NAME
    override val signedIn get() = account.state.value.signedIn
    override val signInEnded get() = account.state.value.ended
    override val apart get() = account.music.state.value.channel != null
    override val played: List<Video> get() = library.data.value.songs
    override fun home(): Feed<MusicShelf> = runBlocking { songs.home() }
    override fun explore(): Feed<MusicShelf> = songs.explore()
    override fun library(): List<MusicShelf> = songs.library().items
    override fun open(group: MusicItem.Group): Feed<MusicShelf> = songs.open(group).let { p -> Feed(p.shelves, p.next?.let { n -> { songs.rest(n) } }) }
    override fun search(query: String, filter: MusicFilter): List<MusicItem> = songs.search(query, filter).items
}
