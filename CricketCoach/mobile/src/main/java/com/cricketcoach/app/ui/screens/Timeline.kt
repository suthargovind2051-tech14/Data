package com.cricketcoach.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cricketcoach.app.analytics.Analytics
import com.cricketcoach.app.ui.components.*
import com.cricketcoach.app.ui.theme.LocalPal
import com.cricketcoach.app.ui.theme.Type
import com.cricketcoach.app.video.ClipStore
import com.cricketcoach.app.video.Film
import com.cricketcoach.core.BallEvent
import com.cricketcoach.core.BallEvent.Kind
import com.cricketcoach.core.BallEvent.Timing
import com.cricketcoach.core.Run
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

enum class Part(val label: String) { ALL("All"), BAT("Batting"), BOWL("Bowling"), RUN("Running") }

/** what the list shows; kept while a ball is open, so coming back finds it as it was */
data class BallView(val part: Part = Part.ALL, val timing: Timing? = null)

/** one line of the session, newest first */
sealed class Entry(val key: String) {
    /** [no] counts within batting or within bowling; [runs] came straight after this ball */
    class Ball(val e: BallEvent, val no: Int, val runs: List<Run>) : Entry("b" + e.id)
    /** a run on its own line: every one under Running, elsewhere only those that belong to no ball */
    class Ran(val r: Run, val after: Ball?) : Entry("r" + r.id)
    /** batting changed to bowling or back */
    class Spell(val bat: Boolean, val from: Long, val to: Long, val n: Int) : Entry("s$bat$from")
}

/** the whole session in the order it happened. Removed balls are left out; their runs stay, on their own */
fun timeline(balls: List<BallEvent>, runs: List<Run>, part: Part, timing: Timing? = null): List<Entry> {
    val real = balls.filter { !it.removed }.sortedBy { it.timeMs }; val ran = runs.filter { it.ballId.isNotEmpty() }.groupBy { it.ballId }
    val all = real.groupBy { it.kind }.flatMap { (_, l) -> l.mapIndexed { i, e -> Entry.Ball(e, i + 1, ran[e.id].orEmpty().sortedBy { it.timeMs }) } }; val by = all.associateBy { it.e.id }
    fun at(x: Entry) = when (x) { is Entry.Ball -> x.e.timeMs; is Entry.Ran -> x.r.timeMs; is Entry.Spell -> x.to }
    val loose = runs.filter { it.ballId !in by }.map { Entry.Ran(it, null) }
    return when (part) {
        Part.RUN -> runs.map { Entry.Ran(it, by[it.ballId]) }.sortedByDescending(::at)
        Part.BOWL -> all.filter { it.e.kind == Kind.BOWL }.sortedByDescending(::at)
        Part.BAT -> (all.filter { it.e.kind == Kind.BAT && (timing == null || it.e.timing() == timing) } + if (timing == null) loose else emptyList()).sortedByDescending(::at)
        Part.ALL -> { val l = (all + loose).sortedByDescending(::at); if (real.distinctBy { it.kind }.size < 2) return l
            val out = ArrayList<Entry>(); var spell = ArrayList<Entry>(); var bat: Boolean? = null
            fun close() { if (spell.isEmpty()) return; out += Entry.Spell(bat != false, at(spell.last()), at(spell.first()), spell.count { it is Entry.Ball }); out += spell; spell = ArrayList() }
            l.forEachIndexed { i, x -> val k = ((x as? Entry.Ball) ?: l.drop(i).firstNotNullOfOrNull { it as? Entry.Ball })?.let { it.e.kind == Kind.BAT } ?: true; // a sprint belongs with the ball before it
                if (bat != null && k != bat) close(); bat = k; spell += x }; close(); out }
    }
}

/** balls bowled are counted in overs, balls faced one by one */
fun ballNo(kind: Kind, no: Int) = if (kind == Kind.BAT) "$no" else "${(no - 1) / 6}.${(no - 1) % 6 + 1}"
private fun timingShort(e: BallEvent) = when (e.timing()) { Timing.EARLY, Timing.LATE -> "%.0f ms %s".format(abs(e.peakVsImpactMs), if (e.timing() == Timing.EARLY) "early" else "late"); Timing.UNKNOWN -> "Timing not clear"; else -> Analytics.verdict(e.timing()) }
private fun armShort(e: BallEvent) = if (e.usualPct.isNaN()) "Learning your usual" else if (abs(e.usualPct) <= 5) "Usual arm speed" else "%.0f%% %s arm".format(abs(e.usualPct), if (e.usualPct > 0) "faster" else "slower")
private fun title(e: BallEvent) = if (e.kind == Kind.BAT) Analytics.label(e.shot) + (if (e.needsCheck()) "?" else "") else when (e.length) { null -> "Length not marked"; BallEvent.Length.YORKER -> "Yorker"; else -> lengthLabel(e.length) + " length" }
private fun ranTitle(r: Run, after: Entry.Ball?) = if (r.runs() == 0) "Sprint" else "Ran ${r.runs()}"
private fun ranWords(r: Run) = (if (r.gps) "" else "about ") + "%.0f m, top %.0f km/h".format(r.distanceM, r.topKmh)

