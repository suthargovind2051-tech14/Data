package com.cricketcoach.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.cricketcoach.app.analytics.Analytics
import com.cricketcoach.app.analytics.Insight
import com.cricketcoach.app.data.SessionCount
import com.cricketcoach.app.ui.components.*
import com.cricketcoach.app.ui.theme.LocalPal
import com.cricketcoach.app.ui.theme.Type
import com.cricketcoach.app.analytics.Against
import com.cricketcoach.app.analytics.Compare
import com.cricketcoach.app.data.Swings
import com.cricketcoach.core.BallEvent
import com.cricketcoach.core.Run
import androidx.compose.ui.platform.LocalContext
import com.cricketcoach.core.BallEvent.Kind
import com.cricketcoach.core.BallEvent.Timing
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.abs

/** which balls to open on the Balls page */
data class BallPick(val kind: Kind, val title: String? = null, val ids: Set<String>? = null, val ball: String? = null, val against: Against? = null)

fun dayName(ms: Long, now: Long = System.currentTimeMillis()): String {
    fun day(t: Long) = Calendar.getInstance().apply { timeInMillis = t; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
    return when (Math.round((day(now) - day(ms)) / 86_400_000.0).toInt()) { 0 -> "Today"; 1 -> "Yesterday"; in 2..6 -> SimpleDateFormat("EEEE", Locale.getDefault()).format(Date(ms)); else -> SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(ms)) }
}
fun overs(n: Int) = "${n / 6}.${n % 6}"

