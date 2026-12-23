package com.cricketcoach.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.cricketcoach.app.analytics.Analytics
import com.cricketcoach.app.analytics.Change
import com.cricketcoach.app.data.SessionCount
import com.cricketcoach.app.ui.components.*
import com.cricketcoach.app.ui.theme.LocalPal
import com.cricketcoach.app.ui.theme.Type
import com.cricketcoach.core.BallEvent

private class Pt(val day: String, val v: Float, val n: Int)

/** across sessions: only calls it progress when it's bigger than luck */
@Composable
fun ProgressScreen(balls: List<BallEvent>, sessions: List<SessionCount>, lefty: Boolean, sample: Boolean, runs: List<com.cricketcoach.core.Run> = emptyList()) {
    val p = LocalPal.current
    val by = remember(balls, sessions) { val g = balls.groupBy { it.sessionId }; sessions.sortedBy { it.session.startMs }.mapNotNull { s -> g[s.session.id]?.let { dayName(s.session.startMs) to Analytics(it, lefty) } } }
    val all = remember(balls) { Analytics(balls, lefty) }
    Title(if (sample) "Sample sessions, not your data" else "${by.size} ${if (by.size == 1) "session" else "sessions"}, ${all.all.size} balls", "Progress")
    if (all.all.isEmpty()) { Text("Play a few sessions and this page shows whether you're really getting better.", style = Type.text(16), color = p.mu, modifier = Modifier.padding(top = 24.dp)); return }

    val bat = by.filter { it.second.timed.size >= 5 }
    if (all.timed.isNotEmpty()) {
        val now = by.lastOrNull { it.second.timed.size >= 10 }; val before = by.filter { it.second.timed.isNotEmpty() && it !== now }.takeWhile { now != null && by.indexOf(it) < by.indexOf(now) }
        val k1 = before.sumOf { it.second.onTime }; val n1 = before.sumOf { it.second.timed.size }; val c = if (now == null) Change.TOO_FEW else Analytics.change(k1, n1, now.second.onTime, now.second.timed.size)
        fun pc(k: Int, n: Int) = Math.round(k * 100f / n)
        Text(when (c) { Change.UP -> "Your timing is getting better"; Change.DOWN -> "Timing slipped last time"; Change.SAME -> "Timing is holding steady"; Change.TOO_FEW -> "Building your baseline" }, style = Type.wide(26), color = p.tx, modifier = Modifier.padding(top = 20.dp))
        Text(when (c) {
            Change.UP, Change.DOWN -> "${pc(now!!.second.onTime, now.second.timed.size)}% on time last session, ${pc(k1, n1)}% before that. Too big a change to be luck."
            Change.SAME -> "${pc(now!!.second.onTime, now.second.timed.size)}% on time last session, ${pc(k1, n1)}% before that. A gap that size can be luck, so I'm not calling it a change."
            Change.TOO_FEW -> "It takes two sessions of ten balls or more before a comparison means anything."
        }, style = Type.text(16), color = p.mu2, modifier = Modifier.padding(top = 6.dp))
        if (bat.size >= 2) Section("On time, session by session", "Small dots are short sessions: read them loosely") { Trend(bat.map { Pt(it.first, it.second.onTime * 100f / it.second.timed.size, it.second.timed.size) }, "%", 0f, 100f) }
    }
    val sp = by.map { it.first to it.second.bat.filter { b -> b.shot != BallEvent.Shot.DEFENCE }.map { b -> b.batSpeedKmh } }.filter { it.second.size >= 5 }
    if (sp.size >= 2) { val c = Analytics.change(sp.dropLast(1).flatMap { it.second }, sp.last().second)
        Section("Bat speed", when (c) { Change.UP -> "Faster than your earlier sessions, and it's not luck"; Change.DOWN -> "Slower than your earlier sessions"; Change.SAME -> "About the same as before"; Change.TOO_FEW -> "Average for each session" }) { val v = sp.map { it.second.average().toFloat() }; Trend(sp.mapIndexed { i, x -> Pt(x.first, v[i], x.second.size) }, "km/h", v.min() - 8, v.max() + 8) } }
    if (all.shots.size > 1) Section("Every shot, all sessions", "Each dot is one ball, the newest 60 of each shot") { all.shots.forEachIndexed { i, r -> if (i > 0) Line(); Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.width(128.dp)) { Text(Analytics.label(r.shot), style = Type.strong(16), color = p.tx); Text(if (r.timed.isEmpty()) "${r.n} played" else "${r.onTime} of ${r.timed.size} on time", style = Type.text(13), color = p.mu) }; TimingStrip(r.balls.takeLast(60), Modifier.weight(1f), key = r.shot) } }; Row { Spacer(Modifier.width(128.dp)); Column(Modifier.weight(1f)) { TimingAxis() } } }
    val ran = sessions.sortedBy { it.session.startMs }.mapNotNull { s -> runs.filter { it.sessionId == s.session.id }.takeIf { it.isNotEmpty() }?.let { dayName(s.session.startMs) to it } }
    if (ran.size >= 2) Section("Running", "Top speed between the wickets, session by session") { val v = ran.map { (_, l) -> l.maxOf { it.topKmh }.toFloat() }; Trend(ran.mapIndexed { i, x -> Pt(x.first, v[i], x.second.size) }, "km/h", v.min() - 2, v.max() + 2, "runs")
        val (d, u) = metres(runs.sumOf { it.distanceM }); Text("$d $u run in ${ran.size} sessions.", style = Type.text(15), color = p.mu2, modifier = Modifier.padding(top = 8.dp)) }
    Section("Personal bests") {
        val best = by.filter { it.second.timed.size >= 10 }.maxByOrNull { it.second.onTime.toFloat() / it.second.timed.size }
        val rows = listOfNotNull(all.bestBat?.let { Triple("%.0f".format(it.batSpeedKmh), "km/h bat speed, estimate", Analytics.label(it.shot)) }, best?.let { Triple("${pc2(it.second)}%", "on time in a session", "${it.first}, ${it.second.timed.size} balls") },
            by.maxByOrNull { it.second.all.size }?.let { Triple("${it.second.all.size}", "balls in a session", it.first) }, if (all.paced.isNotEmpty()) Triple("%.0f".format(all.topPace), "km/h pace, estimate", "") else null,
            ran.maxByOrNull { (_, l) -> l.maxOf { it.topKmh } }?.let { (d, l) -> val t = l.maxBy { it.topKmh }; Triple("%.0f".format(t.topKmh), "km/h running" + if (t.gps) "" else ", estimate", d) }, ran.maxByOrNull { (_, l) -> l.sumOf { it.distanceM } }?.let { (d, l) -> val (v, u) = metres(l.sumOf { it.distanceM }); Triple(v, (if (u == "m") "metres" else "kilometres") + " run in a session", d) })
        rows.forEachIndexed { i, (v, l, w) -> if (i > 0) Line(); Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) { Text(v, style = Type.num(36), color = p.tx, modifier = Modifier.width(96.dp)); Column { Text(l, style = Type.strong(15), color = p.tx); if (w.isNotEmpty()) Text(w, style = Type.text(14), color = p.mu) } } }
    }
}
private fun pc2(a: Analytics) = Math.round(a.onTime * 100f / a.timed.size)

