package com.cricketcoach.app.analytics

import com.cricketcoach.core.BallEvent
import com.cricketcoach.core.BallEvent.Kind
import com.cricketcoach.core.BallEvent.Shot
import com.cricketcoach.core.BallEvent.Timing
import kotlin.math.abs
import kotlin.math.sqrt

/** one shot type: only balls whose shot is known (clear to the watch, or confirmed by the player) */
data class ShotRow(val shot: Shot, val balls: List<BallEvent>) {
    val n = balls.size
    val timed = balls.filter { it.timing() != Timing.UNKNOWN }
    val onTime = balls.count { it.timing() == Timing.ON_TIME }
    val avgKmh = balls.map { it.batSpeedKmh }.averageOr(0.0)
}

/**
 * One thing worth saying, with the evidence for it. [balls] are the exact balls it is based on, so the player can look at them.
 * Nothing is said unless the balls really show it.
 */
data class Insight(val title: String, val why: String, val drill: String, val evidence: String, val balls: List<String>, val tone: Tone, val weight: Double) { enum class Tone { FIX, GOOD, CARE } }

/** a change between two groups of balls: only UP or DOWN when it is bigger than chance */
enum class Change { UP, DOWN, SAME, TOO_FEW }

/** Everything the screens show, computed from raw balls. Pure functions, no Android. */
class Analytics(all: List<BallEvent>, val lefty: Boolean = false) {
    val all = all.filter { !it.removed }
    val bat = this.all.filter { it.kind == Kind.BAT }
    val bowl = this.all.filter { it.kind == Kind.BOWL }
    /** balls the watch isn't sure about: ask, don't guess */
    val toCheck = bat.filter { it.needsCheck() }
    val hits = bat.filter { it.contact }

    // ---- timing: the headline ----
    val timed = bat.filter { it.timing() != Timing.UNKNOWN }
    val onTime = bat.count { it.timing() == Timing.ON_TIME }
    val early = bat.count { it.timing() == Timing.EARLY }
    val late = bat.count { it.timing() == Timing.LATE }
    val missed = bat.count { it.timing() == Timing.MISS }
    val noTiming = bat.size - timed.size

    // ---- shots ----
    val known = bat.filter { !it.needsCheck() && it.shot != null }
    val shots: List<ShotRow> = known.groupBy { it.shot!! }.map { (s, l) -> ShotRow(s, l) }.sortedByDescending { it.n }

    // ---- bat speed: full-blooded shots only, a block is meant to be slow ----
    private val attack = bat.filter { it.shot != Shot.DEFENCE }
    val avgBatKmh = attack.map { it.batSpeedKmh }.averageOr(0.0)
    val bestBat: BallEvent? = attack.maxByOrNull { it.batSpeedKmh }

    // ---- bowling ----
    /** balls with an estimated pace (watch on the bowling arm) */
    val paced = bowl.filter { !it.frontArm && it.paceKmh > 0 }
    val front = bowl.isNotEmpty() && paced.isEmpty()
    val avgPace = paced.map { it.paceKmh }.averageOr(0.0)
    val topPace = paced.maxOfOrNull { it.paceKmh } ?: 0.0
    val runUps = bowl.filter { it.runUpSpm > 0 }
    val avgRunUp = runUps.map { it.runUpSpm }.averageOr(0.0)
    val lengths: Map<BallEvent.Length, Int> = BallEvent.Length.entries.associateWith { l -> bowl.count { it.length == l } }
    val taggedBalls = bowl.count { it.length != null }
    /** the balls close to your own usual arm speed */
    val compared = bowl.filter { !it.usualPct.isNaN() }
    val steady = compared.count { abs(it.usualPct) <= 5 }
    val tiredAt: Int = bowl.indexOfFirst { it.fatigueDropPct > 0 } + 1
    val tiredPct = bowl.maxOfOrNull { it.fatigueDropPct } ?: 0.0

    /** how often the watch named the shot right, on the balls the player checked */
    val checked = bat.filter { it.verified && it.autoShot != null }
    val checkedRight = checked.count { it.autoShot == it.shot }