@Composable
fun TodayScreen(a: Analytics, sessions: List<SessionCount>, current: String?, live: Boolean, sample: Boolean, hiddenByFilter: Int, runs: List<Run>, onShareCard: () -> Unit, onFilm: (() -> Unit)?, onSession: (String) -> Unit, onOpen: (BallPick) -> Unit,
                onFix: (BallEvent, BallEvent.Shot) -> Unit, onRemove: (BallEvent) -> Unit, onSample: () -> Unit, onClearSample: () -> Unit, onWatch: (String?) -> Unit) {
    val p = LocalPal.current; val s = sessions.firstOrNull { it.session.id == current }?.session
    if (a.all.isEmpty()) { Empty(live, onSample, onFilm, onWatch); return }
    Title(if (sample) "Sample session, not your data" else s?.let { SimpleDateFormat("EEE d MMMM, HH:mm", Locale.getDefault()).format(Date(it.startMs)) } ?: "", s?.let { dayName(it.startMs) } ?: "Today") {
        if (live) LiveStop { onWatch(null) } else if (sample) Text("Remove", style = Type.strong(14), color = p.tx, modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(p.sf).clickable(role = Role.Button, onClick = onClearSample).padding(14.dp))
    }
    if (sessions.size > 1) Row(Modifier.padding(top = 14.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { val names = sessions.take(20).groupingBy { dayName(it.session.startMs) }.eachCount()
        sessions.take(20).forEach { x -> val d = dayName(x.session.startMs); Pick(if ((names[d] ?: 0) > 1) d + SimpleDateFormat(" HH:mm", Locale.getDefault()).format(Date(x.session.startMs)) else d, x.session.id == current) { onSession(x.session.id) } } }
    var kind by remember(current) { mutableStateOf(if (a.bat.isNotEmpty()) Kind.BAT else Kind.BOWL) }
    if (a.bat.isNotEmpty() && a.bowl.isNotEmpty()) Choice(listOf("Batting", "Bowling"), if (kind == Kind.BAT) 0 else 1, Modifier.padding(top = 10.dp)) { kind = if (it == 0) Kind.BAT else Kind.BOWL }
    if ((kind == Kind.BAT && a.bat.isNotEmpty()) || a.bowl.isEmpty()) Batting(a, runs, onOpen, onFix, onRemove) else Bowling(a, onOpen)
    if (hiddenByFilter > 0) Text("$hiddenByFilter you marked as not a ball ${if (hiddenByFilter == 1) "is" else "are"} left out of everything here.", style = Type.text(14), color = p.mu, modifier = Modifier.padding(top = 22.dp))
    if (onFilm != null && live) FilmCard(onFilm)
    if (!live) Section("Share it", "A picture of this session for WhatsApp or Instagram") { Btn("Make a share card", Modifier.fillMaxWidth(), p.sf, p.tx, onShareCard) }
    if (!live) Section("Play again", "Starts on your watch") { StartBall(false, { onWatch("BAT") }, { onWatch("BOWL") }, Modifier.fillMaxWidth().height(92.dp)) }
    if (!live && onFilm != null) FilmCard(onFilm)
}

@Composable
private fun LiveStop(onStop: () -> Unit) {
    val p = LocalPal.current; val a by rememberInfiniteTransition(label = "live").animateFloat(.3f, 1f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "l")
    Row(Modifier.clip(RoundedCornerShape(14.dp)).background(p.leather).clickable(role = Role.Button, onClickLabel = "Stop the session on the watch", onClick = onStop).padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(p.onLeather.copy(alpha = a))); Text("  Live, stop", style = Type.strong(14), color = p.onLeather)
    }
}

@Composable
private fun Batting(a: Analytics, runs: List<Run>, onOpen: (BallPick) -> Unit, onFix: (BallEvent, BallEvent.Shot) -> Unit, onRemove: (BallEvent) -> Unit) {
    val p = LocalPal.current
    fun of(t: Timing) = BallPick(Kind.BAT, Analytics.verdict(t), a.bat.filter { it.timing() == t }.map { it.id }.toSet())
    Ground(a.bat.map { p.of(it.timing()) }, a.bat.map { it.timing() == Timing.MISS }, "${a.onTime} of ${a.timed.size} balls on time, ${a.early} early, ${a.late} late, ${a.missed} missed", Modifier.padding(top = 18.dp).fillMaxWidth().aspectRatio(1f).padding(horizontal = 12.dp), a.bat.size to a.bat.firstOrNull()?.sessionId) {
        if (a.timed.isEmpty()) { Text("${a.bat.size}", style = Type.num(112), color = p.tx); Text("balls faced", style = Type.wide(22), color = p.tx); Text("The sensor ran too slowly to judge timing.", style = Type.text(14), color = p.mu, textAlign = TextAlign.Center, modifier = Modifier.width(190.dp).padding(top = 6.dp)) }
        else { Row(verticalAlignment = Alignment.Bottom) { Text("${(a.onTime * reveal(a.onTime, 900)).let { Math.round(it) }}", style = Type.num(118), color = p.tx); Text(" of ${a.timed.size}", style = Type.num(34), color = p.mu, modifier = Modifier.padding(bottom = 13.dp)) }
            Text("on time", style = Type.wide(26), color = if (p.dark) p.good else p.tx) }
    }
    if (a.timed.isNotEmpty()) Row(Modifier.padding(top = 16.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(Timing.EARLY to a.early, Timing.ON_TIME to a.onTime, Timing.LATE to a.late, Timing.MISS to a.missed).forEach { (t, n) ->
            Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(p.sf).clickable(enabled = n > 0, role = Role.Button) { onOpen(of(t)) }.padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("$n", style = Type.num(30), color = p.tx)
                Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(if (t == Timing.MISS) 10.dp else 8.dp, if (t == Timing.MISS) 3.dp else 8.dp).clip(CircleShape).background(p.of(t))); Text(" " + Analytics.verdict(t), style = Type.strong(13), color = p.mu2, maxLines = 1) }
            }
        }
    }
    if (a.noTiming > 0 && a.timed.isNotEmpty()) Text("${a.noTiming} more ${if (a.noTiming == 1) "ball" else "balls"} without a clear timing reading, so not judged.", style = Type.text(14), color = p.mu, modifier = Modifier.padding(top = 8.dp))

    FocusCard(a, Kind.BAT, onOpen)
    if (a.toCheck.isNotEmpty()) CheckCard(a.toCheck, onFix, onRemove)

    if (a.shots.isNotEmpty()) Section("Timing by shot", "Each dot is one ball. Tap a shot to see its balls.") {
        a.shots.forEachIndexed { i, r ->
            if (i > 0) Line()
            Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { onOpen(BallPick(Kind.BAT, Analytics.label(r.shot), r.balls.map { it.id }.toSet())) }.padding(vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) { Text(Analytics.label(r.shot), style = Type.strong(16), color = p.tx, modifier = Modifier.weight(1f))
                    Text(if (r.timed.isEmpty()) "${r.n} played" else "${r.onTime} of ${r.timed.size} on time", style = Type.strong(14), color = p.mu2) }
                Spacer(Modifier.height(8.dp)); TimingStrip(r.balls, key = r.shot to r.n)
            }
        }
        TimingAxis()
    }
    // the widest gaps first: that's where there's something to see
    val ctx = LocalContext.current; val pairs = remember(a) { a.shots.mapNotNull { r -> Compare.pair(r.balls.filter { Swings.has(ctx, it) })?.let { r.shot to it } }.sortedByDescending { abs(it.second.second.peakVsImpactMs - it.second.first.peakVsImpactMs) }.take(3) }
    if (pairs.isNotEmpty()) Section("Your best next to your worst", "Both swings together in 3D, moving the way your wrist really moved") {
        pairs.forEachIndexed { i, (s, bw) -> val (b, w) = bw; if (i > 0) Line()
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { onOpen(BallPick(Kind.BAT, Analytics.label(s), a.bat.filter { it.shot == s }.map { it.id }.toSet(), w.id, Against.BEST)) }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(Analytics.label(s), style = Type.strong(16), color = p.tx); Text("Ball ${a.bat.indexOf(b) + 1} and ball ${a.bat.indexOf(w) + 1}, %.0f ms apart".format(abs(w.peakVsImpactMs - b.peakVsImpactMs)), style = Type.text(14), color = p.mu) }
                Text("See in 3D", style = Type.strong(14), color = p.tx, modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(p.sf).padding(horizontal = 14.dp, vertical = 10.dp)) } }
    }
    if (a.shots.any { it.shot != BallEvent.Shot.DEFENCE }) Section("What you played", "The kind of shot, drawn for a ${if (a.lefty) "left" else "right"}-hander. A watch can't see where the ball went.") {
        ShotFan(a.shots.associate { it.shot to it.n }, a.lefty, Modifier.fillMaxWidth().aspectRatio(1.12f).padding(horizontal = 8.dp))
        a.shots.chunked(2).forEach { row -> Row(Modifier.padding(top = 10.dp)) { row.forEach { r -> Row(Modifier.weight(1f)) { Text("${r.n}", style = Type.num(18), color = p.tx, modifier = Modifier.width(30.dp)); Text(Analytics.label(r.shot), style = Type.text(15), color = p.mu2) } } } }
    }
    val sp = a.bat.filter { it.shot != BallEvent.Shot.DEFENCE }
    if (sp.size >= 3) Section("Bat speed", "Estimated from how fast your wrist turns. Compare your own balls, not other people's.") {
        var sel by remember(sp.size, sp.first().id) { mutableIntStateOf(sp.indexOf(a.bestBat)) }; val e = sp[sel.coerceIn(sp.indices)]
        Row { Fact("average", "%.0f".format(a.avgBatKmh), "km/h", modifier = Modifier.weight(1f)); Fact(if (e == a.bestBat) "fastest, ${Analytics.label(e.shot).lowercase()}" else "${Analytics.label(e.shot)}, ball ${a.bat.indexOf(e) + 1}", "%.0f".format(e.batSpeedKmh), "km/h", modifier = Modifier.weight(1.3f)) }
        BallDots(sp.map { it.batSpeedKmh.toFloat() }, sel, { sel = it }, if (p.dark) p.willow else p.act, "Bat speed for ${sp.size} balls, average ${a.avgBatKmh.toInt()}", Modifier.padding(top = 12.dp).fillMaxWidth().height(130.dp))
        Text("Tap a dot to read it. The dashed line is your average.", style = Type.text(13), color = p.mu, modifier = Modifier.padding(top = 6.dp))
    }
    if (runs.isNotEmpty()) Running(runs)
    MoreInsights(a, Kind.BAT, onOpen)
}

