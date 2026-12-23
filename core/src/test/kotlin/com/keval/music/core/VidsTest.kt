package com.keval.music.core

import com.keval.music.core.vids.Quality
import com.keval.music.core.vids.Video
import com.keval.music.core.vids.VidsText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class VidsTest {
    private fun src(h: Int, fps: Int = 30, codec: String = "avc1") = VideoSource(h, fps, "https://x/$h$fps$codec", "video/mp4", codec, false, 0)

    @Test
    fun picksTheBestSizeUnderTheCap() {
        val list = listOf(src(2160, 60, "vp9"), src(1440, 60, "vp9"), src(1080, 60), src(1080, 30), src(720, 60), src(360))
        assertEquals(2160, Quality.pick(list, 2160)!!.height)
        assertEquals(1080, Quality.pick(list, 1080)!!.height)
        assertEquals(60, Quality.pick(list, 1080)!!.fps)
        assertEquals(720, Quality.pick(list, 800)!!.height)
    }

    @Test
    fun skipsSizesThePhoneCantPlay() {
        val list = listOf(src(2160, 60, "vp9"), src(1440, 60, "vp9"), src(1080, 60), src(720))
        val noVp9 = { s: VideoSource -> !s.codec.startsWith("vp9") }
        assertEquals(1080, Quality.pick(list, 2160, canPlay = noVp9)!!.height)
        // Nothing small enough: the smallest it can play.
        assertEquals(720, Quality.pick(list, 144, canPlay = noVp9)!!.height)
        assertNull(Quality.pick(list, 2160) { false })
    }

    @Test
    fun namesSizesLikeYouTube() {
        assertEquals("2160p60 4K", Quality.full(2160, 60))
        assertEquals("1440p60 HD", Quality.full(1440, 60))
        assertEquals("1080p HD", Quality.full(1080, 30))
        assertEquals("720p60", Quality.full(720, 60))
        assertEquals("480p", Quality.full(480, 30))
        assertEquals("4320p 8K", Quality.full(4320, 30))
        // Wide films: 1920 x 800 is 1080p, 3840 x 1600 is 2160p.
        assertEquals("1080p HD", Quality.full(800, 24))
        assertEquals("2160p 4K", Quality.full(1600, 24))
        // Shorts by their short side: 1080 x 1920 is 1080p, 720 x 1280 is 720p, 480 x 854 is 480p.
        assertEquals("1080p HD", Quality.full(1920, 30, upright = true))
        assertEquals("720p", Quality.full(1280, 30, upright = true))
        assertEquals("480p", Quality.full(854, 30, upright = true))
        assertEquals("144p", Quality.full(256, 30, upright = true))
    }

    @Test
    fun sixtyFramesWinOverCodec() {
        // 1080p60 only in VP9, 1080p30 in H.264: the smooth one plays.
        val list = listOf(src(1080, 30, "avc1.640028"), src(1080, 60, "vp09.00.41.08"), src(720, 60, "avc1.4d4020"))
        assertEquals(60, Quality.pick(list, 1080)!!.fps)
        // Same size and frame rate: the better codec (rank) wins.
        val same = listOf(src(2160, 60, "vp09.00.51.08"), src(2160, 60, "av01.0.13M.08"))
        assertEquals("av01.0.13M.08", Quality.pick(same, 2160, rank = { Quality.codecRank(it.codec) })!!.codec)
    }

    @Test
    fun hdrStreams() {
        assertEquals(true, Quality.isHdr("vp09.02.51.10.01.09.16.09.00"))
        assertEquals(true, Quality.isHdr("av01.0.13M.10.0.110.09.16.09.0"))
        assertEquals(false, Quality.isHdr("av01.0.13M.08"))
        assertEquals(false, Quality.isHdr("vp09.00.51.08"))
        assertEquals("2160p60 HDR", Quality.full(2160, 60, hdr = true))
    }

    @Test
    fun shortsPickByTheirShortSide() {
        val list = listOf(src(2162, 30, "vp9"), src(1920), src(1280), src(854))
        assertEquals(1920, Quality.pick(list, 1080, upright = true)!!.height)
        assertEquals(1280, Quality.pick(list, 720, upright = true)!!.height)
    }

    @Test
    fun counts() {
        assertEquals("312", VidsText.count(312))
        assertEquals("8.4K", VidsText.count(8_450))
        assertEquals("845K", VidsText.count(845_300))
        assertEquals("1.2M", VidsText.count(1_249_000))
        assertEquals("48M", VidsText.count(48_200_000))
        assertEquals("2B", VidsText.count(2_000_000_000))
        assertEquals("1 view", VidsText.views(1))
        assertEquals("1.2M views", VidsText.views(1_200_000))
        assertEquals("", VidsText.views(-1))
        assertEquals("482K subscribers", VidsText.subscribers(482_000))
    }

    @Test
    fun uploadTimes() {
        val now = 1_800_000_000_000L
        assertEquals("3 weeks ago", VidsText.ago(now - 21L * 86_400_000, now))
        assertEquals("1 day ago", VidsText.ago(now - 86_400_000, now))
        assertEquals("2 years ago", VidsText.ago(now - 2L * 365 * 86_400_000, now))
        assertEquals("3 days ago", VidsText.uploaded("3 days ago", 0))
        assertEquals("2026-10-24", VidsText.uploaded("2026-10-24T17:00:00-07:00", 0))
    }

    @Test
    fun durations() {
        assertEquals("0:42", VidsText.duration(42))
        assertEquals("18:42", VidsText.duration(18 * 60 + 42))
        assertEquals("1:02:03", VidsText.duration(3723))
        assertEquals("", VidsText.duration(0))
    }

    @Test
    fun metaLine() {
        val v = Video("abcdefghijk", "Drive", channel = "Roads of India", views = 1_200_000, uploaded = "3 days ago")
        assertEquals("Roads of India · 1.2M views · 3 days ago", VidsText.meta(v))
        assertEquals("1.2M views · 3 days ago", VidsText.meta(v, withChannel = false))
        assertEquals("Roads of India · 3.4K watching", VidsText.meta(v.copy(live = true, views = 3_400)))
    }

    @Test
    fun descriptionsBecomePlainText() {
        assertEquals("Shot on a drone.\nMusic: Rain &amp; road".replace("&amp;", "&"),
            VidsText.htmlToText("Shot on a drone.<br>Music: <a href=\"x\">Rain &amp; road</a>"))
    }
}
