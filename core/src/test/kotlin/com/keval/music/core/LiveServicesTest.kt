package com.keval.music.core

import com.keval.music.core.jam.JamFx
import com.keval.music.core.jam.JamIdentity
import com.keval.music.core.jam.JamSession
import com.keval.music.core.jam.JamState
import com.keval.music.core.jam.MqttTransport
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Talks to the real free services. Runs only with LIVE_TESTS=1 (in CI), because this sandbox
 * can't reach them.
 */
class LiveServicesTest {
    private val live = System.getenv("LIVE_TESTS") == "1"

    @Test fun audiusSearchTrendingAndStream() {
        if (!live) return
        val api = AudiusApi(log = { println("[audius] $it") })
        val trending = api.trending()
        println("trending: ${trending.take(5).map { "${it.title} — ${it.artist} (${it.durationSec}s)" }}")
        assertTrue(trending.isNotEmpty())
        val lofi = api.trending("Lo-Fi")
        println("lofi: ${lofi.take(3).map { it.title }}")
        val search = api.search("lofi")
        println("search: ${search.take(5).map { it.title }}")
        assertTrue(search.isNotEmpty())
        val url = api.streamUrl(search.first())
        val client = YouTubeApi.defaultClient().newBuilder().followRedirects(true).build()
        client.newCall(okhttp3.Request.Builder().url(url).header("Range", "bytes=0-1023").build()).execute().use {
            println("stream $url -> ${it.code} ${it.header("Content-Type")} ${it.request.url.host}")
            assertTrue(it.code in 200..206)
        }
    }

    @Test fun youTubeMusicIndiaSearchChartAndStream() {
        if (!live) return
        val yt = YouTubeMusic(log = { println("[ytmusic] $it") })
        val t0 = System.currentTimeMillis()
        val songs = yt.search("arijit singh")
        println("search: ${songs.take(5).map { "${it.title} — ${it.artist} (${it.durationSec}s)" }} in ${System.currentTimeMillis() - t0} ms")
        assertTrue(songs.size >= 5)
        val artists = yt.searchArtists("arijit singh")
        println("artists: ${artists.take(3)}")
        assertTrue(artists.isNotEmpty() && artists.first().photo.isNotBlank(), "artist search should return photos")
        println("artist(): ${yt.artist("Shreya Ghoshal")}")
        println("suggestions: ${runCatching { yt.suggestions("kesar") }.getOrElse { it.toString() }}")
        println("chart: ${runCatching { yt.trendingChart().take(5).map { "${it.title} — ${it.artist}" } }.getOrElse { it.toString() }}")
        val t1 = System.currentTimeMillis()
        val source = yt.stream(songs.first().videoId)
        println("stream ${source.label} ${source.mimeType} expires=${source.expiresAtMs} in ${System.currentTimeMillis() - t1} ms")
        println("related: ${yt.related(songs.first().videoId).take(5).map { it.title }}")
        val client = YouTubeApi.defaultClient()
        client.newCall(
            okhttp3.Request.Builder().url(source.url).header("Range", "bytes=0-65535")
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0").build(),
        ).execute().use {
            println("stream bytes -> ${it.code} ${it.header("Content-Type")} ${it.body?.bytes()?.size}")
            assertTrue(it.code in 200..206)
        }
        assertTrue(source.bitrateKbps >= 100, "expected high quality audio, got ${source.label}")
    }