/** the first page of Balls: every ball and every run, one under the other */
@Composable
fun TimelineScreen(balls: List<BallEvent>, runs: List<Run>, day: String, live: Boolean, video: Boolean, view: BallView, onView: (BallView) -> Unit, state: LazyListState, onOpen: (BallPick) -> Unit) {
    val p = LocalPal.current; val real = remember(balls) { balls.filter { !it.removed } }; val bat = real.count { it.kind == Kind.BAT }; val bowl = real.size - bat
    val parts = listOf(Part.ALL to real.size, Part.BAT to bat, Part.BOWL to bowl, Part.RUN to runs.size).filter { it.second > 0 }; val on = if (parts.any { it.first == view.part }) view.part else Part.ALL
    val timing = view.timing.takeIf { t -> on == Part.BAT && real.any { it.kind == Kind.BAT && it.timing() == t } }; val rows = remember(balls, runs, on, timing) { timeline(balls, runs, on, timing) }
    val ctx = LocalContext.current; val changed by Film.changes.collectAsState(); val filmed by produceState(emptySet<String>(), video, changed, real.size) { value = if (video) withContext(Dispatchers.IO) { ClipStore.of(ctx).all().map { it.id }.toSet() } else emptySet() }
    fun open(b: Entry.Ball) { val k = b.e.kind; val t = timing; onOpen(if (t == null) BallPick(k, ball = b.e.id) else BallPick(k, Analytics.verdict(t), real.filter { it.kind == k && it.timing() == t }.map { it.id }.toSet(), b.e.id)) }
    LazyColumn(state = state, modifier = Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 32.dp)) {
        item("top") { Column {
            Title(day + if (live) ", live" else "", "Every ball")
            if (parts.size > 2) Chips(14) { parts.forEach { (x, n) -> Pick(if (x == Part.ALL) x.label else "${x.label} $n", x == on) { onView(BallView(x)) } } }
            if (on == Part.BAT || on == Part.ALL && bowl == 0) { val t = Timing.entries.associateWith { k -> real.count { it.kind == Kind.BAT && it.timing() == k } }.filter { it.value > 0 && it.key != Timing.UNKNOWN }
                if (t.size > 1) Chips(8) { listOf(Timing.EARLY, Timing.ON_TIME, Timing.LATE, Timing.MISS).forEach { k -> t[k]?.let { n -> Pick("${Analytics.verdict(k)} $n", timing == k, dot = p.of(k)) { onView(BallView(Part.BAT, if (timing == k) null else k)) } } } } }
            Text(if (real.isEmpty() && runs.isEmpty()) "Nothing here yet. Play a session and every ball shows up." else summary(on, real, runs), style = Type.text(15), color = p.mu2, modifier = Modifier.padding(top = 14.dp))
            if (real.isNotEmpty()) Text(if (on == Part.RUN) "Tap a run to open its ball." else "Tap a ball to open it." + if (bat > 0 && on != Part.BOWL) " Bat speed is an estimate." else "", style = Type.text(14), color = p.mu, modifier = Modifier.padding(top = 2.dp, bottom = 8.dp))
        } }
        itemsIndexed(rows, key = { _, x -> x.key }, contentType = { _, x -> x::class }) { i, x ->
            val up = i > 0 && rows[i - 1] !is Entry.Spell; val down = i < rows.lastIndex && rows[i + 1] !is Entry.Spell
            when (x) { is Entry.Spell -> SpellRow(x, i == 0); is Entry.Ball -> BallRow(x, up, down, x.e.id in filmed) { open(x) }; is Entry.Ran -> RanRow(x, up, down, x.after?.let { b -> { onOpen(BallPick(b.e.kind, ball = b.e.id)) } }) }
        }
    }
}

@Composable
private fun Chips(top: Int, content: @Composable RowScope.() -> Unit) = Row(Modifier.padding(top = top.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), content = content)

