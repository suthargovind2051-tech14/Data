package com.keval.vids.player

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import com.keval.music.core.VideoSource
import com.keval.music.core.vids.Quality

/**
 * Keeps Auto within what the connection carries: it picks a size the measured speed can bring in
 * time, and when a video still stops to load twice within a minute (or once for long), it goes one
 * size down. A bigger size is tried again once the measured speed clearly allows it.
 */
class Pace(
    /** True while the video loads as fast as it can: just started, or not much ahead of what's playing. */
    private val hungry: () -> Boolean,
    private val clock: () -> Long = SystemClock::elapsedRealtime, private val onStall: () -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private val bytes = java.util.concurrent.atomic.AtomicLong()
    /** Bits a second, or 0 before it's been measured. */
    var speed = 0L
        private set
    private var samples = 0
    private var lastAt = 0L
    private var lastBytes = 0L
    private var wasHungry = false
    private var ready = false
    private val stalls = ArrayDeque<Long>()
    /** The biggest step to play, or 0 for no limit. */
    var cap = 0
        private set

    /** Counts what comes in through [ds]. */
    fun counting(ds: DataSource.Factory) = DataSource.Factory { ds.createDataSource().also { it.addTransferListener(counter) } }

    private val counter = object : TransferListener {
        override fun onTransferInitializing(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit
        override fun onTransferStart(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit
        override fun onBytesTransferred(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean, bytesTransferred: Int) { if (isNetwork) got(bytesTransferred) }
        override fun onTransferEnd(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit
    }

    internal fun got(n: Int) { bytes.addAndGet(n.toLong()) }

    /**
     * Measures, a few times a second. Only time spent loading at full speed counts: once enough is
     * ahead the player holds the line open and takes little, which says nothing about the line.
     */
    fun sample() {
        val now = clock(); val b = bytes.get(); val h = hungry()
        val ms = now - lastAt; val took = b - lastBytes
        if (h && wasHungry && ms in 200..2_000 && (took > 0 || samples > 0)) {
            val bits = took * 8_000 / ms
            speed = if (samples == 0) bits else (speed * 7 + bits * 3) / 10
            samples++
        }
        lastAt = now; lastBytes = b; wasHungry = h
    }

    private val tooLong = Runnable { onStall() }

    /** The player went to [state]. */
    fun state(state: Int, wantsToPlay: Boolean) {
        main.removeCallbacks(tooLong)
        when (state) {
            Player.STATE_READY -> ready = true
            Player.STATE_BUFFERING -> if (ready && wantsToPlay) {
                val now = clock()
                stalls.addLast(now)
                while (stalls.isNotEmpty() && now - stalls.first() > 60_000) stalls.removeFirst()
                if (stalls.size >= 2) { stalls.clear(); main.post { onStall() } } else main.postDelayed(tooLong, LONG_MS)
            }
            else -> ready = false
        }
    }

    /** A jump by hand loads too; that isn't the connection's fault. */
    fun jumped() { ready = false; main.removeCallbacks(tooLong) }

    fun slower(than: Int) {
        ready = false
        cap = Quality.STEPS.lastOrNull { it < than && it >= 240 } ?: 240
    }

    /** Another video opens. */
    fun fresh() {
        ready = false; stalls.clear(); main.removeCallbacks(tooLong)
        if (cap > 0 && samples >= ENOUGH && speed > (NEEDS[Quality.STEPS.firstOrNull { it > cap }] ?: Long.MAX_VALUE) * 2) cap = 0
    }

    fun reset() { cap = 0; stalls.clear() }

    /** The connection was measured, and carries this one with room to spare (or it wasn't measured yet). */
    fun fits(s: VideoSource): Boolean = samples < ENOUGH || rate(s) * 13 / 10 <= speed

    companion object {
        private const val ENOUGH = 4
        private const val LONG_MS = 6_000L
        /** About what each size takes, in bits a second. */
        private val NEEDS = mapOf(240 to 300_000L, 360 to 600_000L, 480 to 1_100_000L, 720 to 2_300_000L, 1080 to 4_500_000L, 1440 to 9_000_000L, 2160 to 18_000_000L, 4320 to 40_000_000L)
        private val CLEN = Regex("[?&]clen=(\\d+)")
        private val DUR = Regex("[?&]dur=([\\d.]+)")

        /** Bits a second, from the size and length in the link, else what's usual for its size. */
        fun rate(s: VideoSource): Long {
            val bytes = CLEN.find(s.url)?.groupValues?.get(1)?.toLongOrNull()
            val sec = DUR.find(s.url)?.groupValues?.get(1)?.toDoubleOrNull()
            if (bytes != null && sec != null && sec > 1) return (bytes * 8 / sec).toLong()
            return NEEDS[Quality.step(s.height)] ?: 0
        }
    }
}