    @Test fun jamOverPublicRelay() {
        if (!live) return
        for (broker in MqttTransport.BROKERS) {
            println("trying $broker")
            val got = CountDownLatch(1)
            val fx = CountDownLatch(1)
            val listenerStates = java.util.concurrent.LinkedBlockingQueue<JamState>()
            val host = runCatching {
                JamSession.host(MqttTransport(broker, log = { println("[host] $it") }), JamIdentity.generate(), "h", "Host", "CI room", object : JamSession.Events {
                    override fun onFx(fx: JamFx) { println("host got fx ${fx.emoji}") }
                })
            }.getOrElse { println("host connect failed: $it"); continue }
            val listener = JamSession.join(MqttTransport(broker, log = { println("[listener] $it") }), host.code, "l", "Listener", object : JamSession.Events {
                override fun onState(state: JamState) { println("listener state seq=${state.seq} name=${state.name}"); listenerStates.offer(state); got.countDown() }
                override fun onFx(f: JamFx) { println("listener got fx ${f.emoji}"); fx.countDown() }
            })
            val ok = got.await(15, TimeUnit.SECONDS)
            host.react("🔥")
            val fxOk = fx.await(10, TimeUnit.SECONDS)
            println("$broker: state=$ok fx=$fxOk")
            if (ok) {
                // Later changes must reach the listener too: a song, a seek, a new song, a pause.
                val a = Track("dQw4w9WgXcQ", "Song A", "Artist")
                val b = Track("kJQP7kiw5Fk", "Song B", "Artist")
                fun waitFor(what: String, check: (JamState) -> Boolean) {
                    val deadline = System.currentTimeMillis() + 15_000
                    while (System.currentTimeMillis() < deadline) {
                        val st = listenerStates.poll(500, TimeUnit.MILLISECONDS) ?: continue
                        if (check(st)) { println("listener saw: $what (seq=${st.seq})"); return }
                    }
                    throw AssertionError("listener never saw: $what via $broker")
                }
                host.setPlayback(a, 0, true); waitFor("song A playing") { it.playback.track?.videoId == a.videoId && it.playback.playing }
                host.setPlayback(a, 90_000, true); waitFor("seek to 1:30") { it.playback.positionMs == 90_000L }
                host.playNow(b); waitFor("song B") { it.playback.track?.videoId == b.videoId }
                host.setPlayback(b, 12_000, false); waitFor("pause") { it.playback.track?.videoId == b.videoId && !it.playback.playing }
            }
            listener.leave(); host.end()
            if (ok) return
        }
        throw AssertionError("No public relay worked")
    }

    @Test fun youTubeVideoQualities() {
        if (!live) return
        val yt = YouTubeMusic(log = { println("[yt] $it") })
        val list = yt.videoStreams("BddP6PYo2gs") // Kesariya
        println("videos: ${list.map { "${it.label} ${it.codec} muxed=${it.muxed}" }}")
        assertTrue(list.any { !it.muxed && it.height >= 720 })
        val pick = YouTubeMusic.pickVideo(list, 720)!!
        val client = YouTubeApi.defaultClient()
        client.newCall(okhttp3.Request.Builder().url(pick.url).header("Range", "bytes=0-1023").header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0").build()).execute().use {
            println("video ${pick.label} -> ${it.code} ${it.header("Content-Type")}")
            assertTrue(it.code in 200..206)
        }
    }

    @Test fun artistCatalogLatestAndPopular() {
        if (!live) return
        val yt = YouTubeMusic(log = { println("[yt] $it") })
        val p = yt.catalogPager(ArtistCatalog.query("Aditya Gadhvi", ArtistCatalog.Kind.ALL, null))
        val all = p.next() + p.next()
        val latest = ArtistCatalog.apply(all, "Aditya Gadhvi", ArtistCatalog.Sort.LATEST, ArtistCatalog.Kind.ALL, null)
        println("latest: ${latest.take(6).map { "${it.track.title} (${it.year})" }}")
        val popular = ArtistCatalog.apply(all, "Aditya Gadhvi", ArtistCatalog.Sort.POPULAR, ArtistCatalog.Kind.ALL, null)
        println("popular: ${popular.take(6).map { "${it.track.title} (${it.views})" }}")
        println("new from: ${yt.latest("Aditya Gadhvi").take(6).map { it.title }}")
        assertTrue(latest.size >= 5)
    }
}