private fun summary(part: Part, real: List<BallEvent>, runs: List<Run>): String {
    val bat = real.filter { it.kind == Kind.BAT }; val timed = bat.count { it.timing() in listOf(Timing.EARLY, Timing.ON_TIME, Timing.LATE) }; val bowl = real.filter { it.kind == Kind.BOWL }; val known = bowl.filter { !it.usualPct.isNaN() }
    val b = if (timed > 0) "${bat.count { it.timing() == Timing.ON_TIME }} of $timed on time" else null; val o = if (bowl.isNotEmpty()) overs(bowl.size) + " overs bowled" else null; val near = if (runs.all { it.gps }) "" else "about "
    val r = if (runs.isNotEmpty()) { val (v, u) = metres(runs.sumOf { it.distanceM }); val n = runs.sumOf { it.runs() }; (if (n > 0) "$n ${if (n == 1) "run" else "runs"}, " else "") + "$near$v $u run" } else null
    return when (part) { Part.ALL -> listOfNotNull(b, r, o); Part.BAT -> listOfNotNull(b, r); Part.BOWL -> listOfNotNull(o, if (known.isNotEmpty()) "${known.count { abs(it.usualPct) <= 5 }} of ${known.size} at your usual arm speed" else null)
        Part.RUN -> listOfNotNull(r, "top speed %.0f km/h".format(runs.maxOfOrNull { it.topKmh } ?: 0.0)) }.joinToString(", ")
}

@Composable
private fun SpellRow(s: Entry.Spell, first: Boolean) { val p = LocalPal.current; val f = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }; val a = f.format(Date(s.from)); val z = f.format(Date(s.to))
    Row(Modifier.fillMaxWidth().padding(top = if (first) 8.dp else 22.dp, bottom = 6.dp), verticalAlignment = Alignment.Bottom) { Text(if (s.bat) "Batting" else "Bowling", style = Type.wide(19), color = p.tx, modifier = Modifier.weight(1f).semantics { heading() }); Text(if (a == z) a else "$a to $z", style = Type.text(14), color = p.mu) } }

/** the thread that ties the session together runs behind the numbers */
private fun Modifier.thread(c: Color, up: Boolean, down: Boolean, mid: Float) = drawBehind { val x = 22.dp.toPx(); val m = mid.dp.toPx(); if (up) drawLine(c, Offset(x, 0f), Offset(x, m), 2.dp.toPx()); if (down) drawLine(c, Offset(x, m), Offset(x, size.height), 2.dp.toPx()) }

@Composable
private fun Disc(text: String, c: Color, hollow: Boolean = false) { val p = LocalPal.current
    Box(Modifier.size(44.dp).clip(CircleShape).background(p.bg).border(if (hollow) 1.5.dp else 3.dp, c, CircleShape), contentAlignment = Alignment.Center) { Text(text, style = Type.num(if (text.length > 3) 16 else 19), color = p.tx, maxLines = 1) } }

@Composable
private fun BallRow(b: Entry.Ball, up: Boolean, down: Boolean, filmed: Boolean, onOpen: () -> Unit) {
    val p = LocalPal.current; val e = b.e; val bat = e.kind == Kind.BAT; val red = if (p.dark) Color(0xFFDD4A36) else p.leather; val no = ballNo(e.kind, b.no); val sub = if (bat) timingShort(e) else armShort(e)
    val big = if (bat) "%.0f".format(e.batSpeedKmh) to "km/h" else if (!e.frontArm) "%.0f".format(e.paceKmh) to "km/h est." else if (e.runUpSpm > 0) "%.0f".format(e.runUpSpm) to "steps/min" else null
    Column(Modifier.fillMaxWidth().thread(p.tr, up, down, 31f).clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClickLabel = "Open", onClick = onOpen).semantics { contentDescription = "Ball $no, ${title(e)}, $sub" + (big?.let { ", ${it.first} ${it.second}" } ?: "") + b.runs.joinToString("") { ", ran ${it.runs()}, " + ranWords(it) } + if (filmed) ", filmed" else "" }) {
        Row(Modifier.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Disc(no, if (bat) p.of(e.timing()) else red, bat && e.timing() == Timing.MISS)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) { Text(title(e), style = Type.strong(17), color = p.tx, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, false)); if (filmed) Canvas(Modifier.padding(start = 8.dp).size(18.dp)) { drawCircle(p.tr); val s = size.width; drawPath(Path().apply { moveTo(s * .4f, s * .28f); lineTo(s * .74f, s * .5f); lineTo(s * .4f, s * .72f); close() }, p.tx) } }
                Text(sub, style = Type.text(14), color = p.mu2, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Column(Modifier.padding(start = 10.dp), horizontalAlignment = Alignment.End) {
                if (big != null) Row(verticalAlignment = Alignment.Bottom) { Text(big.first, style = Type.num(23), color = p.tx); Text(" " + big.second, style = Type.text(13), color = p.mu) }
                if (bat) MiniTiming(e) else MiniArm(e, red)
            }
        }
        b.runs.forEach { r -> Row(Modifier.padding(start = 56.dp, bottom = 8.dp).fillMaxWidth().clip(RoundedCornerShape(13.dp)).background(p.sf).padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) { Arrow(p.mu2); Text(ranTitle(r, b), style = Type.strong(14), color = p.tx, modifier = Modifier.padding(start = 8.dp).weight(1f)); Text(ranWords(r), style = Type.text(14), color = p.mu2, maxLines = 1) } }
    }
}

