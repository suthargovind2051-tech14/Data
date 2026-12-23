package com.keval.music.core

import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.services.youtube.ItagItem
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.VideoStream
import kotlin.test.Test
import kotlin.test.assertEquals

class VideoPickTest {
    private fun video(itag: Int, codec: String, format: MediaFormat, only: Boolean = true): VideoStream {
        val item = ItagItem.getItag(itag).also { it.codec = codec }
        return VideoStream.Builder()
            .setId("$itag")
            .setContent("https://rr1.googlevideo.com/videoplayback?itag=$itag&expire=1800000000", true)
            .setMediaFormat(format)
            .setDeliveryMethod(DeliveryMethod.PROGRESSIVE_HTTP)
            .setIsVideoOnly(only)
            .setResolution(item.resolutionString)
            .setItagItem(item)
            .build()
    }

    private val streams = listOf(
        video(137, "avc1.640028", MediaFormat.MPEG_4), // 1080p H.264
        video(248, "vp9", MediaFormat.WEBM), // 1080p VP9
        video(136, "avc1.4d401f", MediaFormat.MPEG_4), // 720p
        video(247, "vp9", MediaFormat.WEBM), // 720p VP9
        video(271, "vp9", MediaFormat.WEBM), // 1440p, VP9 only
        video(134, "avc1.4d401e", MediaFormat.MPEG_4), // 360p
    )

    @Test fun onePerHeightPreferringH264() {
        val list = YouTubeMusic.pickVideos(streams, listOf(video(18, "avc1.42001E, mp4a.40.2", MediaFormat.MPEG_4, only = false)), 0)
        assertEquals(listOf(1440, 1080, 720, 360), list.map { it.height })
        assertEquals("vp9", list[0].codec)
        assertEquals("avc1.640028", list[1].codec)
        // The 360p muxed stream isn't needed: a 360p video-only stream exists.
        assertEquals(false, list.any { it.muxed })
    }

    @Test fun choosesTheBestAtOrBelowTheLimit() {
        val list = YouTubeMusic.pickVideos(streams, emptyList(), 0)
        assertEquals(720, YouTubeMusic.pickVideo(list, 720)?.height)
        assertEquals(1080, YouTubeMusic.pickVideo(list, 1080)?.height)
        assertEquals(360, YouTubeMusic.pickVideo(list, 144)?.height)
        assertEquals("1080p", list[1].label)
    }

    @Test fun mutedStreamsFallBackToMuxed() {
        val list = YouTubeMusic.pickVideos(emptyList(), listOf(video(18, "avc1.42001E, mp4a.40.2", MediaFormat.MPEG_4, only = false)), 0)
        assertEquals(1, list.size)
        assertEquals(true, list[0].muxed)
    }
}