    /** most useful first; empty when the balls don't show anything clear */
    val insights: List<Insight> = buildList {
        for (r in shots) {
            val t = r.balls.filter { it.contact && !it.peakVsImpactMs.isNaN() }; if (t.size < MIN) continue
            val off = t.map { it.peakVsImpactMs }; val m = off.average(); val se = off.sd() / sqrt(t.size.toDouble()); val name = label(r.shot).lowercase()
            val side = if (m > 0) Timing.LATE else Timing.EARLY; val n = t.count { it.timing() == side }; val other = t.count { it.timing() == if (m > 0) Timing.EARLY else Timing.LATE }
            // a habit: the average is clearly off (not chance) and at least half the balls agree
            if (abs(m) > 2.7 * se + 4 && n * 2 >= t.size && n > other * 2) add(if (m > 0)
                Insight("Your ${name}s are late", "The bat is still speeding up when the ball arrives, so you hit it before full power.", lateDrill(r.shot), "$n of ${t.size} late, by ${off.filter { it > 0 }.averageOr(0.0).toInt()} ms on average", t.filter { it.timing() == side }.map { it.id }, Insight.Tone.FIX, n * abs(m))
              else Insight("Your ${name}s are early", "Your swing is already slowing down when the ball arrives.", "Drill: ask for slower balls and say \"wait\" as they bounce. Let the ball come under your eyes before you swing.", "$n of ${t.size} early, by ${-off.filter { it < 0 }.averageOr(0.0).toInt()} ms on average", t.filter { it.timing() == side }.map { it.id }, Insight.Tone.FIX, n * abs(m)))
        }
        if (bat.size >= 12 && missed >= 4 && lower(missed, bat.size) > .12) add(Insight("Missing too many", "$missed balls beat the bat.", "Drill: ten balls at half pace. Only watch the ball onto the bat, don't try to hit it hard.", "$missed of ${bat.size} missed", bat.filter { !it.contact }.map { it.id }, Insight.Tone.FIX, missed * 25.0))
        shots.filter { it.shot != Shot.DEFENCE && it.timed.size >= 8 && it.onTime * 100 >= it.timed.size * 80 && lower(it.onTime, it.timed.size) * (timed.size - it.timed.size).coerceAtLeast(1) > onTime - it.onTime }.maxByOrNull { lower(it.onTime, it.timed.size) }?.let {
            add(Insight("Your ${label(it.shot).lowercase()} is working", "It's the shot you time best.", "Trust it when the ball is there to hit.", "${it.onTime} of ${it.timed.size} on time", it.balls.map { b -> b.id }, Insight.Tone.GOOD, 60.0))
        }
        if (tiredAt > 0) add(Insight("You tired after ball $tiredAt", "Your arm slowed by ${tiredPct.toInt()}% compared with your first over, more than your normal ups and downs.", "Bowl shorter spells for now: stop around ball ${(tiredAt - 6).coerceAtLeast(6)}, rest, then go again.", "Last 6 balls against your first 6", bowl.filter { it.fatigueDropPct > 0 }.map { it.id }, Insight.Tone.CARE, 200.0))
        val good = lengths[BallEvent.Length.GOOD] ?: 0; val short = lengths[BallEvent.Length.SHORT] ?: 0; val full = taggedBalls - good - short
        if (taggedBalls >= 12 && good * 100 < taggedBalls * 40 && maxOf(short, full) >= 6) add(Insight(if (short > full) "Too many short balls" else "Too many full balls", "Only $good of $taggedBalls landed on a good length.", if (short > full) "Drill: put a cone on a good length and let go of the ball a touch earlier." else "Drill: put a cone on a good length and hold on to the ball a touch longer.", "$taggedBalls balls you marked", bowl.filter { it.length != null && it.length != BallEvent.Length.GOOD }.map { it.id }, Insight.Tone.FIX, 90.0))
    }.sortedByDescending { if (it.tone == Insight.Tone.GOOD) it.weight - 1e6 else it.weight }

    /** the one thing to put at the top */
    val focus: Insight? = insights.firstOrNull()

    companion object {
        /** fewer balls than this and nothing is claimed about a shot */
        const val MIN = 5
        fun label(s: Shot?) = when (s) {
            Shot.COVER_DRIVE -> "Cover drive"; Shot.STRAIGHT_DRIVE -> "Straight drive"; Shot.FLICK -> "Flick"
            Shot.PULL -> "Pull"; Shot.CUT -> "Cut"; Shot.DEFENCE -> "Defence"; null -> "Shot"
        }
        fun verdict(t: Timing) = when (t) { Timing.ON_TIME -> "On time"; Timing.EARLY -> "Early"; Timing.LATE -> "Late"; Timing.MISS -> "Missed"; Timing.UNKNOWN -> "Hit" }
        private fun lateDrill(s: Shot) = if (s == Shot.PULL || s == Shot.CUT) "Drill: short balls at half pace. Get the bat up as the bowler lets go, then swing." else "Drill: start your backlift as the bowler's arm comes over, so you only have to bring the bat down."

        /** lowest believable share for k of n (95% Wilson interval) */
        fun lower(k: Int, n: Int): Double { if (n == 0) return 0.0; val z = 1.96; val p = k.toDouble() / n; return (p + z * z / (2 * n) - z * sqrt(p * (1 - p) / n + z * z / (4.0 * n * n))) / (1 + z * z / n) }

        /** did the share of on-time balls really change? */
        fun change(k1: Int, n1: Int, k2: Int, n2: Int): Change {
            if (n1 < 10 || n2 < 10) return Change.TOO_FEW
            val p = (k1 + k2).toDouble() / (n1 + n2); val se = sqrt(p * (1 - p) * (1.0 / n1 + 1.0 / n2)); val d = k2.toDouble() / n2 - k1.toDouble() / n1
            return if (se == 0.0 || abs(d) < 2.33 * se) Change.SAME else if (d > 0) Change.UP else Change.DOWN
        }
        /** did an average (bat speed, pace) really change? */
        fun change(a: List<Double>, b: List<Double>): Change {
            if (a.size < 8 || b.size < 8) return Change.TOO_FEW
            val se = sqrt(a.sd().let { it * it } / a.size + b.sd().let { it * it } / b.size); val d = b.average() - a.average()
            return if (abs(d) < 2.6 * se || abs(d) < 0.02 * abs(a.average())) Change.SAME else if (d > 0) Change.UP else Change.DOWN
        }
    }
}

fun List<Number>.averageOr(d: Double) = if (isEmpty()) d else sumOf { it.toDouble() } / size
fun List<Double>.sd(): Double { if (size < 2) return 0.0; val m = average(); return sqrt(sumOf { (it - m) * (it - m) } / (size - 1)) }