@Composable
private fun RanRow(x: Entry.Ran, up: Boolean, down: Boolean, onOpen: (() -> Unit)?) { val p = LocalPal.current; val r = x.r; val a = x.after; val from = if (a == null) (if (r.runs() == 0) "Not after a shot" else "Its ball was removed") else "After ball ${ballNo(a.e.kind, a.no)}, " + Analytics.label(a.e.shot).lowercase()
    Row(Modifier.fillMaxWidth().thread(p.tr, up, down, 31f).clip(RoundedCornerShape(16.dp)).then(if (onOpen != null) Modifier.clickable(role = Role.Button, onClickLabel = "Open", onClick = onOpen) else Modifier).semantics(mergeDescendants = true) { }.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        if (a == null) Box(Modifier.size(44.dp).clip(CircleShape).background(p.bg).border(1.5.dp, p.mu, CircleShape), contentAlignment = Alignment.Center) { Arrow(p.mu2) } else Disc("${r.runs()}", p.act)
        Column(Modifier.weight(1f).padding(start = 12.dp)) { Text(ranTitle(r, a), style = Type.strong(17), color = p.tx); Text(from, style = Type.text(14), color = p.mu2, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        Column(Modifier.padding(start = 10.dp), horizontalAlignment = Alignment.End) { Row(verticalAlignment = Alignment.Bottom) { Text("%.0f".format(r.topKmh), style = Type.num(23), color = p.tx); Text(" km/h top", style = Type.text(13), color = p.mu) }; Text((if (r.gps) "" else "about ") + "%.0f m in %.1f s".format(r.distanceM, r.durationMs / 1000.0), style = Type.text(14), color = p.mu2) }
    } }

@Composable
private fun Arrow(c: Color) = Canvas(Modifier.size(16.dp)) { val s = size.width; val w = 2.dp.toPx(); drawLine(c, Offset(s * .1f, s / 2), Offset(s * .88f, s / 2), w, StrokeCap.Round); drawLine(c, Offset(s * .58f, s * .22f), Offset(s * .88f, s / 2), w, StrokeCap.Round); drawLine(c, Offset(s * .58f, s * .78f), Offset(s * .88f, s / 2), w, StrokeCap.Round) }

/** early, on time, late in one glance: the same places as the big timing bar */
@Composable
private fun MiniTiming(e: BallEvent) { val p = LocalPal.current; val tol = e.timingTolMs().toFloat(); val t = e.timing()
    Canvas(Modifier.padding(top = 3.dp).size(96.dp, 14.dp)) { val r = 6.dp.toPx(); val h = 4.dp.toPx(); val g = 1.5.dp.toPx(); val y = size.height / 2; fun x(ms: Float) = size.width / 2 + (ms / EDGE_MS).coerceIn(-1f, 1f) * (size.width / 2 - r)
        fun zone(c: Color, a: Float, b: Float) = drawRoundRect(c.copy(alpha = .35f), Offset(a, y - h / 2), Size(b - a, h), CornerRadius(h / 2))
        zone(p.early, 0f, x(-tol) - g); zone(p.good, x(-tol) + g, x(tol) - g); zone(p.late, x(tol) + g, size.width)
        if (t == Timing.EARLY || t == Timing.ON_TIME || t == Timing.LATE) drawCircle(p.of(t), r, Offset(x(e.peakVsImpactMs.toFloat()), y)) } }

/** arm speed against the usual: the lighter middle is within 5 percent */
@Composable
private fun MiniArm(e: BallEvent, red: Color) { val p = LocalPal.current
    Canvas(Modifier.padding(top = 3.dp).size(96.dp, 14.dp)) { val r = 6.dp.toPx(); val h = 4.dp.toPx(); val y = size.height / 2; fun x(v: Float) = size.width / 2 + (v / 12f).coerceIn(-1f, 1f) * (size.width / 2 - r)
        drawRoundRect(p.tr, Offset(0f, y - h / 2), Size(size.width, h), CornerRadius(h / 2)); drawRect(p.mu.copy(alpha = .6f), Offset(x(-5f), y - h / 2), Size(x(5f) - x(-5f), h)); if (!e.usualPct.isNaN()) drawCircle(red, r, Offset(x(e.usualPct.toFloat()), y)) } }
