package com.keval.vids.player

import androidx.media3.common.C
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.upstream.DefaultAllocator
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy

/** A link that YouTube no longer honours fails at once; a poor connection gets several tries first. */
class PatientLoading : DefaultLoadErrorHandlingPolicy() {
    override fun getMinimumLoadableRetryCount(dataType: Int): Int = 6
    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long =
        if (staleLink(loadErrorInfo.exception)) C.TIME_UNSET else super.getRetryDelayMsFor(loadErrorInfo)

    companion object {
        /** The link expired, or was made for the address your phone had before (it changes on the road). */
        fun staleLink(e: Throwable?): Boolean = (e as? HttpDataSource.InvalidResponseCodeException)?.responseCode in setOf(403, 404, 410)
    }
}

/**
 * How much is loaded ahead: about a minute of a video, but up to ten minutes when only its sound
 * plays (in the car, with the screen off). That's a few megabytes, and carries it through a tunnel.
 */
class Ahead(targetBytes: Int, private val soundOnly: () -> Boolean) : DefaultLoadControl(
    DefaultAllocator(true, C.DEFAULT_BUFFER_SEGMENT_SIZE), 15_000, 60_000, 500, 1_500, targetBytes,
    DEFAULT_PRIORITIZE_TIME_OVER_SIZE_THRESHOLDS, DEFAULT_BACK_BUFFER_DURATION_MS, DEFAULT_RETAIN_BACK_BUFFER_FROM_KEYFRAME,
) {
    /** Loads in long stretches with rests between them, so the phone's radio can sleep. */
    private var filling = true

    override fun shouldContinueLoading(parameters: LoadControl.Parameters): Boolean {
        val more = super.shouldContinueLoading(parameters)
        if (!soundOnly()) { filling = true; return more }
        if (parameters.bufferedDurationUs < REST_US) filling = true
        if (parameters.bufferedDurationUs > FULL_US || allocator.totalBytesAllocated > MOST_BYTES) filling = false
        return more || filling
    }

    private companion object {
        const val FULL_US = 600_000_000L
        const val REST_US = 300_000_000L
        const val MOST_BYTES = 24 * 1024 * 1024
    }
}
