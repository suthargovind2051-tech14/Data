package com.cricketcoach.app.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cricketcoach.app.ui.theme.LocalPal
import com.cricketcoach.app.ui.theme.Type
import com.cricketcoach.core.BallEvent
import com.cricketcoach.core.BallEvent.Shot
import com.cricketcoach.core.BallEvent.Timing
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** 0 -> 1 on first show (and whenever key changes): drives every entrance animation */
@Composable
fun reveal(key: Any? = Unit, ms: Int = 1000, delay: Int = 0): Float {
    val a = remember(key) { Animatable(0f) }
    LaunchedEffect(key) { a.animateTo(1f, tween(ms, delay, CubicBezierEasing(.2f, .8f, .2f, 1f))) }
    return a.value
}
private fun lerp(a: Float, b: Float, k: Float) = a + (b - a) * k

// ---- type and layout ----
@Composable
fun Title(over: String, title: String, trailing: @Composable RowScope.() -> Unit = {}) {
    val p = LocalPal.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(over, style = Type.text(14), color = p.mu, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(title, style = Type.wide(30), color = p.tx, modifier = Modifier.semantics { heading() }) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = trailing)
    }
}
/** a part of a page: space and one heading, no box around it */
@Composable
fun Section(title: String, note: String? = null, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPal.current
    Column(Modifier.fillMaxWidth().padding(top = 26.dp)) {
        Text(title, style = Type.wide(20), color = p.tx, modifier = Modifier.semantics { heading() }); if (note != null) Text(note, style = Type.text(14), color = p.mu, modifier = Modifier.padding(top = 2.dp))
        Spacer(Modifier.height(12.dp)); content()
    }
}
@Composable
fun Panel(modifier: Modifier = Modifier, bg: Color = LocalPal.current.sf, content: @Composable ColumnScope.() -> Unit) = Column(modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(bg).padding(18.dp), content = content)

@Composable
fun Btn(text: String, modifier: Modifier = Modifier, bg: Color = LocalPal.current.act, fg: Color = LocalPal.current.on, onClick: () -> Unit) =
    Box(modifier.heightIn(min = 50.dp).clip(RoundedCornerShape(16.dp)).background(bg).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp), contentAlignment = Alignment.Center) { Text(text, style = Type.strong(16), color = fg, textAlign = TextAlign.Center) }

@Composable
fun Pick(text: String, on: Boolean, modifier: Modifier = Modifier, dot: Color? = null, onClick: () -> Unit) {
    val p = LocalPal.current; val c by animateColorAsStateSafe(if (on) p.act else p.sf)
    Row(modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(14.dp)).background(c).clickable(role = Role.RadioButton, onClick = onClick).semantics { selected = on }.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        if (dot != null) { Box(Modifier.size(9.dp).clip(CircleShape).background(if (on) p.on else dot)); Spacer(Modifier.width(7.dp)) }
        Text(text, style = Type.strong(14), color = if (on) p.on else p.mu2, maxLines = 1)
    }
}
@Composable private fun animateColorAsStateSafe(c: Color) = androidx.compose.animation.animateColorAsState(c, tween(220), label = "c")

@Composable
fun Choice(options: List<String>, selected: Int, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) = Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { options.forEachIndexed { i, o -> Pick(o, i == selected, Modifier.weight(1f)) { onSelect(i) } } }

/** a number and what it is; [est] marks numbers worked out from others rather than measured */
@Composable
fun Fact(label: String, value: String, unit: String = "", est: Boolean = false, modifier: Modifier = Modifier) {
    val p = LocalPal.current
    Column(modifier) {
        Row(verticalAlignment = Alignment.Bottom) { Text(value, style = Type.num(38), color = p.tx, maxLines = 1); if (unit.isNotEmpty()) Text(" $unit", style = Type.strong(14), color = p.mu, modifier = Modifier.padding(bottom = 4.dp), maxLines = 1) }
        Text(label + if (est) ", estimate" else "", style = Type.text(14), color = p.mu)
    }
}
@Composable fun Line() = Box(Modifier.fillMaxWidth().height(1.dp).background(LocalPal.current.line))

