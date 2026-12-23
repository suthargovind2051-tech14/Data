package com.cricketcoach.app.video

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.SurfaceTexture
import android.graphics.Typeface
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLExt
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLUtils
import android.opengl.Matrix
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

/**
 * Makes the clip that gets shared: real slow motion through the hit and the verdict written on the picture, as an ordinary
 * 30-a-second H.264 video that WhatsApp and Instagram take as it is. The clip kept in the app is not touched.
 */
object SlowClip {
    /** @param tone colour of the verdict; both lines are drawn into the picture */
    fun make(c: Clip, title: String, note: String, tone: Int, face: Typeface, small: Typeface, out: File) {
        val (w, h) = c.upright; val ex = MediaExtractor(); var dec: MediaCodec? = null; var enc: MediaCodec? = null; var gl: Gl? = null; var mux: MediaMuxer? = null; var ok = false
        try {
            ex.setDataSource(c.file.path); val tr = (0 until ex.trackCount).first { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)!!.startsWith("video/") }; ex.selectTrack(tr); val inf = ex.getTrackFormat(tr)
            inf.setInteger(MediaFormat.KEY_ROTATION, 0) // turned by us, so it is the same on every phone
            val of = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply { setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface); setInteger(MediaFormat.KEY_BIT_RATE, 6_000_000); setInteger(MediaFormat.KEY_FRAME_RATE, 30); setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1) }
            enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC); enc.configure(of, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); val g = Gl(enc.createInputSurface(), w, h, c.turn, card(w, h, title, note, tone, face, small)); gl = g; enc.start()
            dec = MediaCodec.createDecoderByType(inf.getString(MediaFormat.KEY_MIME)!!); dec.configure(inf, g.surface, null, 0); dec.start()
            val m = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4); mux = m
            val slow = SlowMap(c.hitMs * 1000L, c.fps); val z = slow.map(c.inMs * 1000L); val info = MediaCodec.BufferInfo(); var track = -1; var fed = false; var seen = false; var last = -1_000_000L; var drawn = 0;  val until = System.nanoTime() + 60_000_000_000L
            while (true) {
                check(System.nanoTime() < until) { "took too long" }
                if (!fed) { val i = dec.dequeueInputBuffer(2000); if (i >= 0) { val n = ex.readSampleData(dec.getInputBuffer(i)!!, 0); if (n < 0) { dec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true } else { dec.queueInputBuffer(i, 0, n, ex.sampleTime, 0); ex.advance() } } }
                if (!seen) { val i = dec.dequeueOutputBuffer(info, 2000); if (i >= 0) {
                    val us = slow.map(info.presentationTimeUs) - z; val use = info.size > 0 && info.presentationTimeUs >= c.inMs * 1000L && us - last >= 32_000; val end = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    dec.releaseOutputBuffer(i, use); if (use) { g.draw(us * 1000); last = us; drawn++ }; if (end) { seen = true; enc.signalEndOfInputStream() } } }
                while (true) { val i = enc.dequeueOutputBuffer(info, if (seen) 5000 else 0)
                    if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { track = m.addTrack(enc.outputFormat); m.start(); continue }; if (i < 0) break
                    if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) m.writeSampleData(track, enc.getOutputBuffer(i)!!, info); enc.releaseOutputBuffer(i, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) { check(drawn > 1 && track >= 0) { "nothing to show" }; m.stop(); ok = true; return } }
            }
        } finally { runCatching { dec?.stop() }; runCatching { dec?.release() }; runCatching { enc?.stop() }; runCatching { enc?.release() }; gl?.release(); runCatching { mux?.release() }; ex.release(); if (!ok) out.delete() }
    }

    /** the words on the picture */
    fun card(w: Int, h: Int, title: String, note: String, tone: Int, face: Typeface, small: Typeface): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(b); val u = minOf(w, h) / 720f; val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textSize = 54 * u; color = 0xFFF5F5F7.toInt() }; val s = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = small; textSize = 25 * u; color = 0xFFD4D4D8.toInt() }
        while (t.measureText(title) > w - 170 * u) t.textSize *= .95f
        val x = 40 * u; val wide = maxOf(t.measureText(title) + 46 * u, s.measureText(note)) + 56 * u; val top = h - 200 * u
        c.drawRoundRect(RectF(x, top, x + wide, top + 146 * u), 30 * u, 30 * u, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xD90B0B0D.toInt() })
        c.drawCircle(x + 42 * u, top + 56 * u, 13 * u, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tone }); c.drawText(title, x + 70 * u, top + 75 * u, t); c.drawText(note, x + 28 * u, top + 119 * u, s); return b
    }

    /** decoder picture in, turned upright, words on top, encoder out */
    private class Gl(window: Surface, val w: Int, val h: Int, turn: Int, words: Bitmap) {
        private val dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY); private val ctx: android.opengl.EGLContext; private val sfc: android.opengl.EGLSurface; private val out = window
        private val st: SurfaceTexture; val surface: Surface; private val got = Semaphore(0); private val th = HandlerThread("gl").apply { start() }; private val pPic: Int; private val pWords: Int; private val tex = IntArray(2); private val tm = FloatArray(16); private val vm = FloatArray(16)
        private fun fb(vararg f: Float) = ByteBuffer.allocateDirect(f.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(f); position(0) }
        private val quad = fb(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f); private val uv = fb(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f); private val uvFlip = fb(0f, 1f, 1f, 1f, 0f, 0f, 1f, 0f)
        init {
            EGL14.eglInitialize(dpy, IntArray(1), 0, IntArray(1), 0); val cf = arrayOfNulls<EGLConfig>(1); val n = IntArray(1)
            EGL14.eglChooseConfig(dpy, intArrayOf(EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, 0x3142, 1, EGL14.EGL_NONE), 0, cf, 0, 1, n, 0); check(n[0] > 0) { "no graphics" }
            ctx = EGL14.eglCreateContext(dpy, cf[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0); sfc = EGL14.eglCreateWindowSurface(dpy, cf[0], window, intArrayOf(EGL14.EGL_NONE), 0); check(EGL14.eglMakeCurrent(dpy, sfc, sfc, ctx)) { "no graphics" }
            val v = "attribute vec4 p;attribute vec4 t;uniform mat4 v;uniform mat4 m;varying vec2 u;void main(){gl_Position=v*p;u=(m*t).xy;}"
            pPic = prog(v, "#extension GL_OES_EGL_image_external : require\nprecision mediump float;varying vec2 u;uniform samplerExternalOES s;void main(){gl_FragColor=texture2D(s,u);}"); pWords = prog(v, "precision mediump float;varying vec2 u;uniform sampler2D s;void main(){gl_FragColor=texture2D(s,u);}")
            GLES20.glGenTextures(2, tex, 0); bind(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, tex[0]); bind(GLES20.GL_TEXTURE_2D, tex[1]); GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, words, 0); words.recycle()
            st = SurfaceTexture(tex[0]); st.setOnFrameAvailableListener({ got.release() }, Handler(th.looper)); surface = Surface(st); Matrix.setRotateM(vm, 0, -turn.toFloat(), 0f, 0f, 1f)
        }
        private fun bind(k: Int, t: Int) { GLES20.glBindTexture(k, t); GLES20.glTexParameteri(k, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR); GLES20.glTexParameteri(k, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR); GLES20.glTexParameteri(k, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE); GLES20.glTexParameteri(k, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE) }
        private fun prog(v: String, f: String): Int { val p = GLES20.glCreateProgram(); for ((k, s) in listOf(GLES20.GL_VERTEX_SHADER to v, GLES20.GL_FRAGMENT_SHADER to f)) { val x = GLES20.glCreateShader(k); GLES20.glShaderSource(x, s); GLES20.glCompileShader(x); GLES20.glAttachShader(p, x) }; GLES20.glLinkProgram(p); val ok = IntArray(1); GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0); check(ok[0] == 1) { "graphics: " + GLES20.glGetProgramInfoLog(p) }; return p }
        private val id = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
        private fun quad(p: Int, kind: Int, t: Int, v: FloatArray, m: FloatArray, c: java.nio.FloatBuffer) {
            GLES20.glUseProgram(p); GLES20.glActiveTexture(GLES20.GL_TEXTURE0); GLES20.glBindTexture(kind, t); GLES20.glUniform1i(GLES20.glGetUniformLocation(p, "s"), 0); GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(p, "v"), 1, false, v, 0); GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(p, "m"), 1, false, m, 0)
            for ((n, b) in listOf("p" to quad, "t" to c)) { val l = GLES20.glGetAttribLocation(p, n); GLES20.glEnableVertexAttribArray(l); GLES20.glVertexAttribPointer(l, 2, GLES20.GL_FLOAT, false, 0, b) }; GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        }
        fun draw(ns: Long) {
            check(got.tryAcquire(3, TimeUnit.SECONDS)) { "no picture" }; st.updateTexImage(); st.getTransformMatrix(tm); GLES20.glViewport(0, 0, w, h); GLES20.glDisable(GLES20.GL_BLEND); quad(pPic, GLES11Ext.GL_TEXTURE_EXTERNAL_OES, tex[0], vm, tm, uv)
            GLES20.glEnable(GLES20.GL_BLEND); GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA); quad(pWords, GLES20.GL_TEXTURE_2D, tex[1], id, id, uvFlip); EGLExt.eglPresentationTimeANDROID(dpy, sfc, ns); EGL14.eglSwapBuffers(dpy, sfc)
        }
        fun release() { runCatching { EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT); EGL14.eglDestroySurface(dpy, sfc); EGL14.eglDestroyContext(dpy, ctx); EGL14.eglReleaseThread(); surface.release(); st.release(); out.release() }; th.quitSafely() }
    }
}
