package com.keval.vids.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener

/**
 * Notices a video that stands still: it loads, but nothing more of it arrives. A line can go quiet
 * without ever failing (another mast, YouTube holding back), and then the circle would turn for good.
 */
class Stuck {
    private var from = -1L
    private var moved = 0L
    private var reach = 0L
    /** How many times it was helped along since it last played well. */
    var helped = 0
        private set

    /** Asked twice a second. True when it's time to do something about it. */
    fun check(now: Long, loading: Boolean, buffered: Long): Boolean {
        if (!loading) { from = -1; return false }
        if (from < 0) { from = now; moved = now; reach = buffered }
        // Slow but coming in is no reason to start over: that would only throw away what's there.
        if (buffered < reach || buffered >= reach + 400) { reach = buffered; moved = now }
        if (now - moved < WAITS[minOf(helped, WAITS.lastIndex)]) return false
        helped++
        moved = now
        return true
    }

    fun well() { helped = 0; from = -1 }

    private companion object { val WAITS = longArrayOf(4_500, 7_000, 12_000, 25_000) }
}

/**
 * Asks for a long file a piece at a time, as YouTube's own player does. One request for all of it
 * gets slowed down after a while, and holds one line open for the whole video.
 */
class InPieces(private val up: DataSource, private val most: Long = PIECE) : DataSource {
    private var spec: DataSpec? = null
    /** Still to ask for after this piece. */
    private var rest = 0L
    private var at = 0L

    override fun open(dataSpec: DataSpec): Long {
        spec = dataSpec; at = 0; rest = 0
        val web = dataSpec.uri.scheme?.startsWith("http") == true
        if (!web || dataSpec.length == C.LENGTH_UNSET.toLong() || dataSpec.length <= most) return up.open(dataSpec)
        rest = dataSpec.length
        next()
        return dataSpec.length
    }

    private fun next() {
        val n = minOf(most, rest)
        up.open(spec!!.subrange(at, n))
        at += n; rest -= n
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val n = up.read(buffer, offset, length)
        if (n != C.RESULT_END_OF_INPUT || rest <= 0) return n
        up.close()
        next()
        return up.read(buffer, offset, length)
    }

    override fun addTransferListener(l: TransferListener) = up.addTransferListener(l)
    override fun getUri(): Uri? = up.uri
    override fun getResponseHeaders(): Map<String, List<String>> = up.responseHeaders
    override fun close() { rest = 0; up.close() }

    companion object { const val PIECE = 10L * 1024 * 1024 }
}
