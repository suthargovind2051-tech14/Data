package com.keval.music.core

import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class YouTubeMusicTest {
    private fun stream(
        id: String,
        kbps: Int,
        format: MediaFormat,
        delivery: DeliveryMethod = DeliveryMethod.PROGRESSIVE_HTTP,
        type: AudioTrackType? = null,
    ): AudioStream = AudioStream.Builder()
        .setId(id)
        .setContent("https://rr1.googlevideo.com/videoplayback?id=$id&expire=1800000000", true)
        .setMediaFormat(format)
        .setDeliveryMethod(delivery)
        .setAverageBitrate(kbps)
        .apply { if (type != null) setAudioTrackType(type) }
        .build()

    @Test fun picksTheHighestBitratePlayableStream() {
        val best = YouTubeMusic.pickBest(
            listOf(
                stream("140", 129, MediaFormat.M4A),
                stream("251", 160, MediaFormat.WEBMA_OPUS),
                stream("250", 70, MediaFormat.WEBMA_OPUS),
                // DASH-only and dubbed tracks are never picked.
                stream("774", 256, MediaFormat.WEBMA_OPUS, delivery = DeliveryMethod.DASH),
                stream("251-dub", 200, MediaFormat.WEBMA_OPUS, type = AudioTrackType.DUBBED),
            ),
        )
        assertEquals("251", best?.id)
    }

    @Test fun qualityCapPicksTheBestUnderIt() {
        val all = listOf(stream("140", 129, MediaFormat.M4A), stream("251", 160, MediaFormat.WEBMA_OPUS), stream("250", 70, MediaFormat.WEBMA_OPUS), stream("249", 50, MediaFormat.WEBMA_OPUS))
        assertEquals("251", YouTubeMusic.pickBest(all)?.id)
        assertEquals("140", YouTubeMusic.pickBest(all, capKbps = 130)?.id)
        assertEquals("250", YouTubeMusic.pickBest(all, capKbps = 70)?.id)
        assertEquals("249", YouTubeMusic.pickBest(all, capKbps = 20)?.id)
    }

    @Test fun noPlayableStreamMeansNull() {
        assertNull(YouTubeMusic.pickBest(listOf(stream("774", 256, MediaFormat.WEBMA_OPUS, delivery = DeliveryMethod.DASH))))
    }

    @Test fun readsLinkExpiry() {
        assertEquals(1_800_000_000_000, YouTubeMusic.expiryOf("https://x.googlevideo.com/videoplayback?a=1&expire=1800000000&b=2", 0))
        assertEquals(5 * 3600_000L + 42, YouTubeMusic.expiryOf("https://example.com/a.mp3", 42))
    }

    @Test fun labelsQuality() {
        assertEquals("Opus · 160 kbps", AudioSource("v", "u", "audio/webm", "opus", 160, 0).label)
        assertEquals("AAC · 129 kbps", AudioSource("v", "u", "audio/mp4", "mp4a.40.2", 129, 0).label)
        assertEquals("AAC · 129 kbps", AudioSource("v", "u", "audio/mp4", "", 129, 0).label)
    }

    @Test fun songResultsBecomeTracksWithSquareArt() {
        val song = StreamInfoItem(0, "https://music.youtube.com/watch?v=abcdefghijk", "Tum Hi Ho", StreamType.VIDEO_STREAM).apply {
            uploaderName = "Arijit Singh - Topic"
            duration = 262
            thumbnails = listOf(
                Image("https://lh3.googleusercontent.com/abc=w60-h60-l90-rj", 60, 60, Image.ResolutionLevel.LOW),
                Image("https://lh3.googleusercontent.com/abc=w120-h120-l90-rj", 120, 120, Image.ResolutionLevel.LOW),
            )
        }
        val video = StreamInfoItem(0, "https://www.youtube.com/watch?v=ZYXWVUTSRQP", "Arijit Singh - Kesariya (Official Video) | Brahmastra", StreamType.VIDEO_STREAM).apply {
            uploaderName = "Sony Music India"
            duration = 268
        }
        val tracks = YouTubeMusic.toTracks(listOf(song, video, song), songs = true)
        assertEquals(2, tracks.size)
        assertEquals(Track("abcdefghijk", "Tum Hi Ho", "Arijit Singh", 262, art = "https://lh3.googleusercontent.com/abc=w120-h120-l90-rj"), tracks[0])
        assertEquals("https://lh3.googleusercontent.com/abc=w720-h720-l90-rj", tracks[0].artworkUrl)
        assertEquals("https://lh3.googleusercontent.com/abc=w226-h226-l90-rj", tracks[0].thumbnailUrl)

        val asVideos = YouTubeMusic.toTracks(listOf(video), songs = false)
        assertEquals("Kesariya | Brahmastra", asVideos[0].title)
        assertEquals("Arijit Singh", asVideos[0].artist)
        assertEquals("https://i.ytimg.com/vi/ZYXWVUTSRQP/hqdefault.jpg", asVideos[0].artworkUrl)
    }

    @Test fun artistsKeepTheirLargestPhoto() {
        fun artist(name: String, url: String) = ChannelInfoItem(0, url, name).apply {
            thumbnails = listOf(
                Image("https://lh3.googleusercontent.com/a=w60-h60-l90-rj", 60, 60, Image.ResolutionLevel.LOW),
                Image("https://lh3.googleusercontent.com/a=w120-h120-l90-rj", 120, 120, Image.ResolutionLevel.MEDIUM),
            )
            subscriberCount = 42_000_000
        }
        val list = YouTubeMusic.toArtists(
            listOf(artist("Arijit Singh ", "https://music.youtube.com/channel/UC1"), artist("Arijit Singh", "https://music.youtube.com/channel/UC1"), "not an artist"),
        )
        assertEquals(1, list.size)
        assertEquals("Arijit Singh", list.first().name)
        assertEquals(42_000_000, list.first().subscribers)
        assertEquals("https://lh3.googleusercontent.com/a=w360-h360-l90-rj", list.first().photoUrl())
    }

    @Test fun picksTheRealArtistNotLookAlikes() {
        val found = listOf(
            Artist("Kannalane Remix", photo = "remix", subscribers = 900),
            Artist("A. R. Rahman", photo = "real", subscribers = 31_000_000),
            Artist("A.R. Rahman Fans", photo = "fan", subscribers = 1_200),
        )
        assertEquals("real", YouTubeMusic.pickArtist("A.R. Rahman", found)?.photo)
        assertNull(YouTubeMusic.pickArtist("Somebody Else", found))
        val search = listOf(
            Artist("Arijit Singh", subscribers = 642_000_000), Artist("Arjit Singh Songs", subscribers = 21),
            Artist("Arijit Singh", subscribers = 11), Artist("Arijit", subscribers = 583), Artist("Pritam", subscribers = 9_000_000),
        )
        assertEquals(listOf(642_000_000L), YouTubeMusic.relevantArtists("arijit singh", search).map { it.subscribers })
    }
}