fun metres(m: Double) = if (m >= 1000) "%.2f".format(m / 1000) to "km" else "%.0f".format(m) to "m"

/** running between the wickets */
@Composable
private fun Running(runs: List<Run>) {
    val p = LocalPal.current; val n = runs.sumOf { it.runs() }; val gps = runs.count { it.gps }; val (d, u) = metres(runs.sumOf { it.distanceM }); val secs = runs.sumOf { it.durationMs } / 1000.0
    Section("Running", if (gps == runs.size) "Speed from the watch's GPS" else if (gps == 0) "Worked out from your steps, so an estimate" else "Speed from GPS for $gps of ${runs.size}, from your steps for the rest") {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Fact("total distance", d, u, true, Modifier.weight(1f)); Fact("top speed", "%.0f".format(runs.maxOf { it.topKmh }), "km/h", gps < runs.size, Modifier.weight(1f)); Fact("average speed", "%.0f".format(runs.sumOf { it.distanceM } / secs * 3.6), "km/h", gps < runs.size, Modifier.weight(1f)) }
        Text((if (n > 0) "$n ${if (n == 1) "run" else "runs"} after your shots, " else "") + "${runs.size} ${if (runs.size == 1) "sprint" else "sprints"}, %.0f seconds of running.".format(secs), style = Type.text(15), color = p.mu2, modifier = Modifier.padding(top = 10.dp))
        if (runs.size >= 3) { var sel by remember(runs.size, runs.first().id) { mutableIntStateOf(runs.indices.maxBy { runs[it].topKmh }) }; val r = runs[sel.coerceIn(runs.indices)]
            BallDots(runs.map { it.topKmh.toFloat() }, sel, { sel = it }, if (p.dark) p.willow else p.act, "Top speed of ${runs.size} runs", Modifier.padding(top = 12.dp).fillMaxWidth().height(110.dp))
            Text((if (r.runs() > 0) "Ran ${r.runs()}" else "Sprint ${runs.indexOf(r) + 1}") + ": %.0f m in %.1f s, top %.0f km/h".format(r.distanceM, r.durationMs / 1000.0, r.topKmh), style = Type.text(14), color = p.mu, modifier = Modifier.padding(top = 6.dp)) }
    }
}

