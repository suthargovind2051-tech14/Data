package com.keval.music.core

import com.keval.music.core.vids.ChannelTab
import com.keval.music.core.vids.Hit
import com.keval.music.core.vids.SearchFilter
import com.keval.music.core.vids.VideoCatalog
import kotlin.test.Test
import kotlin.test.assertTrue

/** Talks to YouTube for the Vids app. Runs only with LIVE_TESTS=1. */
class VidsLiveTest {
    private val live = System.getenv("LIVE_TESTS") == "1"

    @Test
    fun catalogWorksEndToEnd() {
        if (!live) return
        val cat = VideoCatalog(YouTubeApi.defaultClient(), "IN", "en")
        println("kiosks: ${cat.kiosks()}")
        for (k in listOf("trending_music", "trending_gaming", "trending_movies_and_shows", "live")) {
            val f = runCatching { cat.kiosk(k) }
            println("kiosk $k -> ${f.map { "${it.items.size} items, more=${it.hasMore}, first=${it.items.firstOrNull()?.title}" }.getOrElse { "failed: ${it.message}" }}")
        }

        val search = cat.search("4k drive western ghats", SearchFilter.ALL)
        println("search: ${search.items.size} hits, more=${search.hasMore}; kinds=${search.items.groupingBy { it::class.simpleName }.eachCount()}")
        val more = search.more()
        println("search page 2: ${more.items.size} hits")
        val video = search.items.filterIsInstance<Hit.V>().map { it.video }.first { !it.live && it.durationSec > 60 }
        println("video: ${video.id} '${video.title}' by ${video.channel} ${video.durationSec}s views=${video.views} '${video.uploaded}' thumb=${video.thumb.take(60)}")

        val w = cat.watch(video.id)
        println("watch: sizes=${w.sources.map { it.label + "/" + it.codec.substringBefore('.') + (if (com.keval.music.core.vids.Quality.isHdr(it.codec)) "-HDR" else "") + (if (it.muxed) "+sound" else "") }}")
        println("watch: audio=${w.audioMime} ${w.audioKbps} kbps; chapters=${w.chapters.size}; related=${w.related.size}; captions=${w.captions.map { it.tag + (if (it.auto) "(auto)" else "") + " " + it.mime }.take(4)}")
        println("watch: likes=${w.likes} subs=${w.subscribers} desc=${w.description.take(80).replace('\n', ' ')}")
        assertTrue(w.sources.isNotEmpty())
        assertTrue(w.audioUrl.isNotBlank())

        val comments = runCatching { cat.comments(video.id) }
        println("comments: ${comments.map { "${it.items.size}, first=${it.items.firstOrNull()?.author}: ${it.items.firstOrNull()?.text?.take(50)}" }.getOrElse { "failed: ${it.message}" }}")

        val ch = cat.channel(video.channelUrl)
        println("channel: ${ch.channel.name} subs=${ch.channel.subscribers} tabs=${ch.tabs} banner=${ch.banner.isNotBlank()} avatar=${ch.channel.avatar.isNotBlank()}")
        val vids = cat.channelTab(ch, ChannelTab.VIDEOS)
        println("channel videos: ${vids.items.size}, first=${(vids.items.firstOrNull() as? Hit.V)?.video?.let { it.title + " / " + it.uploaded + " / at=" + it.uploadedAt }}")
        if (ChannelTab.SHORTS in ch.tabs) println("channel shorts: ${cat.channelTab(ch, ChannelTab.SHORTS).items.size}")

        val shorts = cat.search("#shorts", SearchFilter.VIDEOS)
        val sv = shorts.items.filterIsInstance<Hit.V>().map { it.video }
        println("shorts search: ${sv.size} videos, flagged short=${sv.count { it.short }}, <=62s=${sv.count { it.durationSec in 1..62 }}")
        sv.firstOrNull { it.short }?.let { s ->
            val sw = cat.watch(s.id)
            println("short watch: sizes=${sw.sources.map { it.label + "/" + it.codec.substringBefore('.') }}")
        }

        val playlists = cat.search("road trip songs", SearchFilter.PLAYLISTS).items.filterIsInstance<Hit.P>()
        println("playlists: ${playlists.size}, first=${playlists.firstOrNull()?.playlist?.name}")
        playlists.firstOrNull()?.let { p -> println("playlist videos: ${cat.playlist(p.playlist.url).items.size}") }

        println("suggestions: ${cat.suggestions("monsoon dr")}")

        // fps check: a 60 fps gameplay video should list 60 fps sizes.
        val game = cat.search("4k 60fps gameplay", SearchFilter.VIDEOS).items.filterIsInstance<Hit.V>().map { it.video }.first { !it.live && it.durationSec > 60 }
        val gw = cat.watch(game.id)
        println("fps check '${game.title.take(50)}': ${gw.sources.map { it.height.toString() + "p" + it.fps + "/" + it.codec.substringBefore('.') + (if (com.keval.music.core.vids.Quality.isHdr(it.codec)) "-HDR" else "") }}")

        val trending = runCatching { cat.kiosk("Trending") }
        println("kiosk Trending -> ${trending.map { "${it.items.size} items, shorts=${it.items.count { v -> v.short }}, first=${it.items.firstOrNull()?.title}" }.getOrElse { "failed: ${it.message}" }}")
        val allShorts = cat.search("#shorts", SearchFilter.ALL).items.filterIsInstance<Hit.V>().map { it.video }
        println("shorts ALL search: ${allShorts.size}, flagged=${allShorts.count { it.short }}")
        if (ChannelTab.SHORTS in ch.tabs) {
            val st = cat.channelTab(ch, ChannelTab.SHORTS).items.filterIsInstance<Hit.V>().map { it.video }
            println("channel shorts flagged=${st.count { it.short }} of ${st.size}; durations=${st.take(5).map { it.durationSec }}; views=${st.take(3).map { it.views }}; thumb=${st.firstOrNull()?.thumb?.take(70)}")
            st.firstOrNull()?.let { s ->
                val sw = cat.watch(s.id)
                println("channel short watch: sizes=${sw.sources.map { it.label + "/" + it.codec.substringBefore('.') }} related=${sw.related.size} relatedShorts=${sw.related.count { it.short }}")
            }
        }
    }
}