// ---- the ball motif: willow above the seam, leather below ----
private fun seamAcross(path: Path, s: Size) { path.moveTo(0f, s.height * .60f); path.cubicTo(s.width * .3f, s.height * .36f, s.width * .7f, s.height * .64f, s.width, s.height * .40f) }
private fun seamDown(path: Path, s: Size) { path.moveTo(s.width * .56f, 0f); path.cubicTo(s.width * .42f, s.height * .35f, s.width * .58f, s.height * .65f, s.width * .44f, s.height) }
private fun DrawScope.stitches(seam: Path, k: Float, n: Int, w: Float, bg: Color, thread: Color) {
    drawPath(seam, bg, style = Stroke(w)); val m = PathMeasure().apply { setPath(seam, false) }
    for (i in 0 until n) { val f = (i + .5f) / n; if (f > k * 1.02f) break; val o = m.getPosition(m.length * f); val t = m.getTangent(m.length * f); val h = w * .31f; val lean = w * .11f
        drawLine(thread, Offset(o.x - t.y * h - t.x * lean, o.y + t.x * h - t.y * lean), Offset(o.x + t.y * h + t.x * lean, o.y - t.x * h + t.y * lean), w * .14f, StrokeCap.Round) }
}
/** start a session on the watch: tap the willow to bat, the leather to bowl */
@Composable
fun StartBall(round: Boolean, onBat: () -> Unit, onBowl: () -> Unit, modifier: Modifier = Modifier) {
    val p = LocalPal.current; val k = reveal(Unit, 1200)
    val a = remember(round) { GenericShape { s, _ -> if (round) { seamAcross(this, s); lineTo(s.width, 0f); lineTo(0f, 0f) } else { seamDown(this, s); lineTo(0f, s.height); lineTo(0f, 0f) }; close() } }
    val b = remember(round) { GenericShape { s, _ -> if (round) { seamAcross(this, s); lineTo(s.width, s.height); lineTo(0f, s.height) } else { seamDown(this, s); lineTo(s.width, s.height); lineTo(s.width, 0f) }; close() } }
    Box(modifier.clip(if (round) CircleShape else RoundedCornerShape(24.dp)).background(p.bg)) {
        Box(Modifier.fillMaxSize().clip(a).background(p.willow).clickable(role = Role.Button, onClickLabel = "Start batting on the watch", onClick = onBat))
        Box(Modifier.fillMaxSize().clip(b).background(p.leather).clickable(role = Role.Button, onClickLabel = "Start bowling on the watch", onClick = onBowl))
        Canvas(Modifier.fillMaxSize()) { stitches(Path().apply { if (round) seamAcross(this, size) else seamDown(this, size) }, k, if (round) 25 else 9, 17.dp.toPx(), p.bg, if (p.dark) p.willow else p.ink) }
        Text("Bat", style = Type.wide(if (round) 54 else 26), color = p.ink, modifier = if (round) Modifier.align(Alignment.TopCenter).padding(top = 48.dp) else Modifier.align(Alignment.CenterStart).padding(start = 40.dp))
        Text("Bowl", style = Type.wide(if (round) 54 else 26), color = p.onLeather, modifier = if (round) Modifier.align(Alignment.BottomCenter).padding(bottom = 48.dp) else Modifier.align(Alignment.CenterEnd).padding(end = 34.dp))
    }
}

// ---- charts ----
/** the ground seen from above. Every ball is one mark on the boundary, in the order it was played. */
@Composable
fun Ground(marks: List<Color>, hollow: List<Boolean>, desc: String, modifier: Modifier, key: Any?, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPal.current; val k = reveal(key, 1500)
    Box(modifier.semantics { contentDescription = desc }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2; val w = 15.dp.toPx(); val inner = r - w - 7.dp.toPx()
            clipPath(Path().apply { addOval(androidx.compose.ui.geometry.Rect(center, inner)) }) { val n = 11; val sw = inner * 2 / n; for (i in 0 until n) drawRect(if (i % 2 == 0) p.grass else p.grass2, Offset(center.x - inner + i * sw, center.y - inner), Size(sw + 1, inner * 2)) }
            val step = 360f / maxOf(marks.size, 1); val gap = if (marks.size > 90) 0f else minOf(2.6f, step * .22f); val rr = r - w / 2; val tl = Offset(center.x - rr, center.y - rr); val sz = Size(rr * 2, rr * 2)
            drawArc(p.tr, 0f, 360f, false, tl, sz, style = Stroke(w))
            marks.forEachIndexed { i, c -> val f = (k * (marks.size + 6) - i).div(6f).coerceIn(0f, 1f); if (f <= 0f) return@forEachIndexed; val a = -90 + i * step
                drawArc(p.bg, a, step, false, tl, sz, style = Stroke(w + 1)); val ww = if (hollow[i]) w * .34f else w * (.4f + .6f * f); drawArc(c.copy(alpha = c.alpha * f), a + gap / 2, step - gap, false, tl, sz, style = Stroke(ww)) }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, content = content)
    }
}

