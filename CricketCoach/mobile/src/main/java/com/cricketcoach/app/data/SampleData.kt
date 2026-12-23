package com.cricketcoach.app.data

import com.cricketcoach.core.BallEvent
import com.cricketcoach.core.BallEvent.Shot
import com.cricketcoach.core.Projection
import java.util.Random
import kotlin.math.abs
import kotlin.math.exp

/** Made-up sessions, so every screen can be explored before the first real one. Always marked as a sample. */
object SampleData {
    private val PLANE = mapOf(Shot.STRAIGHT_DRIVE to 0.0, Shot.COVER_DRIVE to -.55, Shot.FLICK to .55, Shot.PULL to .94, Shot.CUT to -.94, Shot.DEFENCE to 0.05)
    private val SPEED = mapOf(Shot.STRAIGHT_DRIVE to 106.0, Shot.COVER_DRIVE to 108.0, Shot.FLICK to 94.0, Shot.PULL to 101.0, Shot.CUT to 99.0, Shot.DEFENCE to 48.0)

    /** six sessions over three weeks, timing slowly improving, pulls still late */
    fun sessions(now: Long, lefty: Boolean, onBowlingArm: Boolean): List<Pair<SessionRow, List<BallEvent>>> = (0..5).map { k ->
        val r = Random(40L + k); val start = now - (5 - k) * 4 * 86_400_000L - (if (k == 5) 50 else 20 + r.nextInt(200)) * 60_000L; val sid = "sample-$k"
        val out = ArrayList<BallEvent>(); val counts = if (k == 5) listOf(9, 8, 8, 6, 3, 5) else List(6) { 2 + r.nextInt(6) }
        val order = Shot.entries.let { listOf(Shot.COVER_DRIVE, Shot.STRAIGHT_DRIVE, Shot.PULL, Shot.CUT, Shot.FLICK, Shot.DEFENCE) }.flatMapIndexed { i, s -> List(counts[i]) { s } }.shuffled(r)
        order.forEachIndexed { i, s -> out += bat(r, sid, start + i * 40_000L, s, k, lefty) }
        val n = if (k == 5) 20 else r.nextInt(3) * 6; for (i in 0 until n) out += bowl(r, sid, start + (order.size + i) * 45_000L + 240_000L, i, onBowlingArm)
        SessionRow(sid, if (k == 5) now else start, if (k == 5) now else start + 60 * 60_000L, "AUTO", sample = true) to out
    }

    /** runs after a few of the balls */
    fun runs(balls: List<BallEvent>): List<com.cricketcoach.core.Run> = balls.filter { it.contact && it.kind == BallEvent.Kind.BAT && it.shot != Shot.DEFENCE }.filterIndexed { i, _ -> i % 4 == 1 }.mapIndexed { i, b ->
        val r = Random(b.timeMs); val two = i % 3 == 0; val top = 18.5 + r.nextGaussian() * 1.6; val m = (if (two) 35.6 else 17.8) + r.nextGaussian() * 1.2
        com.cricketcoach.core.Run().apply { id = "${b.id}-run"; sessionId = b.sessionId; timeMs = b.timeMs + 900; distanceM = m; topKmh = top; avgKmh = top * (if (two) .72 else .78); durationMs = (m / (avgKmh / 3.6) * 1000).toLong(); steps = (m / 1.35).toInt(); turns = if (two) 1 else 0; ballId = b.id; gps = true }
    }

    private fun bat(r: Random, sid: String, t: Long, s: Shot, k: Int, lefty: Boolean) = BallEvent().apply {
        id = "$sid-$t"; sessionId = sid; kind = BallEvent.Kind.BAT; timeMs = t; shot = s; autoShot = s; heartRate = 118 + r.nextInt(30); sampleHz = 100.0; confidence = 1.0; fromStance = true
        contact = r.nextDouble() > .09; peakOmega = (SPEED.getValue(s) + r.nextGaussian() * 5) / (1.18 * 3.6); batSpeedKmh = peakOmega * 1.18 * 3.6
        swingPlane = (PLANE.getValue(s) + r.nextGaussian() * .08).coerceIn(-1.0, 1.0); shotSure = if (r.nextInt(16) == 0) .55 else .93
        peakVsImpactMs = if (!contact) Double.NaN else (if (s == Shot.PULL) 27.0 else -1.0) + r.nextGaussian() * (17 - k * 1.3)
        timingScore = if (contact) (100 - .8 * maxOf(0.0, abs(peakVsImpactMs) - 15)).toInt().coerceIn(0, 100) else 0
        backliftDeg = 62 + r.nextGaussian() * 9; downswingMs = 205 + r.nextGaussian() * 20; wristRollDeg = r.nextGaussian() * 10; impactStrength = if (contact) 40.0 else 3.0
        val pk = if (contact) peakVsImpactMs else 0.0; curveFromMs = -400; curve = (-40..25).joinToString(",") { val x = it * 10 - pk; "${((.6 + (peakOmega - .6) * exp(-x * x / 9000) * (if (contact && it > 0) .8 else 1.0) + (if (it in -38..-24) 2.2 else 0.0)) * 10).toInt()}" }
        Projection.apply(this, !lefty)
    }
    private fun bowl(r: Random, sid: String, t: Long, i: Int, arm: Boolean) = BallEvent().apply {
        id = "$sid-b$t"; sessionId = sid; kind = BallEvent.Kind.BOWL; timeMs = t; heartRate = 135 + r.nextInt(25); sampleHz = 100.0; confidence = 1.0; frontArm = !arm
        peakOmega = (if (arm) 30.0 else 14.0) * (1 + r.nextGaussian() * .028); if (arm) { armSpeedMs = peakOmega * .77; paceKmh = armSpeedMs * 3.6 * 1.3; releaseHeightM = 2.07 + r.nextGaussian() * .03; armTiltDeg = 10 + r.nextGaussian() * 2 }
        if (i >= 4) usualPct = (peakOmega / (if (arm) 30.0 else 14.0) - 1) * 100; consistency = if (i >= 4) (100 - 2.5 * abs(usualPct)).toInt() else 0
        runUpSpm = 166 + r.nextGaussian() * 5; runUpSpeedMs = runUpSpm / 60 * 1.19; actionMs = 420 + r.nextGaussian() * 18
        length = BallEvent.Length.entries[listOf(0, 1, 1, 2, 2, 2, 2, 3)[r.nextInt(8)]]
        curveFromMs = -500; curve = (-50..30).joinToString(",") { val x = it * 10.0; "${((4 + 1.5 * kotlin.math.sin(it / 2.8) + (peakOmega - 4) * exp(-x * x / 14000)) * 10).toInt()}" }
    }
}
