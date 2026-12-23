package com.cricketcoach.app.video

/**
 * The watch says when bat met ball on its own clock; the camera runs on the phone's. The phone asks "what time is it?" and
 * the quickest answers show the difference, normally to within a few hundredths of a second.
 */
class ClockSync {
    private class Try(val at: Long, val trip: Long, val offset: Long)
    private val tries = ArrayDeque<Try>()
    /** all in milliseconds: when asked and answered on the phone's running clock, and what the watch's clock said */
    @Synchronized fun answer(asked: Long, answered: Long, watch: Long) {
        val trip = answered - asked; if (trip < 0 || trip > 3000) return
        tries.addLast(Try(answered, trip, watch - (asked + answered) / 2)); while (tries.size > 40 || answered - tries.first().at > 600_000) tries.removeFirst()
    }
    val known @Synchronized get() = tries.isNotEmpty()
    /** half the quickest round trip: the most the clocks can be off */
    val offBy @Synchronized get() = tries.minOfOrNull { it.trip / 2 } ?: -1
    /** a moment on the watch's clock, on the phone's running clock. Without any answer the two clocks are taken as equal */
    @Synchronized fun toPhone(watchMs: Long, wallMinusRunning: Long): Long = watchMs - (tries.minByOrNull { it.trip }?.offset ?: wallMinusRunning)
}

/** one compressed picture */
class Frame(val us: Long, val key: Boolean, val data: ByteArray)

/** the last few seconds of film, kept in memory only. Nothing reaches the storage until the watch says there was a ball */
class FrameRing(private val keepUs: Long, private val maxBytes: Long) {
    private val q = ArrayDeque<Frame>(); private var bytes = 0L
    val last @Synchronized get() = q.lastOrNull()?.us ?: Long.MIN_VALUE
    val first @Synchronized get() = q.firstOrNull()?.us ?: Long.MAX_VALUE
    @Synchronized fun add(f: Frame) {
        if (q.isNotEmpty() && f.us <= q.last().us) return // out of order: a damaged clip otherwise
        q.addLast(f); bytes += f.data.size
        while (q.size > 1 && (f.us - q.first().us > keepUs || bytes > maxBytes)) bytes -= q.removeFirst().data.size
    }
    @Synchronized fun clear() { q.clear(); bytes = 0 }
    /** from a complete picture at or before [fromUs] up to [toUs]; empty when that moment is gone or never was */
    @Synchronized fun cut(fromUs: Long, toUs: Long): List<Frame> {
        if (q.isEmpty() || q.first().us > toUs || q.last().us < fromUs) return emptyList()
        var s = q.indexOfLast { it.key && it.us <= fromUs }; if (s < 0) s = q.indexOfFirst { it.key }; if (s < 0) return emptyList()
        return q.subList(s, q.size).takeWhile { it.us <= toUs }
    }
}

/** which part of the film belongs to a ball, in microseconds around the moment of the hit (or of the arm coming over) */
data class Around(val before: Long, val after: Long) { companion object { val BAT = Around(1_600_000, 1_200_000); val BOWL = Around(2_600_000, 1_900_000) } }

/** for sharing: normal speed up to the ball, slow through the hit, normal again */
class SlowMap(private val hitUs: Long, fps: Int) {
    val factor = Math.round(fps / 30f).coerceIn(2, 4); private val a = hitUs - 350_000; private val b = hitUs + 450_000
    fun map(us: Long): Long = when { us <= a -> us; us <= b -> a + (us - a) * factor; else -> a + (b - a) * factor + (us - b) }
}