/** only there when ball video is switched on */
@Composable
private fun FilmCard(onFilm: () -> Unit) { val p = LocalPal.current
    Panel(Modifier.padding(top = 20.dp)) { Text("Film your balls", style = Type.wide(20), color = p.tx); Text("Stand this phone on something steady. Every ball the watch counts becomes a short slow-motion clip.", style = Type.text(15), color = p.mu2, modifier = Modifier.padding(top = 4.dp)); Btn("Open the camera", Modifier.padding(top = 12.dp).fillMaxWidth(), onClick = onFilm) } }

private fun kindOf(a: Analytics, i: Insight) = if (i.balls.any { id -> a.bowl.any { it.id == id } }) Kind.BOWL else Kind.BAT

/** one thing to work on, why, how, and the proof. Willow when there's work to do. */
@Composable
private fun FocusCard(a: Analytics, kind: Kind, onOpen: (BallPick) -> Unit) {
    val p = LocalPal.current; val f = a.insights.firstOrNull { kindOf(a, it) == kind }
    if (f == null) {
        val n = if (kind == Kind.BAT) a.timed.size else a.bowl.size; Panel(Modifier.padding(top = 20.dp)) {
            Text(if (n < 12) "Keep going" else if (kind == Kind.BAT) "No clear pattern" else "A normal spell", style = Type.wide(22), color = p.tx)
            Text(if (n < 12) "${12 - n} more ${if (12 - n == 1) "ball" else "balls"} and I can start looking for patterns. I won't guess from too few." else if (kind == Kind.BAT) "Your early and late balls are spread out, with no single habit behind them. Nothing here is worth changing on today's evidence." else "Nothing in your arm speed or lengths stands out from normal ups and downs.", style = Type.text(15), color = p.mu2, modifier = Modifier.padding(top = 6.dp))
        }; return
    }
    val balls = a.all.filter { it.id in f.balls }; val shot = a.shots.firstOrNull { it.balls.any { b -> b.id in f.balls } && f.tone != Insight.Tone.CARE && f.title.contains(Analytics.label(it.shot), true) }
    Panel(Modifier.padding(top = 20.dp), if (f.tone == Insight.Tone.CARE) p.leather else p.willow) {
        val ink = if (f.tone == Insight.Tone.CARE) p.onLeather else p.ink
        Text(if (f.tone == Insight.Tone.GOOD) "Your strength" else if (f.tone == Insight.Tone.CARE) "Look after yourself" else "Work on this", style = Type.strong(14), color = ink.copy(alpha = .75f))
        Text(f.title, style = Type.wide(28), color = ink, modifier = Modifier.padding(top = 2.dp))
        Text(f.why, style = Type.text(16), color = ink, modifier = Modifier.padding(top = 8.dp))
        if (shot != null) { Spacer(Modifier.height(14.dp)); TimingStrip(shot.balls, ink = ink, key = f.title); Spacer(Modifier.height(4.dp)); TimingAxis(ink.copy(alpha = .75f)) }
        Text(f.drill, style = Type.strong(16), color = ink, modifier = Modifier.padding(top = 12.dp))
        Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Based on: ${f.evidence}", style = Type.text(14), color = ink.copy(alpha = .8f), modifier = Modifier.weight(1f).padding(end = 10.dp))
            Btn("See ${balls.size} balls", bg = ink, fg = if (f.tone == Insight.Tone.CARE) p.leather else p.willow) { onOpen(BallPick(kind, f.title, f.balls.toSet())) }
        }
    }
}
@Composable
private fun MoreInsights(a: Analytics, kind: Kind, onOpen: (BallPick) -> Unit) {
    val p = LocalPal.current; val rest = a.insights.filter { kindOf(a, it) == kind }.drop(1); if (rest.isEmpty()) return
    Section("Also worth knowing") { rest.forEachIndexed { i, f -> if (i > 0) Line(); Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { onOpen(BallPick(kind, f.title, f.balls.toSet())) }.padding(vertical = 12.dp)) {
        Text(f.title, style = Type.strong(17), color = p.tx); Text("${f.why} ${f.drill}", style = Type.text(15), color = p.mu2, modifier = Modifier.padding(top = 2.dp)); Text("Based on: ${f.evidence}", style = Type.text(14), color = p.mu, modifier = Modifier.padding(top = 4.dp)) } } }
}