@Composable
private fun Trend(pts: List<Pt>, unit: String, lo: Float, hi: Float, what: String = "balls") {
    val p = LocalPal.current; val v = pts.takeLast(12); var sel by remember(v.size) { mutableIntStateOf(v.lastIndex) }; val s = v[sel.coerceIn(v.indices)]; val k = reveal(v.size); val c = if (p.dark) p.willow else p.act
    Row(verticalAlignment = Alignment.Bottom) { Text("%.0f".format(s.v), style = Type.num(44), color = p.tx); Text(if (unit == "%") "%" else " $unit", style = if (unit == "%") Type.num(26) else Type.strong(14), color = p.mu, modifier = Modifier.padding(bottom = 5.dp)); Text("${s.day}, ${s.n} $what", style = Type.text(15), color = p.mu, textAlign = TextAlign.End, modifier = Modifier.weight(1f).padding(bottom = 5.dp)) }
    Text("%.0f".format(hi) + if (unit == "%") "%" else " $unit", style = Type.text(12), color = p.mu, modifier = Modifier.padding(top = 10.dp))
    Canvas(Modifier.fillMaxWidth().height(150.dp).semantics { contentDescription = v.joinToString { "${it.day}: ${it.v.toInt()} $unit" } }.pointerInput(v.size) { detectTapGestures { o -> sel = (o.x / size.width * v.size).toInt().coerceIn(v.indices) } }) {
        val pad = 12.dp.toPx(); fun at(i: Int) = Offset(size.width * (i + .5f) / v.size, pad + (size.height - 2 * pad) * (1 - (v[i].v - lo) / (hi - lo)) * k + (size.height / 2) * (1 - k))
        for (g in 0..2) { val y = pad + (size.height - 2 * pad) * g / 2; drawLine(p.line, Offset(0f, y), Offset(size.width, y), 1.dp.toPx()) }
        val path = Path().apply { moveTo(at(0).x, at(0).y); for (i in 1 until v.size) lineTo(at(i).x, at(i).y) }; drawPath(path, c, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        v.forEachIndexed { i, x -> val r = (if (x.n >= 10) 6f else 3.6f).dp.toPx(); drawCircle(p.bg, r + 2.dp.toPx(), at(i)); drawCircle(if (i == sel) p.tx else c, if (i == sel) r + 1.dp.toPx() else r, at(i)) }
    }
    Text("%.0f".format(lo) + if (unit == "%") "%" else " $unit", style = Type.text(12), color = p.mu)
    Row(Modifier.fillMaxWidth().padding(top = 6.dp)) { Text(v.first().day, style = Type.text(13), color = p.mu, modifier = Modifier.weight(1f)); Text(v.last().day, style = Type.text(13), color = p.mu) }
}
