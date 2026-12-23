package com.cricketcoach.app.analytics

import com.cricketcoach.core.BallEvent
import com.cricketcoach.core.BallEvent.Timing
import kotlin.math.abs

/** which other ball to put next to this one */
enum class Against(val label: String) { BEST("Next to your best"), WORST("Next to your worst") }

/** two balls of the same shot, side by side */
object Compare {
    private fun judged(l: List<BallEvent>, like: BallEvent) = l.filter { !it.removed && it.shot != null && it.shot == like.shot && it.contact && !it.peakVsImpactMs.isNaN() }
    /** the best is on time, and of those the one with the fastest bat; the worst is furthest from on time */
    fun find(l: List<BallEvent>, e: BallEvent, how: Against): BallEvent? {
        val j = judged(l, e)
        return when (how) {
            Against.BEST -> j.filter { it.timing() == Timing.ON_TIME }.maxByOrNull { it.batSpeedKmh } ?: j.minByOrNull { abs(it.peakVsImpactMs) }
            Against.WORST -> j.maxByOrNull { abs(it.peakVsImpactMs) }
        }?.takeIf { it.id != e.id && (how == Against.BEST || it.timing() != Timing.ON_TIME) }
    }
    /** best and worst of one shot, when they really are different */
    fun pair(l: List<BallEvent>): Pair<BallEvent, BallEvent>? { val any = l.firstOrNull() ?: return null; val b = find(l, BallEvent().apply { shot = any.shot }, Against.BEST) ?: return null; val w = find(l, b, Against.WORST) ?: return null; return if (abs(w.peakVsImpactMs - b.peakVsImpactMs) >= 15) b to w else null }

    /** what was different, biggest first; only differences larger than the sensor's own error */
    fun words(a: BallEvent, b: BallEvent): String {
        val out = ArrayList<Pair<Double, String>>(); fun add(size: Double, s: String) { if (size >= 1) out += size to s }
        if (!a.peakVsImpactMs.isNaN() && !b.peakVsImpactMs.isNaN()) { val d = a.peakVsImpactMs - b.peakVsImpactMs; add(abs(d) / 15, "your bat got there %.0f ms %s".format(abs(d), if (d > 0) "later" else "earlier")) }
        if (a.downswingMs > 0 && b.downswingMs > 0) { val d = a.downswingMs - b.downswingMs; add(abs(d) / 25, "the downswing took %.2f s longer".format(abs(d) / 1000).let { if (d > 0) it else it.replace("longer", "less") }) }
        if (a.backliftDeg > 5 && b.backliftDeg > 5) { val d = a.backliftDeg - b.backliftDeg; add(abs(d) / 10, "your wrist went %.0f° %s in the backlift".format(abs(d), if (d > 0) "higher" else "less high")) }
        if (a.batSpeedKmh > 0 && b.batSpeedKmh > 0) { val d = (a.batSpeedKmh / b.batSpeedKmh - 1) * 100; add(abs(d) / 6, "the bat was about %.0f%% %s".format(abs(d), if (d > 0) "faster" else "slower")) }
        if (out.isEmpty()) return "The two swings are the same as far as the watch can tell."
        val t = out.sortedByDescending { it.first }.take(2).map { it.second }; return "On this ball " + t.joinToString(", and ") + "."
    }
}