const val EDGE_MS = 60f
/** one dot per ball on the early / on time / late line: nothing averaged away */
@Composable
fun TimingStrip(balls: List<BallEvent>, modifier: Modifier = Modifier, ink: Color? = null, tolMs: Float = 15f, key: Any? = balls.size) {
    val p = LocalPal.current; val k = reveal(key, 900)
    Canvas(modifier.fillMaxWidth().height(34.dp)) {
        val mid = size.height / 2; val d = 9.dp.toPx(); fun x(ms: Float) = d / 2 + (size.width - d) * (.5f + .5f * (ms / EDGE_MS).coerceIn(-1f, 1f))
        drawRoundRect((ink ?: p.good).copy(alpha = if (ink != null) .14f else if (p.dark) .16f else .2f), Offset(x(-tolMs), 0f), Size(x(tolMs) - x(-tolMs), size.height), androidx.compose.ui.geometry.CornerRadius(6.dp.toPx()))
        drawLine(ink?.copy(alpha = .3f) ?: p.tr, Offset(0f, mid), Offset(size.width, mid), 1.5.dp.toPx())
        val placed = ArrayList<Offset>()
        for (b in balls.filter { !it.peakVsImpactMs.isNaN() && it.contact }.sortedBy { abs(it.peakVsImpactMs) }) {
            val px = x(b.peakVsImpactMs.toFloat()); var o = Offset(px, mid)
            for (j in 0..8) { val dy = (j + 1) / 2 * d * .78f * if (j % 2 == 0) 1 else -1; o = Offset(px, (mid + dy).coerceIn(d / 2, size.height - d / 2)); if (placed.none { (it - o).getDistance() < d * .8f }) break }
            placed += o; val at = Offset(lerp(x(0f), o.x, k), lerp(mid, o.y, k)); drawCircle(if (ink != null) Color.Transparent else p.bg, d / 2 + 1.dp.toPx(), at); drawCircle(ink ?: p.of(b.timing()), d / 2, at)
        }
    }
}
@Composable
fun TimingAxis(ink: Color? = null, tolMs: Float = 15f) { val p = LocalPal.current; val c = ink ?: p.mu
    Row(Modifier.fillMaxWidth()) { Text("Early", style = Type.text(13), color = c, modifier = Modifier.weight(1f)); Text("On time", style = Type.text(13), color = c, textAlign = TextAlign.Center, modifier = Modifier.weight(1f)); Text("Late", style = Type.text(13), color = c, textAlign = TextAlign.End, modifier = Modifier.weight(1f)) } }

/** which shots you played, on a field drawn for your hand. A wedge per shot type, longer = more often. It is the type of shot, not where the ball went. */
@Composable
fun ShotFan(counts: Map<Shot, Int>, lefty: Boolean, modifier: Modifier) {
    val p = LocalPal.current; val k = reveal(counts, 1000); val mx = counts.values.maxOrNull() ?: 1
    val at = listOf(Shot.STRAIGHT_DRIVE to 0f, Shot.COVER_DRIVE to 55f, Shot.CUT to 105f, Shot.FLICK to -55f, Shot.PULL to -105f)
    BoxWithConstraints(modifier) {
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = counts.entries.joinToString { "${com.cricketcoach.app.analytics.Analytics.label(it.key)} ${it.value}" } }) {
            val r = size.minDimension / 2; clipPath(Path().apply { addOval(androidx.compose.ui.geometry.Rect(center, r)) }) { val sw = r * 2 / 11; for (i in 0 until 11) drawRect(if (i % 2 == 0) p.grass else p.grass2, Offset(center.x - r + i * sw, center.y - r), Size(sw + 1, r * 2)) }
            drawCircle(p.rope, r - 1.dp.toPx(), center, style = Stroke(2.dp.toPx()))
            for ((s, d0) in at) { val n = counts[s] ?: 0; if (n == 0) continue; val d = if (lefty) -d0 else d0; val rr = r * (.34f + .56f * n / mx) * k; drawArc(p.willow.copy(alpha = .92f), d - 90 - 20, 40f, true, Offset(center.x - rr, center.y - rr), Size(rr * 2, rr * 2)) }
            drawRoundRect(if (p.dark) Color(0xFF9C8757) else Color(0xFFB79E62), Offset(center.x - 7.dp.toPx(), center.y - 26.dp.toPx()), Size(14.dp.toPx(), 52.dp.toPx()), androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()))
        }
        val r = minOf(maxWidth, maxHeight) / 2
        for ((s, d0) in at) { val n = counts[s] ?: 0; if (n == 0) continue; val a = Math.toRadians((if (lefty) -d0 else d0) - 90.0); val f = (.34f + .56f * n / mx) * .74f
            Column(Modifier.offset(maxWidth / 2 + r * (cos(a) * f).toFloat() - 40.dp, maxHeight / 2 + r * (sin(a) * f).toFloat() - 17.dp).width(80.dp), horizontalAlignment = Alignment.CenterHorizontally) { Text("$n", style = Type.num(24), color = p.ink); } }
    }
}