/** the watch wasn't sure: one tap settles it, and it learns */
@Composable
private fun CheckCard(list: List<BallEvent>, onFix: (BallEvent, BallEvent.Shot) -> Unit, onRemove: (BallEvent) -> Unit) {
    val p = LocalPal.current
    Panel(Modifier.padding(top = 12.dp)) {
        AnimatedContent(list.first(), label = "check", contentKey = { it.id }) { e -> Column {
            Text("${list.size} ${if (list.size == 1) "ball" else "balls"} to check", style = Type.strong(14), color = p.mu)
            Text("Was this a ${Analytics.label(e.shot).lowercase()}?", style = Type.wide(22), color = p.tx, modifier = Modifier.padding(top = 2.dp))
            Text(java.text.SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(e.timeMs)) + ", " + Analytics.verdict(e.timing()).lowercase() + ". It looked close to another shot, so I'm asking.", style = Type.text(15), color = p.mu2, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))
            Btn("Yes, ${Analytics.label(e.shot).lowercase()}", Modifier.fillMaxWidth()) { e.shot?.let { onFix(e, it) } }
            BallEvent.Shot.entries.filter { it != e.shot }.map { Analytics.label(it) to { onFix(e, it) } }.plus("Not a ball" to { onRemove(e) }).chunked(2).forEach { row -> Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { row.forEach { (l, f) -> Btn(l, Modifier.weight(1f), p.sf2, if (l == "Not a ball") p.late else p.tx) { f() } } } }
        } }
    }
}

