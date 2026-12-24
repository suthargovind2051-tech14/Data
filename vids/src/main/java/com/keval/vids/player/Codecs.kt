package com.keval.vids.player

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.os.Build
import com.keval.music.core.VideoSource
import java.util.concurrent.ConcurrentHashMap

/** Which picture sizes and codecs this phone can decode smoothly. */
object Codecs {
    private val decoders: List<MediaCodecInfo> by lazy {
        runCatching { MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { !it.isEncoder } }.getOrDefault(emptyList())
    }
    private val cache = ConcurrentHashMap<String, Boolean>()

    private val broken: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** This device says it decodes [codec] but failed at it: H.264 from now on. False when that's what failed. */
    fun avoid(codec: String): Boolean {
        val m = mime(codec) ?: return false
        return m != "video/avc" && broken.add(m)
    }

    fun warm() { runCatching { listOf("avc1", "vp9", "av01").forEach { hasHardware(it) } } }

    fun mime(codec: String): String? {
        val c = codec.lowercase()
        return when {
            c.startsWith("avc") -> "video/avc"
            c.startsWith("vp9") || c.startsWith("vp09") -> "video/x-vnd.on2.vp9"
            c.startsWith("av01") -> "video/av01"
            c.startsWith("hev") || c.startsWith("hvc") -> "video/hevc"
            else -> null
        }
    }

    private val hwCache = ConcurrentHashMap<String, Boolean>()

    /** A hardware decoder exists for this codec. */
    fun hasHardware(codec: String): Boolean {
        val mime = mime(codec) ?: return false
        return hwCache.getOrPut(mime) { decoders.any { info -> info.supportedTypes.any { it.equals(mime, ignoreCase = true) } && hardware(info) } }
    }

    /**
     * Preference between codecs at the same size and frame rate, like YouTube's: AV1, then VP9,
     * when the device decodes them in hardware; H.264 otherwise.
     */
    fun rank(s: VideoSource): Int {
        val c = s.codec.lowercase()
        return when {
            c.startsWith("av01") -> if (hasHardware(c)) 3 else 0
            c.startsWith("vp9") || c.startsWith("vp09") -> if (hasHardware(c)) 2 else 0
            c.startsWith("avc") -> 1
            else -> 0
        }
    }

    private fun hardware(info: MediaCodecInfo): Boolean =
        if (Build.VERSION.SDK_INT >= 29) info.isHardwareAccelerated
        else !info.name.startsWith("OMX.google.") && !info.name.startsWith("c2.android.")

    /**
     * True when a decoder takes this size and frame rate. Above 1080p only hardware decoders
     * count: software ones would stutter at 1440p and 4K. [upright] is for Shorts, whose
     * height is the long side (a 1080 x 1920 Short is "1920p").
     */
    fun canPlay(s: VideoSource, upright: Boolean = false): Boolean {
        if (s.muxed) return true
        val mime = mime(s.codec) ?: return s.height <= (if (upright) 1920 else 1080)
        if (mime in broken) return false
        val key = "$mime ${s.height} ${s.fps} $upright"
        return cache.getOrPut(key) {
            val h = s.height
            val w = if (upright) (h * 9 + 8) / 16 else (h * 16 + 8) / 9
            val fps = s.fps.coerceAtLeast(24).toDouble()
            decoders.any { info ->
                info.supportedTypes.any { it.equals(mime, ignoreCase = true) } &&
                    (minOf(w, h) <= 1080 || hardware(info)) &&
                    runCatching {
                        val v = info.getCapabilitiesForType(mime).videoCapabilities
                        v.areSizeAndRateSupported(w, h, fps) || v.areSizeAndRateSupported(h, w, fps) ||
                            (v.isSizeSupported(w, h) && fps <= 30)
                    }.getOrDefault(false)
            }
        }
    }
}