/** a value per ball in order, with the usual level; tap or drag to read one */
@Composable
fun BallDots(values: List<Float>, sel: Int, onSel: (Int) -> Unit, color: Color, desc: String, modifier: Modifier, lo: Float = values.min(), hi: Float = values.max(), base: Float = values.average().toFloat()) {
    val p = LocalPal.current; val k = reveal(values.size); val span = (hi - lo).coerceAtLeast(1e-3f); val n = values.size
    Canvas(modifier.semantics { contentDescription = desc }.pointerInput(n) { detectTapGestures { o -> onSel((o.x / size.width * n).toInt().coerceIn(0, n - 1)) } }) {
        val pad = 8.dp.toPx(); fun y(v: Float) = pad + (size.height - 2 * pad) * (1 - (v - lo) / span)
        fun x(i: Int) = size.width * (i + .5f) / n
        drawLine(p.mu.copy(alpha = .6f), Offset(0f, y(base)), Offset(size.width, y(base)), 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f)))
        if (sel in values.indices) drawLine(p.tx.copy(alpha = .35f), Offset(x(sel), 0f), Offset(x(sel), size.height), 1.dp.toPx())
        values.forEachIndexed { i, v -> val o = Offset(x(i), lerp(y(base), y(v), k)); drawLine(color.copy(alpha = .3f), Offset(o.x, y(base)), o, 2.dp.toPx()); drawCircle(if (i == sel) p.tx else color, (if (i == sel) 6.5f else 4.5f).dp.toPx(), o) }
    }
}

/** the measured speed of the wrist through one ball, with the moment of impact (or peak) marked */
@Composable
fun SwingCurve(e: BallEvent, color: Color, moment: String, modifier: Modifier) {
    val p = LocalPal.current; val v = remember(e.id, e.curve) { e.curveValues() }; if (v.size < 10) return; val k = reveal(e.id, 1100)
    BoxWithConstraints(modifier.semantics { contentDescription = "Measured wrist speed. $moment marked." }) {
        val zero = -e.curveFromMs / (e.curveStepMs * (v.size - 1f))
        Canvas(Modifier.fillMaxSize().padding(top = 22.dp)) {
            val mx = v.max().coerceAtLeast(1.0) * 1.08; fun pt(i: Int) = Offset(size.width * i / (v.size - 1), (size.height * (1 - v[i] / mx)).toFloat())
            val n = ((v.size - 1) * k).toInt().coerceAtLeast(1); val path = Path().apply { moveTo(pt(0).x, pt(0).y); for (i in 1..n) { val a = pt(i - 1); val b = pt(i); quadraticTo(a.x, a.y, (a.x + b.x) / 2, (a.y + b.y) / 2) }; lineTo(pt(n).x, pt(n).y) }
            drawPath(Path().apply { addPath(path); lineTo(pt(n).x, size.height); lineTo(0f, size.height); close() }, Brush.verticalGradient(listOf(color.copy(alpha = .30f), color.copy(alpha = .02f))))
            drawPath(path, color, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)); drawLine(p.line, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
            drawLine(p.tx, Offset(size.width * zero, 0f), Offset(size.width * zero, size.height), 1.5.dp.toPx())
        }
        Text(moment, style = Type.strong(13), color = p.tx, textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.offset(x = (maxWidth * zero - 50.dp).coerceIn(0.dp, maxWidth - 100.dp)).width(100.dp))
    }
}

