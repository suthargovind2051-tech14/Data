package com.cricketcoach.app.video

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.camera2.*
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.util.Range
import android.util.Size
import android.view.Surface
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.abs

/**
 * Films all the time but saves almost nothing: compressed pictures go round a buffer in memory, and only the seconds around a ball
 * are written to a file. Tries 120 pictures a second first, for proper slow motion, then 60, then 30, whatever this phone can really do.
 */
class Recorder(private val ctx: Context, private val say: (State) -> Unit) {
    data class State(val step: Step, val fps: Int = 0, val why: String = "") { enum class Step { STARTING, FILMING, FAILED, OFF } }
    data class Tier(val fps: Int, val size: Size, val fast: Boolean)
    private class Cut(val fromUs: Long, val toUs: Long, val hitUs: Long, val giveUpAt: Long, val out: File, val done: (Clip?) -> Unit, val id: String)

    private val thread = HandlerThread("film").apply { start() }; private val h = Handler(thread.looper)
    private val saver = HandlerThread("clips").apply { start() }; private val hs = Handler(saver.looper)
    private val cm = ctx.getSystemService(CameraManager::class.java)
    private var cam: CameraDevice? = null; private var session: CameraCaptureSession? = null; private var codec: MediaCodec? = null; private var input: Surface? = null; private var preview: Surface? = null
    private var format: MediaFormat? = null; private var turn = 0; private var sensor = 90; private var round = 0
    private val ring = FrameRing(25_000_000, 56_000_000); private val cuts = ArrayList<Cut>()
    private var tiers: List<Tier> = emptyList(); private var tier = 0; private var count = 0; private var shownFps = 0
    @Volatile private var closed = false

