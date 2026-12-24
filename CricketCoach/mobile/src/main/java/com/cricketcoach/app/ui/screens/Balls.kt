package com.cricketcoach.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.cricketcoach.app.analytics.Analytics
import com.cricketcoach.app.ui.components.*
import com.cricketcoach.app.ui.theme.LocalPal
import com.cricketcoach.app.ui.theme.Type
import com.cricketcoach.app.analytics.Against
import com.cricketcoach.app.analytics.Compare
import com.cricketcoach.app.data.Swings
import com.cricketcoach.app.video.ClipStore
import com.cricketcoach.app.video.Film
import com.cricketcoach.core.BallEvent
import com.cricketcoach.core.Run
import androidx.compose.ui.platform.LocalContext
import com.cricketcoach.core.BallEvent.Kind
import com.cricketcoach.core.BallEvent.Timing
import java.util.Locale
import kotlin.math.abs

/** one ball, opened from the list: watch it in 3D, read what was measured, put it right */
@Composable
fun BallsScreen(balls: List<BallEvent>, pick: BallPick?, lefty: Boolean, leftArm: Boolean, topHand: Boolean, day: String, runs: List<Run>, video: Boolean, back: String, onBack: () -> Unit, onFix: (BallEvent, BallEvent.Shot) -> Unit, onRemove: (BallEvent, Boolean) -> Unit) {
    val p = LocalPal.current
    val any = balls.filter { !it.removed }
    var kind by remember(pick) { mutableStateOf(pick?.kind ?: if (any.none { it.kind == Kind.BAT } && any.isNotEmpty()) Kind.BOWL else Kind.BAT) }
    var filter by remember(pick) { mutableStateOf<Pair<String, Set<String>>?>(pick?.title?.let { it to (pick.ids ?: emptySet()) }) }
    var undo by remember { mutableStateOf<BallEvent?>(null) }
    val bat = kind == Kind.BAT; val all = any.filter { it.kind == kind }; val list = filter?.let { f -> all.filter { it.id in f.second } } ?: all
    Row(Modifier.padding(bottom = 6.dp).heightIn(min = 44.dp).clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClick = onBack).padding(end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(20.dp)) { val s = size.width; val w = 2.4.dp.toPx(); drawLine(p.tx, Offset(s * .62f, s * .2f), Offset(s * .3f, s * .5f), w, StrokeCap.Round); drawLine(p.tx, Offset(s * .3f, s * .5f), Offset(s * .62f, s * .8f), w, StrokeCap.Round) }
        Text(back, style = Type.strong(16), color = p.tx, modifier = Modifier.padding(start = 6.dp)) }
    Title(day + ", ${all.size} " + if (bat) "faced" else "bowled", filter?.first ?: "Ball by ball")
    if (any.any { it.kind == Kind.BAT } && any.any { it.kind == Kind.BOWL }) Choice(listOf("Batting", "Bowling"), if (bat) 0 else 1, Modifier.padding(top = 14.dp)) { kind = if (it == 0) Kind.BAT else Kind.BOWL; filter = null }
    if (bat && all.isNotEmpty()) Row(Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Pick("All ${all.size}", filter == null) { filter = null }
        val own = Timing.entries.map { Analytics.verdict(it) }
        filter?.let { f -> if (f.first !in own) Pick(f.first, true) { filter = null } }
        listOf(Timing.EARLY, Timing.ON_TIME, Timing.LATE, Timing.MISS).forEach { t -> val ids = all.filter { it.timing() == t }.map { it.id }.toSet(); if (ids.isNotEmpty()) Pick("${Analytics.verdict(t)} ${ids.size}", filter?.first == Analytics.verdict(t), dot = p.of(t)) { filter = Analytics.verdict(t) to ids } }
    }
    undo?.let { u -> Row(Modifier.padding(top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.sf2).padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Removed. It won't count anywhere.", style = Type.text(15), color = p.tx, modifier = Modifier.weight(1f)); Text("Undo", style = Type.strong(15), color = p.tx, modifier = Modifier.clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button) { onRemove(u, false); undo = null }.padding(16.dp)) } }
    if (list.isEmpty()) { Text(if (all.isEmpty()) "No balls here any more." else "No balls left here.", style = Type.text(16), color = p.mu, modifier = Modifier.padding(top = 24.dp)); return }

    // follows the newest ball until you pick one, then stays on yours while new balls arrive
    var picked by remember(pick, kind, filter) { mutableStateOf(pick?.ball) }
    val idx = list.indexOfFirst { it.id == picked }.takeIf { it >= 0 } ?: list.lastIndex; val e = list[idx]; val no = all.indexOf(e) + 1
    val state = rememberLazyListState((idx - 2).coerceAtLeast(0)); LaunchedEffect(idx, list.size) { if (state.layoutInfo.visibleItemsInfo.none { it.index == idx }) state.animateScrollToItem((idx - 2).coerceAtLeast(0)) }
    LazyRow(state = state, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 12.dp)) {
        itemsIndexed(list, key = { _, b -> b.id }) { i, b -> val on = i == idx; val c = if (bat) p.of(b.timing()) else if (p.dark) Color(0xFFDD4A36) else p.leather; val n = all.indexOf(b) + 1
            Column(Modifier.size(50.dp, 56.dp).clip(RoundedCornerShape(14.dp)).background(if (on) p.act else p.sf).clickable(role = Role.Button) { picked = b.id }.semantics { contentDescription = "Ball ${ballNo(kind, n)}" + if (bat) ", ${Analytics.verdict(b.timing())}" else "" }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                val s = ballNo(kind, n); Text(s, style = Type.num(if (s.length > 3) 18 else 21), color = if (on) p.on else p.tx); Spacer(Modifier.height(5.dp))
                Box(Modifier.size(20.dp, 5.dp).clip(CircleShape).then(if (b.timing() == Timing.MISS && bat) Modifier.border(1.5.dp, if (on) p.on else c, CircleShape) else Modifier.background(if (on && !bat) p.on else c)))
            } }
    }
    // film of this ball, when ball video is on and there is a clip
    val ctx = LocalContext.current; val changed by Film.changes.collectAsState(); val clip = remember(e.id, video, changed) { if (video) ClipStore.of(ctx).get(e.id) else null }
    var film by remember { mutableStateOf(true) }
    if (clip != null) Choice(listOf("Video", "3D replay"), if (film) 0 else 1, Modifier.padding(top = 12.dp)) { film = it == 0 }
    if (clip != null && film) key(clip.id) { ClipPlayer(clip, e, Modifier.padding(top = 12.dp)) }
    else {
        // another ball of the same shot can swing along, if both have a real swing
        var against by remember(pick, e.shot) { mutableStateOf(pick?.against) }; val same = remember(any, e.shot) { any.filter { it.kind == Kind.BAT && Swings.has(ctx, it) } }
        val found = remember(same, e) { if (bat && Swings.has(ctx, e)) Against.entries.associateWith { Compare.find(same, e, it) } else emptyMap() }; val other = against?.let { found[it] }
        val paths by produceState<Triple<String, String, String>?>(null, e, other) { value = Triple(e.id, Swings.path(ctx, e), other?.let { Swings.path(ctx, it) } ?: "") }
        val ready = paths?.takeIf { it.first == e.id }; var shown by remember(e.id) { mutableStateOf("") }; val shot = Analytics.label(e.shot).lowercase()
        val cfg = remember(e, no, p.dark, lefty, leftArm, topHand, ready) { if (bat && ready == null) null else replayConfig(e, no, !p.dark, if (bat) lefty else leftArm, topHand, ready?.second ?: "", other?.takeIf { ready?.third?.isNotEmpty() == true }?.let { Other(it, ready!!.third, if (against == Against.BEST) "Your best $shot" else "Your worst $shot") }) }
        Box(Modifier.padding(top = 12.dp).fillMaxWidth().height(580.dp)) { Replay3D(cfg, p.bg, Modifier.fillMaxSize()) { shown = it } }
        Text(if (!bat) "The replay shows your arm and the length you marked. The ball's path is drawn for illustration." else if (ready == null) "" else if (ready.second.isEmpty() || shown.startsWith("typical")) "This ball has no usable swing reading, so the replay shows a typical $shot. The ball's path is drawn for illustration."
            else "The bat follows your own swing: the angle and timing of your forearm, as the watch felt them. Body, wrists and the ball's path are drawn to fit.", style = Type.text(13), color = p.mu, modifier = Modifier.padding(top = 8.dp))
        if (found.values.any { it != null }) { Row(Modifier.padding(top = 12.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Pick("Only this ball", other == null) { against = null }; Against.entries.forEach { a -> if (found[a] != null) Pick(a.label, other != null && against == a, dot = p.of(found[a]!!.timing())) { against = a } } }
            if (other != null) SideBySide(e, no, other, all.indexOfFirst { it.id == other.id } + 1, if (against == Against.BEST) "Your best" else "Your worst") }
    }
    if (bat) BatBall(e, no, runs.filter { it.ballId == e.id }) else BowlBall(e, no)
    PutRight(e, bat, onFix) { undo = e; onRemove(e, true) }
}

@Composable
private fun SideBySide(a: BallEvent, na: Int, b: BallEvent, nb: Int, name: String) {
    val p = LocalPal.current
    Panel(Modifier.padding(top = 12.dp)) {
        Text(Compare.words(a, b), style = Type.strong(16), color = p.tx)
        Row(Modifier.padding(top = 12.dp, bottom = 4.dp)) { Spacer(Modifier.weight(1.1f)); listOf("Ball $na", "$name, ball $nb").forEach { Text(it, style = Type.text(13), color = p.mu, modifier = Modifier.weight(1f)) } }
        fun ms(e: BallEvent) = when (e.timing()) { Timing.ON_TIME -> "On time"; Timing.EARLY, Timing.LATE -> "%.0f ms %s".format(abs(e.peakVsImpactMs), if (e.timing() == Timing.EARLY) "early" else "late"); else -> Analytics.verdict(e.timing()) }
        fun lift(e: BallEvent) = if (e.backliftDeg > 5) "%.0f°".format(e.backliftDeg) else "–"
        fun down(e: BallEvent) = if (e.downswingMs > 0) "%.2f s".format(e.downswingMs / 1000) else "–"
        listOf(Triple("Timing", ms(a), ms(b)), Triple("Downswing", down(a), down(b)), Triple("Wrist lift", lift(a), lift(b)), Triple("Bat speed, estimate", "%.0f km/h".format(a.batSpeedKmh), "%.0f km/h".format(b.batSpeedKmh))).forEach { (l, x, y) -> Line()
            Row(Modifier.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) { Text(l, style = Type.text(14), color = p.mu2, modifier = Modifier.weight(1.1f)); Text(x, style = Type.strong(15), color = p.tx, modifier = Modifier.weight(1f)); Text(y, style = Type.strong(15), color = p.tx, modifier = Modifier.weight(1f)) } }
    }
}

@Composable
private fun BatBall(e: BallEvent, no: Int, runs: List<Run>) {
    val p = LocalPal.current; val t = e.timing()
    Section(if (e.contact) "${Analytics.verdict(t)}${if (t == Timing.EARLY || t == Timing.LATE) " by %.0f ms".format(abs(e.peakVsImpactMs)) else ""}" else "Played and missed", "Ball $no, ${Analytics.label(e.shot).lowercase()}" + if (e.needsCheck()) ", not certain" else if (e.verified) ", confirmed by you" else "") {
        if (t == Timing.EARLY || t == Timing.LATE || t == Timing.ON_TIME) TimingBar(e)
        Text(timingWords(e), style = Type.text(16), color = p.mu2, modifier = Modifier.padding(top = 10.dp))
    }
    if (e.curveValues().size > 10) Section("Your swing", "Real readings from the watch: how fast your wrist turned") { SwingCurve(e, p.act, if (e.contact) "Bat on ball" else "Fastest point", Modifier.fillMaxWidth().height(170.dp)) }
    Row(Modifier.padding(top = 22.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Fact("bat speed", "%.0f".format(e.batSpeedKmh), "km/h", true, Modifier.weight(1f))
        if (e.downswingMs > 0) Fact("downswing", "%.2f".format(e.downswingMs / 1000), "s", modifier = Modifier.weight(1f))
        if (e.backliftDeg > 5) Fact("wrist lift", "%.0f°".format(e.backliftDeg), modifier = Modifier.weight(.9f))
    }
    if (runs.isNotEmpty()) { val m = runs.sumOf { it.distanceM }; val n = runs.sumOf { it.runs() }
        Section(if (n == 1) "Then you ran 1" else "Then you ran $n", if (runs.all { it.gps }) "Speed from the watch's GPS" else "Worked out from your steps, so an estimate") { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Fact("distance", "%.0f".format(m), "m", true, Modifier.weight(1f)); Fact("top speed", "%.0f".format(runs.maxOf { it.topKmh }), "km/h", runs.any { !it.gps }, Modifier.weight(1f)); Fact("time", "%.1f".format(runs.sumOf { it.durationMs } / 1000.0), "s", modifier = Modifier.weight(1f)) } } }
}
private fun timingWords(e: BallEvent) = when (e.timing()) {
    Timing.ON_TIME -> "Your bat was at its fastest as it met the ball. That's as good as it gets."
    Timing.EARLY -> "Your bat was already slowing down when the ball arrived. Wait a touch longer."
    Timing.LATE -> "Your bat was still speeding up when the ball arrived. Start a touch sooner."
    Timing.MISS -> "No contact, so there's no timing to judge."
    Timing.UNKNOWN -> "You hit it, but the sensor readings around impact weren't clean enough to judge timing. Better no answer than a wrong one."
}

@Composable
private fun BowlBall(e: BallEvent, no: Int) {
    val p = LocalPal.current; val red = if (p.dark) Color(0xFFDD4A36) else p.leather
    val name = "Ball " + ballNo(e.kind, no); Section(when { e.usualPct.isNaN() -> name; e.usualPct > 4 -> "Quicker than usual"; e.usualPct < -4 -> "Slower than usual"; else -> "Your usual ball" }, name + if (e.length != null) ", ${lengthLabel(e.length).lowercase()} length" else ", length not marked") {
        Text(if (e.usualPct.isNaN()) "The first four balls teach the app what your usual ball looks like." else "Arm speed %+.0f%% against your usual.".format(e.usualPct), style = Type.text(16), color = p.mu2)
    }
    if (e.curveValues().size > 10) Section("Your arm", "Real readings from the watch: how fast your ${if (e.frontArm) "front" else "bowling"} arm turned") { SwingCurve(e, red, if (e.frontArm) "Arm pulls down" else "Fastest point", Modifier.fillMaxWidth().height(170.dp)) }
    Row(Modifier.padding(top = 22.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!e.frontArm) { Fact("pace", "%.0f".format(e.paceKmh), "km/h", true, Modifier.weight(1f)); Fact("release height", "%.2f".format(e.releaseHeightM), "m", true, Modifier.weight(1f)) }
        if (e.runUpSpm > 0) Fact("run-up steps", "%.0f".format(e.runUpSpm), "a minute", modifier = Modifier.weight(1f))
    }
}

@Composable
private fun PutRight(e: BallEvent, bat: Boolean, onFix: (BallEvent, BallEvent.Shot) -> Unit, onRemove: () -> Unit) {
    val p = LocalPal.current; var open by remember(e.id) { mutableStateOf(e.needsCheck()) }
    Panel(Modifier.padding(top = 24.dp)) {
        Text(if (!bat) "Not a real ball?" else if (e.verified) "Thanks, that's saved" else if (e.needsCheck()) "Was this a ${Analytics.label(e.shot).lowercase()}?" else "Got it wrong?", style = Type.wide(20), color = p.tx)
        if (bat) Text(if (e.verified) "The watch learned from this one." else "Tell it once and the watch learns how you play that shot.", style = Type.text(15), color = p.mu, modifier = Modifier.padding(top = 2.dp))
        if (bat && open) {
            if (!e.verified) Btn("Yes, ${Analytics.label(e.shot).lowercase()}", Modifier.padding(top = 12.dp).fillMaxWidth()) { e.shot?.let { onFix(e, it) }; open = false }
            BallEvent.Shot.entries.filter { it != e.shot }.chunked(2).forEach { row -> Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { row.forEach { s -> Btn(Analytics.label(s), Modifier.weight(1f), p.sf2, p.tx) { onFix(e, s); open = false } }; if (row.size == 1) Spacer(Modifier.weight(1f)) } }
        }
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { if (bat && !open) Btn("Change the shot", Modifier.weight(1f), p.sf2, p.tx) { open = true }; Btn("Not a ball", Modifier.weight(1f), p.sf2, p.late) { onRemove() } }
    }
}

/** the ball that swings along in the replay */
class Other(val e: BallEvent, val path: String, val name: String)

/** JSON handed to the 3D page. [path] is the wrist's real movement, empty if there is none; [top] says it's the top hand's */
fun replayConfig(e: BallEvent, n: Int, light: Boolean, lefty: Boolean = false, top: Boolean = true, path: String = "", other: Other? = null): String {
    fun toneOf(t: Timing) = when (t) { Timing.EARLY -> "early"; Timing.ON_TIME -> "good"; Timing.LATE -> "late"; else -> "plain" }
    fun q(s: String) = "\"" + s.replace("\\", "").replace("\"", "'") + "\""
    fun f(fmt: String, vararg a: Any) = String.format(Locale.US, fmt, *a)
    val th = if (light) "light" else "dark"
    val tone = toneOf(e.timing())
    // the measured curve, for the strip above the timeline
    val v = e.curveValues(); val mx = v.maxOrNull()?.takeIf { it > 0 }; val curve = if (mx == null || v.size < 10) "null" else "{\"from\":${e.curveFromMs},\"step\":${e.curveStepMs},\"v\":[${v.joinToString(",") { f("%.2f", it / mx) }}]}"
    fun chip(l: String, v: String, u: String, tone: String = "plain") = "{\"l\":${q(l)},\"v\":${q(v)},\"u\":${q(u)},\"tone\":${q(tone)}}"
    return if (e.kind == Kind.BAT) {
        val item = when (e.shot) { BallEvent.Shot.COVER_DRIVE -> "cover"; BallEvent.Shot.PULL -> "pull"; BallEvent.Shot.FLICK -> "flick"; BallEvent.Shot.CUT -> "cut"; BallEvent.Shot.DEFENCE -> "defence"; else -> "straight" }
        // the replay is authored right-handed and mirrored, so a left-hander's field angle is flipped back here
        val dir = (if (lefty) -e.directionDeg else e.directionDeg).let { if (it.isNaN()) 0.0 else it }
        val verdict = Analytics.verdict(e.timing()); val by = if (tone == "early" || tone == "late") f(" by %.0f ms", abs(e.peakVsImpactMs)) else ""
        "{\"lefty\":$lefty,\"mode\":\"bat\",\"miss\":${!e.contact},\"dirDeg\":${f("%.1f", dir)},\"distM\":${f("%.1f", e.projectedDistanceM.takeIf { it.isFinite() } ?: 0.0)},\"item\":${q(item)},\"theme\":${q(th)},\"sub\":${q("Ball $n, ${Analytics.label(e.shot).lowercase()}")},\"shotName\":${q(Analytics.label(e.shot))}," +
            "\"batKmh\":${f("%.0f", e.batSpeedKmh)},\"pitch\":\"\",\"tone\":${q(tone)},\"contactText\":${if (e.contact) q(verdict + by) else "null"},\"outcome\":${q(if (e.contact) verdict + by else "Played and missed")},\"curve\":$curve,\"path\":${q(path)},\"top\":$top," + (other?.let { "\"other\":{\"path\":${q(it.path)},\"tone\":${q(toneOf(it.e.timing()))},\"name\":${q(it.name)}}," } ?: "") +
            "\"chips\":[${chip("Timing", if (e.contact) verdict else "Missed", "", tone)},${chip("Bat speed", f("%.0f", e.batSpeedKmh), "km/h est.")}]}"
    } else {
        val item = when (e.length) { BallEvent.Length.YORKER -> "yorker"; BallEvent.Length.FULL -> "full"; BallEvent.Length.SHORT -> "bouncer"; else -> "good" }
        val lname = when (e.length) { null -> "Length not marked"; BallEvent.Length.YORKER -> "Yorker"; else -> lengthLabel(e.length) + " length" }
        val steps = if (e.runUpSpm > 0) f("%.0f", e.runUpSpm) else null
        val usual = if (e.usualPct.isNaN()) null else f("%+.0f%%", e.usualPct)
        // the front arm measures rhythm, not pace: show only what was measured
        val chips = listOfNotNull(if (!e.frontArm) chip("Pace", f("%.0f", e.paceKmh), "km/h est.") else null, usual?.let { chip("Arm speed", it, "vs usual") }, steps?.let { chip("Run-up", it, "steps/min") })
        val key = if (!e.frontArm) f("%.0f km/h, estimate", e.paceKmh) else usual?.let { "Arm speed $it vs usual" } ?: ""
        "{\"lefty\":$lefty,\"mode\":\"bowl\",\"item\":${q(item)},\"theme\":${q(th)},\"sub\":${q("Ball ${ballNo(e.kind, n)}, ${lname.lowercase()}")},\"paceKmh\":${if (e.frontArm) 0 else e.paceKmh.toInt()},\"tone\":\"plain\",\"air\":${q(if (e.frontArm) "" else f("Release %.2f m, estimate", e.releaseHeightM))}," +
            "\"lengthName\":${q(lname)},\"runUp\":${q(steps?.let { "$it steps a minute" } ?: "")},\"arriveTitle\":${q(if (e.length == null) "Bowled" else lengthLabel(e.length))},\"outcome\":${q(key)},\"badge\":\"\",\"curve\":$curve,\"chips\":[${chips.joinToString(",")}]}"
    }
}