/** where one ball landed on the timing line */
@Composable
fun TimingBar(e: BallEvent, modifier: Modifier = Modifier) {
    val p = LocalPal.current; val tol = e.timingTolMs().toFloat(); val t = e.timing(); val a = remember(e.id) { Animatable(-EDGE_MS) }
    LaunchedEffect(e.id) { a.animateTo(e.peakVsImpactMs.toFloat().coerceIn(-EDGE_MS, EDGE_MS), spring(.6f, 90f)) }
    Column(modifier) {
        Canvas(Modifier.fillMaxWidth().height(34.dp)) {
            val h = 12.dp.toPx(); val y = size.height - h; val g = 2.dp.toPx()
            fun x(ms: Float) = size.width * (.5f + .5f * ms / EDGE_MS)
            val cr = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx())
            fun zone(c: Color, l: Float, r: Float, on: Boolean) = drawRoundRect(c.copy(alpha = if (on) 1f else .3f), Offset(x(l) + g, y), Size(x(r) - x(l) - 2 * g, h), cr)
            zone(p.early, -EDGE_MS, -tol, t == Timing.EARLY); zone(p.good, -tol, tol, t == Timing.ON_TIME); zone(p.late, tol, EDGE_MS, t == Timing.LATE)
            val bx = x(a.value).coerceIn(8.dp.toPx(), size.width - 8.dp.toPx()); drawLine(p.tx, Offset(bx, y - 4.dp.toPx()), Offset(bx, size.height), 4.dp.toPx(), StrokeCap.Round); drawCircle(p.tx, 7.dp.toPx(), Offset(bx, y - 9.dp.toPx()))
        }
        Spacer(Modifier.height(6.dp)); TimingAxis()
    }
}

/** where the balls you marked landed: bowler at the bottom, stumps at the top, like the view from your mark */
@Composable
fun PitchMap(lengths: Map<BallEvent.Length, Int>, modifier: Modifier) {
    val p = LocalPal.current; val mx = lengths.values.maxOrNull()?.coerceAtLeast(1) ?: 1; val k = reveal(lengths)
    val rows = listOf(BallEvent.Length.YORKER, BallEvent.Length.FULL, BallEvent.Length.GOOD, BallEvent.Length.SHORT)
    Box(modifier) {
        Canvas(Modifier.fillMaxSize()) {
            val top = 26.dp.toPx(); val rh = (size.height - top) / 4
            fun half(y: Float) = size.width * (.26f + .22f * (y - top) / (size.height - top))
            val cx = size.width / 2
            rows.forEachIndexed { i, l -> val a = top + rh * i + 1.5.dp.toPx(); val b = top + rh * (i + 1) - 1.5.dp.toPx(); val share = (lengths[l] ?: 0).toFloat() / mx
                drawPath(Path().apply { moveTo(cx - half(a), a); lineTo(cx + half(a), a); lineTo(cx + half(b), b); lineTo(cx - half(b), b); close() }, androidx.compose.ui.graphics.lerp(p.sf2, p.willow, share * k)) }
            for (i in -1..1) drawLine(if (p.dark) p.willow else p.ink, Offset(cx + i * 8.dp.toPx(), 2.dp.toPx()), Offset(cx + i * 8.dp.toPx(), top - 3.dp.toPx()), 3.dp.toPx(), StrokeCap.Round)
        }
        Column(Modifier.fillMaxSize().padding(top = 26.dp)) { rows.forEach { l -> val n = lengths[l] ?: 0; val dark = n * 2 > mx
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) { Text("$n", style = Type.num(28), color = if (dark) p.ink else p.tx); Text("  " + lengthLabel(l), style = Type.strong(14), color = if (dark) p.ink else p.mu2) } } }
    }
}
fun lengthLabel(l: BallEvent.Length?) = when (l) { BallEvent.Length.YORKER -> "Yorker"; BallEvent.Length.FULL -> "Full"; BallEvent.Length.GOOD -> "Good"; BallEvent.Length.SHORT -> "Short"; null -> "Delivery" }