    /** the size the preview surface needs; the same for every speed, so falling back doesn't disturb the screen */
    val size: Size
    private val id: String?
    init {
        id = runCatching { cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK } ?: cm.cameraIdList.firstOrNull() }.getOrNull()
        val found = runCatching { id?.let { plan(cm.getCameraCharacteristics(it)) } }.getOrNull(); tiers = found ?: emptyList(); size = tiers.firstOrNull()?.size ?: Size(1280, 720)
    }
    private fun plan(c: CameraCharacteristics): List<Tier> {
        sensor = c.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90; val map = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: return emptyList(); val out = ArrayList<Tier>(); val hd = Size(1280, 720); val full = Size(1920, 1080)
        val fast = c.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)?.contains(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_CONSTRAINED_HIGH_SPEED_VIDEO) == true
        val quick = if (!fast) null else listOf(hd, full).firstOrNull { s -> s in map.highSpeedVideoSizes && map.getHighSpeedVideoFpsRangesFor(s).any { it == Range(120, 120) } }
        val usual = map.getOutputSizes(MediaCodec::class.java) ?: map.getOutputSizes(android.graphics.SurfaceTexture::class.java); val s = quick ?: if (hd in usual) hd else usual.filter { it.width <= 1920 && it.width > it.height }.maxByOrNull { it.width } ?: usual.first()
        if (quick != null) out += Tier(120, quick, true)
        val rates = c.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES) ?: emptyArray()
        if (Range(60, 60) in rates && (map.getOutputMinFrameDuration(MediaCodec::class.java, s).let { it in 1..17_000_000L })) out += Tier(60, s, false)
        return out + Tier(30, s, false)
    }

    /** [displayTurn] is how far the screen is turned, in degrees */
    fun start(p: Surface, displayTurn: Int) = h.post { preview = p; turned(displayTurn); if (tiers.isEmpty()) say(State(State.Step.FAILED, why = "This phone has no camera the app can use")) else open(0) }
    fun turn(displayTurn: Int) = h.post { turned(displayTurn) }
    private fun turned(d: Int) { turn = (sensor - d + 360) % 360 }
    fun stop() { h.post { close(); ring.clear(); say(State(State.Step.OFF)) } }
    fun release() { closed = true; h.post { close(); ring.clear(); thread.quitSafely(); hs.post { saver.quitSafely() } } }

    private fun close() {
        round++; h.removeCallbacksAndMessages(WATCH)
        runCatching { session?.close() }; session = null; runCatching { cam?.close() }; cam = null
        runCatching { codec?.stop() }; runCatching { codec?.release() }; codec = null; runCatching { input?.release() }; input = null; format = null
    }
    private fun next(why: String) { Log.w(TAG, "speed ${tiers.getOrNull(tier)?.fps} doesn't work: $why"); close(); ring.clear(); if (closed) return; if (tier + 1 < tiers.size) open(tier + 1) else say(State(State.Step.FAILED, why = why)) }

    @SuppressLint("MissingPermission")
    private fun open(t: Int) {
        close(); tier = t; count = 0; val my = round; val p = preview; if (p == null || !p.isValid) return; say(State(State.Step.STARTING))
        try { encoder(tiers[t]) } catch (e: Exception) { next("the phone can't record video (${e.javaClass.simpleName})"); return }
        try {
            cm.openCamera(id!!, object : CameraDevice.StateCallback() {
                override fun onOpened(c: CameraDevice) { if (my != round) { c.close(); return }; cam = c; try { shoot(c, tiers[t], p, my) } catch (e: Exception) { next("the camera didn't start (${e.javaClass.simpleName})") } }
                override fun onDisconnected(c: CameraDevice) { c.close(); if (my == round) { close(); say(State(State.Step.FAILED, why = "Another app took the camera")) } }
                override fun onError(c: CameraDevice, code: Int) { c.close(); if (my == round) if (code == ERROR_CAMERA_IN_USE || code == ERROR_MAX_CAMERAS_IN_USE) { close(); say(State(State.Step.FAILED, why = "Another app is using the camera")) } else next("camera error $code") }
            }, h)
        } catch (e: SecurityException) { close(); say(State(State.Step.FAILED, why = "The app isn't allowed to use the camera")) } catch (e: Exception) { next("the camera didn't open (${e.javaClass.simpleName})") }
    }

    @Suppress("DEPRECATION") // the replacement needs newer Android than this app supports
    private fun shoot(c: CameraDevice, t: Tier, p: Surface, my: Int) {
        val to = listOf(p, input!!)
        val req = c.createCaptureRequest(CameraDevice.TEMPLATE_RECORD).apply { to.forEach(::addTarget); set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, Range(t.fps, t.fps).let { r -> if (t.fast || supports(r)) r else best() }); set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO) }.build()
        val cb = object : CameraCaptureSession.StateCallback() {
            override fun onConfigured(s: CameraCaptureSession) { if (my != round) { s.close(); return }; session = s
                try { if (t.fast) s.setRepeatingBurst((s as CameraConstrainedHighSpeedCaptureSession).createHighSpeedRequestList(req), null, h) else s.setRepeatingRequest(req, null, h) } catch (e: Exception) { next("the camera refused ${t.fps} pictures a second"); return }
                watch(my, true) }
            override fun onConfigureFailed(s: CameraCaptureSession) { if (my == round) next("the camera refused ${t.fps} pictures a second") }
        }
        if (t.fast) c.createConstrainedHighSpeedCaptureSession(to, cb, h) else c.createCaptureSession(to, cb, h)
    }
    private fun rates() = cm.getCameraCharacteristics(id!!).get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES) ?: emptyArray()
    private fun supports(r: Range<Int>) = r in rates()
    private fun best() = rates().filter { it.upper <= 30 }.maxByOrNull { it.lower * 100 + it.upper } ?: Range(15, 30)

    /** a phone can promise a speed and not deliver it: count, and step down if the pictures don't come */
    private fun watch(my: Int, first: Boolean) {
        count = 0; val t0 = SystemClock.elapsedRealtime()
        h.postAtTime({ if (my == round) { val real = count * 1000f / (SystemClock.elapsedRealtime() - t0); val want = tiers[tier].fps
            if (first && real < want * .5f && !(tier == tiers.lastIndex && count > 5)) next("only ${real.toInt()} pictures a second") else if (count == 0) next("the camera stopped") else { val f = listOf(120, 60, 30).minByOrNull { abs(it - real) }!!; if (first || f != shownFps) { shownFps = f; say(State(State.Step.FILMING, f)) }; watch(my, false) } } }, WATCH, SystemClock.uptimeMillis() + if (first) 2500 else 5000)
    }

    private fun encoder(t: Tier) {
        val px = t.size.width * t.size.height / 921_600f; val bps = ((when (t.fps) { 120 -> 9.0; 60 -> 7.0; else -> 5.0 }) * 1e6 * px.coerceAtMost(1.7f)).toInt(); var bad: Exception? = null
        for (mime in listOf(MediaFormat.MIMETYPE_VIDEO_HEVC, MediaFormat.MIMETYPE_VIDEO_AVC)) {
            val f = MediaFormat.createVideoFormat(mime, t.size.width, t.size.height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface); setInteger(MediaFormat.KEY_BIT_RATE, if (mime == MediaFormat.MIMETYPE_VIDEO_AVC) bps * 4 / 3 else bps)
                setInteger(MediaFormat.KEY_FRAME_RATE, t.fps); setFloat(MediaFormat.KEY_I_FRAME_INTERVAL, .5f) }
            val list = MediaCodecList(MediaCodecList.REGULAR_CODECS); val name = list.findEncoderForFormat(f) ?: if (mime == MediaFormat.MIMETYPE_VIDEO_AVC) null else continue
            // software HEVC is far too slow to keep up
            if (mime == MediaFormat.MIMETYPE_VIDEO_HEVC && Build.VERSION.SDK_INT >= 29 && list.codecInfos.any { it.name == name && !it.isHardwareAccelerated }) continue
            f.setInteger(MediaFormat.KEY_PRIORITY, 0); f.setInteger(MediaFormat.KEY_OPERATING_RATE, t.fps); if (Build.VERSION.SDK_INT >= 29) f.setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
            var c: MediaCodec? = null
            try {
                c = if (name != null) MediaCodec.createByCodecName(name) else MediaCodec.createEncoderByType(mime); val my = round
                c.setCallback(object : MediaCodec.Callback() {
                    override fun onInputBufferAvailable(c: MediaCodec, i: Int) {}
                    override fun onOutputFormatChanged(c: MediaCodec, f: MediaFormat) { if (my == round) format = f }
                    override fun onError(c: MediaCodec, e: MediaCodec.CodecException) { if (my == round) next("recording stopped") }
                    override fun onOutputBufferAvailable(c: MediaCodec, i: Int, info: MediaCodec.BufferInfo) {
                        if (my != round) return
                        try {
                            if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) { val b = c.getOutputBuffer(i)!!; val d = ByteArray(info.size); b.position(info.offset); b.get(d)
                                ring.add(Frame(running(info.presentationTimeUs), info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0, d)); count++; settle() }
                            c.releaseOutputBuffer(i, false)
                        } catch (e: IllegalStateException) { } // being closed
                    }
                }, h)
                c.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); input = c.createInputSurface(); c.start(); codec = c; return
            } catch (e: Exception) { bad = e; runCatching { c?.release() }; runCatching { input?.release() }; input = null }
        }
        throw bad ?: IllegalStateException("no encoder")
    }
    /** pictures are stamped on one of the phone's two clocks, depending on the maker. The one that fits "just now" is right */
    private fun running(us: Long): Long { val e = SystemClock.elapsedRealtimeNanos() / 1000; val m = System.nanoTime() / 1000; return if (abs(e - us) <= abs(m - us)) us else us + (e - m) }

    // ---- saving a ball ----
    /** [hitMs] on the phone's running clock. Waits for the end of the follow-through, then saves. */
    fun save(id: String, hitMs: Long, around: Around, out: File, done: (Clip?) -> Unit) = h.post { val hit = hitMs * 1000; cuts += Cut(hit - around.before, hit + around.after, hit, SystemClock.elapsedRealtime() + 6000, out, done, id); settle(); h.postDelayed({ settle() }, 6100) }
    private fun settle() {
        if (cuts.isEmpty()) return; val it = cuts.iterator(); val now = SystemClock.elapsedRealtime()
        while (it.hasNext()) { val c = it.next(); if (ring.last < c.toUs && now < c.giveUpAt) continue; it.remove()
            val fr = ring.cut(c.fromUs, c.toUs); val f = format; val angle = turn; val t = tiers.getOrNull(tier); val fps = shownFps
            // the hit itself has to be on it, or it isn't a clip of this ball
            if (f == null || t == null || fr.size < 10 || fr.first().us > c.hitUs - 100_000 || fr.last().us < c.hitUs + 200_000) { hs.post { c.done(null) }; continue }
            hs.post { c.done(runCatching { write(c.out, f, fr, angle); val z = fr.first().us; Clip(c.id, c.out, ((c.fromUs - z).coerceAtLeast(0) / 1000).toInt(), ((c.hitUs - z) / 1000).toInt(), ((fr.last().us - z) / 1000).toInt(), fps, t.size.width, t.size.height, angle, false) }.onFailure { e -> Log.w(TAG, "clip not saved", e); c.out.delete() }.getOrNull()) } }
    }

    companion object {
        private const val TAG = "Recorder"; private val WATCH = Any()
        /** the picture size this phone will film in */
        fun sizeOf(ctx: Context): Size { val r = Recorder(ctx) {}; return r.size.also { r.release() } }
        fun write(out: File, f: MediaFormat, frames: List<Frame>, turn: Int) {
            val m = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            try { m.setOrientationHint(turn); val tr = m.addTrack(f); m.start(); val z = frames.first().us; val i = MediaCodec.BufferInfo()
                frames.forEach { i.set(0, it.data.size, it.us - z, if (it.key) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0); m.writeSampleData(tr, ByteBuffer.wrap(it.data), i) }; m.stop() } finally { m.release() }
        }
    }
}