@Composable
private fun Bowling(a: Analytics, onOpen: (BallPick) -> Unit) {
    val p = LocalPal.current; val n = a.bowl.size
    Ground(a.bowl.map { if (p.dark) Color(0xFFDD4A36) else p.leather }, a.bowl.map { false }, "$n balls bowled", Modifier.padding(top = 18.dp).fillMaxWidth().aspectRatio(1f).padding(horizontal = 12.dp), n to a.bowl.firstOrNull()?.sessionId) {
        Text(overs(n), style = Type.num(118), color = p.tx); Text("overs bowled", style = Type.wide(22), color = p.tx)
        Text("$n balls", style = Type.text(15), color = p.mu, modifier = Modifier.padding(top = 2.dp))
    }
    Row(Modifier.padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (!a.front) { Fact("average pace", "%.0f".format(a.avgPace), "km/h", true, Modifier.weight(1f)); Fact("fastest", "%.0f".format(a.topPace), "km/h", true, Modifier.weight(1f)) }
        else { if (a.runUps.isNotEmpty()) Fact("run-up steps", "%.0f".format(a.avgRunUp), "a minute", modifier = Modifier.weight(1f)); if (a.compared.isNotEmpty()) Fact("at your usual arm speed", "${a.steady} of ${a.compared.size}", modifier = Modifier.weight(1f)) }
    }
    if (a.front) Text("The watch is on your front arm, so it can't measure pace. Balls, run-up and rhythm are real.", style = Type.text(14), color = p.mu, modifier = Modifier.padding(top = 10.dp))
    FocusCard(a, Kind.BOWL, onOpen)
    if (a.compared.size >= 3) Section("Rhythm", "Arm speed against your own usual ball. Close to the line means repeatable.") {
        val v = a.compared; var sel by remember(v.size) { mutableIntStateOf(v.lastIndex) }; val e = v[sel.coerceIn(v.indices)]; val lim = maxOf(10f, v.maxOf { abs(it.usualPct) }.toFloat())
        Row { Fact("ball ${a.bowl.indexOf(e) + 1}", "%+.0f".format(e.usualPct).replace("-0", "0").replace("+0", "0"), "%", modifier = Modifier.weight(1f)); Fact("within 5% of usual", "${a.steady} of ${v.size}", modifier = Modifier.weight(1.3f)) }
        BallDots(v.map { it.usualPct.toFloat() }, sel, { sel = it }, if (p.dark) Color(0xFFDD4A36) else p.leather, "${a.steady} of ${v.size} balls within 5 percent of your usual arm speed", Modifier.padding(top = 12.dp).fillMaxWidth().height(130.dp), -lim, lim, 0f)
        Row(Modifier.fillMaxWidth()) { Text("First ball", style = Type.text(13), color = p.mu, modifier = Modifier.weight(1f)); Text("Last ball", style = Type.text(13), color = p.mu) }
    }
    Section("Where they landed", if (a.taggedBalls == 0) "Tap the pitch on your watch after a ball and it shows up here." else if (a.taggedBalls < n) "${a.taggedBalls} of $n balls, as you marked them" else "As you marked them on the watch") { if (a.taggedBalls > 0) PitchMap(a.lengths, Modifier.fillMaxWidth().height(290.dp).padding(horizontal = 24.dp)) }
    Btn("See every ball", Modifier.padding(top = 20.dp).fillMaxWidth(), p.sf, p.tx) { onOpen(BallPick(Kind.BOWL)) }
    MoreInsights(a, Kind.BOWL, onOpen)
}

@Composable
private fun Empty(live: Boolean, onSample: () -> Unit, onFilm: (() -> Unit)?, onWatch: (String?) -> Unit) {
    val p = LocalPal.current
    Title("Cricket Coach", if (live) "You're live" else "Ready to play?") { if (live) LiveStop { onWatch(null) } }
    if (live) { Ground(emptyList(), emptyList(), "Waiting for the first ball", Modifier.padding(top = 26.dp).fillMaxWidth().aspectRatio(1f).padding(horizontal = 12.dp), Unit) { Text("First ball", style = Type.wide(28), color = p.tx); Text("It shows up here the moment you play it.", style = Type.text(15), color = p.mu, textAlign = TextAlign.Center, modifier = Modifier.width(200.dp).padding(top = 6.dp)) }; if (onFilm != null) FilmCard(onFilm); return }
    Text("Tap to start on your watch.", style = Type.text(16), color = p.mu2, modifier = Modifier.padding(top = 4.dp))
    StartBall(true, { onWatch("BAT") }, { onWatch("BOWL") }, Modifier.padding(top = 26.dp).fillMaxWidth().aspectRatio(1f).padding(horizontal = 14.dp))
    if (onFilm != null) FilmCard(onFilm)
    Section("First time?") {
        listOf("On the watch, tap the three dots, then Teach my shots. Five of each, two minutes.", "Stand still in your stance until the watch says Set. Then every swing counts.", "Answer the few balls it isn't sure about. It learns from each one.").forEachIndexed { i, t -> Row(Modifier.padding(vertical = 7.dp)) { Text("${i + 1}", style = Type.num(24), color = if (p.dark) p.willow else p.act, modifier = Modifier.width(32.dp)); Text(t, style = Type.text(16), color = p.mu2) } }
        Btn("Look around with a sample", Modifier.padding(top = 12.dp).fillMaxWidth(), p.sf, p.tx, onSample)
    }
}
