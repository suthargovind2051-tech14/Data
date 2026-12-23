package com.cricketcoach.wear.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material.Text
import com.cricketcoach.core.BallEvent
import com.cricketcoach.core.BallEvent.Timing
import com.cricketcoach.wear.Live
import com.cricketcoach.wear.R
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Two looks, dark and light: black, white and greys, the same on both devices. Batting is plain ([willow]), bowling is ball red.
 * Timing always has the same three colours and the same three places: early left, on time middle, late right.
 */
data class Palette(val bg: Color, val sf: Color, val tx: Color, val mu: Color, val track: Color, val early: Color, val on: Color, val late: Color, val willow: Color, val leather: Color, val onWillow: Color, val onLeather: Color) {
    fun of(t: Timing) = when (t) { Timing.EARLY -> early; Timing.ON_TIME -> on; Timing.LATE -> late; Timing.MISS -> mu; Timing.UNKNOWN -> willow }
}
val DarkPalette = Palette(Color(0xFF000000), Color(0xFF1C1C20), Color(0xFFF5F5F7), Color(0xFFA8A8B0), Color(0xFF2E2E33), Color(0xFF4DA3FF), Color(0xFFFFD24A), Color(0xFFFF5D4D), Color(0xFFF5F5F7), Color(0xFFC4301F), Color(0xFF111113), Color(0xFFFFF4F0))
val LightPalette = Palette(Color(0xFFF3F3F5), Color(0xFFFFFFFF), Color(0xFF111113), Color(0xFF5A5A63), Color(0xFFD5D5DB), Color(0xFF1668D8), Color(0xFFC08A00), Color(0xFFC22F1D), Color(0xFF111113), Color(0xFFB3261E), Color(0xFFFFFFFF), Color(0xFFFFF4F0))

object F {
    val num = FontFamily(Font(R.font.archivo_num)); val wide = FontFamily(Font(R.font.archivo_wide))
    val body = FontFamily(Font(R.font.archivo_regular)); val semi = FontFamily(Font(R.font.archivo_semibold))
}

/** the screen's own unit: 1u is 1/225 of the face, so every watch size gets the same layout and big system text can't push things off the glass */
class U(private val k: Dp, private val d: androidx.compose.ui.unit.Density) {
    fun dp(v: Number): Dp = k * v.toFloat()
    fun sp(v: Number): TextUnit = with(d) { (k * v.toFloat()).toSp() }
}
@Composable
fun Face(p: Palette, modifier: Modifier = Modifier, content: @Composable BoxScope.(U) -> Unit) = BoxWithConstraints(modifier.fillMaxSize().background(p.bg), contentAlignment = Alignment.Center) {
    val d = LocalDensity.current; val side = if (maxWidth < maxHeight) maxWidth else maxHeight
    content(remember(side, d) { U(side / 225f, d) })
}
@Composable
fun T(text: String, color: Color, size: TextUnit, font: FontFamily = F.body, modifier: Modifier = Modifier, align: TextAlign = TextAlign.Center, lines: Int = 1) =
    Text(text, color = color, fontSize = size, fontFamily = font, textAlign = align, maxLines = lines, overflow = TextOverflow.Ellipsis, modifier = modifier, style = TextStyle(platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false)))

private fun DrawScope.at(deg: Float, r: Float): Offset { val a = Math.toRadians(deg.toDouble()); return Offset(center.x + (cos(a) * r).toFloat(), center.y + (sin(a) * r).toFloat()) }
private fun DrawScope.ring(c: Color, start: Float, sweep: Float, r: Float, w: Float, cap: StrokeCap = StrokeCap.Butt) =
    drawArc(c, start, sweep, false, Offset(center.x - r, center.y - r), Size(r * 2, r * 2), style = Stroke(w, cap = cap))

// ------------------------------------------------------------------ home: the watch is a cricket ball

private val halfTop = GenericShape { s, _ -> seam(this, s, 0f); lineTo(s.width, 0f); lineTo(0f, 0f); close() }
private val halfBottom = GenericShape { s, _ -> seam(this, s, 0f); lineTo(s.width, s.height); lineTo(0f, s.height); close() }
private fun seam(path: Path, s: Size, dy: Float) { path.moveTo(0f, s.height * .60f + dy); path.cubicTo(s.width * .3f, s.height * .36f + dy, s.width * .7f, s.height * .64f + dy, s.width, s.height * .40f + dy) }

@Composable
fun BallHome(p: Palette, clock: String, onBat: () -> Unit, onBowl: () -> Unit, onMore: () -> Unit, news: Boolean = false) = Face(p) { u ->
    val a = remember { Animatable(0f) }; LaunchedEffect(Unit) { a.animateTo(1f, tween(1100, easing = CubicBezierEasing(.2f, .8f, .2f, 1f))) }
    val k = a.value
    Box(Modifier.fillMaxSize().graphicsLayer { translationY = -(1 - k) * 40.dp.toPx() }.clip(halfTop).background(p.willow).clickable(role = Role.Button, onClickLabel = "Start batting", onClick = onBat))
    Box(Modifier.fillMaxSize().graphicsLayer { translationY = (1 - k) * 40.dp.toPx() }.clip(halfBottom).background(p.leather).clickable(role = Role.Button, onClickLabel = "Start bowling", onClick = onBowl))
    Canvas(Modifier.fillMaxSize()) {
        // grain on the willow, shine on the leather
        clipPath(Path().apply { seam(this, size, 0f); lineTo(size.width, 0f); lineTo(0f, 0f); close() }) { for (i in 0..7) { val x = size.width * (.08f + i * .125f); drawLine(p.onWillow.copy(alpha = .06f), Offset(x, 0f), Offset(x + size.width * .02f, size.height), 2.dp.toPx()) } }
        val gap = Path().apply { seam(this, size, 0f) }
        drawPath(gap, p.bg, style = Stroke(15.dp.toPx()))
        // six rows of stitching, sewn in from the left
        val m = PathMeasure().apply { setPath(gap, false) }; val n = 23
        for (i in 0 until n) { val f = (i + .5f) / n; if (f > k * 1.02f) break
            val o = m.getPosition(m.length * f); val t = m.getTangent(m.length * f); val nx = -t.y; val ny = t.x; val h = 4.6.dp.toPx(); val lean = 1.6.dp.toPx()
            drawLine(p.willow, Offset(o.x + nx * h - t.x * lean, o.y + ny * h - t.y * lean), Offset(o.x - nx * h + t.x * lean, o.y - ny * h + t.y * lean), 2.2.dp.toPx(), StrokeCap.Round) }
    }
    T(clock, p.onWillow, u.sp(14), F.semi, Modifier.align(Alignment.TopCenter).offset(y = u.dp(14)))
    T("Bat", p.onWillow, u.sp(46), F.wide, Modifier.align(Alignment.TopCenter).offset(y = u.dp(37)).graphicsLayer { alpha = k })
    T("Bowl", p.onLeather, u.sp(46), F.wide, Modifier.align(Alignment.BottomCenter).offset(y = u.dp(-34)).graphicsLayer { alpha = k })
    Box(Modifier.size(u.dp(50)).graphicsLayer { scaleX = k; scaleY = k }.clip(CircleShape).background(p.bg).clickable(role = Role.Button, onClick = onMore).semantics { contentDescription = if (news) "More, update ready" else "More" }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(u.dp(22))) { for (i in 0..2) drawCircle(p.tx, size.width * .1f, Offset(size.width * (.15f + .35f * i), size.height / 2)); if (news) drawCircle(p.on, size.width * .15f, Offset(size.width * .5f, size.height * .08f)) }
    }
}

// ------------------------------------------------------------------ batting

private const val SPAN = 64f // degrees either side of 12 o'clock
private const val EDGE = 60f // ms at the ends of the scale

/** the timing scale round the top of the glass. The bead sweeps in and settles where your swing peaked. */
@Composable
private fun TimingBezel(p: Palette, e: BallEvent?, set: Boolean, history: List<BallEvent>) {
    val t = e?.timing(); val known = t == Timing.EARLY || t == Timing.LATE || t == Timing.ON_TIME
    val target = if (known) (e!!.peakVsImpactMs.toFloat() / EDGE).coerceIn(-1f, 1f) * SPAN else 0f
    val bead = remember { Animatable(-SPAN) }; val land = remember { Animatable(0f) }
    LaunchedEffect(e?.id) { if (e != null) { bead.snapTo(-SPAN); land.snapTo(0f); if (known) bead.animateTo(target, spring(dampingRatio = .55f, stiffness = 70f)); land.animateTo(1f, tween(350)) } }
    val breathe by rememberInfiniteTransition(label = "wait").animateFloat(.25f, 1f, infiniteRepeatable(tween(1300, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "w")
    val glow by animateFloatAsState(if (set) 1f else 0f, tween(300), label = "set")
    Canvas(Modifier.fillMaxSize()) {
        val w = 9.dp.toPx(); val r = size.minDimension / 2 - w / 2 - 2.dp.toPx()
        val tol = ((e?.timingTolMs() ?: 15.0).toFloat() / EDGE * SPAN); val gap = 2.2f
        fun zone(c: Color, a: Float, b: Float, lit: Boolean) = ring(c.copy(alpha = if (lit) .30f + .70f * land.value else if (e == null) .22f + .2f * breathe * (1 - glow) + .58f * glow else .28f), -90 + a, b - a, r, w)
        zone(p.early, -SPAN, -tol - gap, t == Timing.EARLY); zone(p.on, -tol, tol, t == Timing.ON_TIME); zone(p.late, tol + gap, SPAN, t == Timing.LATE)
        // in your stance: a willow ring closes round the glass, so you know this swing will count
        if (glow > .01f) ring(p.willow.copy(alpha = glow), 90 - 106 * glow, 212f * glow, r + w / 2 - 1.5.dp.toPx(), 3.dp.toPx(), StrokeCap.Round)
        if (known) { val b = bead.value; drawLine(p.tx, at(-90 + b, r - w * 1.35f), at(-90 + b, r + w * .5f), 5.dp.toPx(), StrokeCap.Round); drawCircle(p.bg, 7.5.dp.toPx(), at(-90 + b, r - w * 1.55f)); drawCircle(p.tx, 5.5.dp.toPx(), at(-90 + b, r - w * 1.55f)) }
        // the last balls run round the bottom, newest on the right
        val last = history.takeLast(11); last.forEachIndexed { i, b -> val deg = 90f - (i - (last.size - 1) / 2f) * 8.6f; val c = p.of(b.timing()); val o = at(deg, size.minDimension / 2 - 13.dp.toPx())
            val s = if (i == last.lastIndex) land.value else 1f
            if (b.timing() == Timing.MISS) drawCircle(c, 3.6.dp.toPx() * s, o, style = Stroke(1.8.dp.toPx())) else drawCircle(c, 4.4.dp.toPx() * s, o) }
    }
}

@Composable
fun BattingLive(p: Palette, s: Live, clock: String, onTap: (BallEvent) -> Unit) = Face(p) { u ->
    val e = s.bat.lastOrNull()
    TimingBezel(p, e, s.set, s.bat)
    val none = remember { MutableInteractionSource() }
    Column(Modifier.fillMaxSize().then(if (e != null) Modifier.clickable(none, null, onClickLabel = "Fix this ball") { onTap(e) } else Modifier).padding(top = u.dp(35)), horizontalAlignment = Alignment.CenterHorizontally) {
        StatusLine(p, s, clock, u)
        if (e == null) {
            Spacer(Modifier.height(u.dp(27)))
            T(if (s.set) "Set" else "Ready", if (s.set) p.willow else p.tx, u.sp(46), F.wide)
            T(if (s.set) "Play your shot" else "Take your stance", p.mu, u.sp(16), modifier = Modifier.padding(top = u.dp(4)))
        } else {
            val t = e.timing(); val pop = remember(e.id) { Animatable(.7f) }; LaunchedEffect(e.id) { pop.animateTo(1f, spring(.5f, 300f)) }
            T(verdict(t), if (t == Timing.MISS) p.tx else p.of(t), u.sp(30), F.wide, Modifier.padding(top = u.dp(7)).graphicsLayer { scaleX = pop.value; scaleY = pop.value })
            Row(Modifier.padding(top = u.dp(2)), verticalAlignment = Alignment.Bottom) {
                T(counting(e.batSpeedKmh, e.id), p.tx, u.sp(68), F.num)
                Column(Modifier.padding(start = u.dp(4), bottom = u.dp(11))) { T("km/h", p.mu, u.sp(14), F.semi); T("est.", p.mu, u.sp(13)) }
            }
            T(shotName(e.shot) + if (e.needsCheck()) "?" else "", p.tx, u.sp(18), F.semi, Modifier.padding(top = u.dp(1)))
            if (e.needsCheck()) T("Tap to check", p.willow, u.sp(13), F.semi, Modifier.padding(top = u.dp(1)))
        }
    }
}

/** clock, or the one thing that would make the numbers wrong */
@Composable
private fun StatusLine(p: Palette, s: Live, clock: String, u: U) =
    if (s.slowSensor) T("Sensor slow, no timing", p.late, u.sp(13), F.semi)
    else if (s.onTheRun) T("Running", p.willow, u.sp(14), F.semi)
    else if (s.lastRun != null) T(s.lastRun!!.let { r -> (if (r.runs() > 0) "Ran ${r.runs()}" else "%.0f m run".format(r.distanceM)) + ", %.0f km/h".format(r.topKmh) }, p.willow, u.sp(14), F.semi) else T(clock, p.mu, u.sp(14), F.semi)

@Composable
private fun counting(v: Double, key: Any?): String { val a = remember(key) { Animatable(0f) }; LaunchedEffect(key) { a.animateTo(1f, tween(700, easing = FastOutSlowInEasing)) }; return "%.0f".format(v * (0.6 + 0.4 * a.value)) }

// ------------------------------------------------------------------ bowling

@Composable
fun BowlingLive(p: Palette, s: Live, clock: String, onTag: (BallEvent.Length?) -> Unit) = Face(p) { u ->
    val e = s.bowl.lastOrNull(); val n = s.bowled; val inOver = if (n == 0) 0 else (n - 1) % 6 + 1
    if (e != null && s.awaitingLengthTag) { PitchPicker(p, u, onTag); return@Face }
    val fill = remember(e?.id) { Animatable(0f) }; LaunchedEffect(e?.id) { fill.animateTo(1f, tween(600, easing = FastOutSlowInEasing)) }
    val breathe by rememberInfiniteTransition(label = "wait").animateFloat(.35f, 1f, infiniteRepeatable(tween(1300), RepeatMode.Reverse), label = "w")
    // the over is the bezel: six balls, six parts
    Canvas(Modifier.fillMaxSize()) {
        val w = 11.dp.toPx(); val r = size.minDimension / 2 - w / 2 - 2.dp.toPx(); val gap = 5f
        for (i in 0 until 6) { val a = -90f + i * 60 + gap / 2; ring(if (i == inOver % 6 && (inOver < 6 || i == 0) && inOver != 6) p.leather.copy(alpha = .45f * breathe) else p.track, a, 60 - gap, r, w)
            if (i < inOver) ring(p.leather, a, (60 - gap) * (if (i == inOver - 1) fill.value else 1f), r, w) }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        StatusLine(p, s, clock, u)
        if (e == null) { T("Ready", p.tx, u.sp(46), F.wide, Modifier.padding(top = u.dp(6))); T("Run in and bowl", p.mu, u.sp(16), modifier = Modifier.padding(top = u.dp(4), bottom = u.dp(14))) }
        else {
            if (e.frontArm) { T(overs(n), p.tx, u.sp(74), F.num); T("overs", p.mu, u.sp(14), F.semi) }
            else { Row(verticalAlignment = Alignment.Bottom) { T(counting(e.paceKmh, e.id), p.tx, u.sp(74), F.num); Column(Modifier.padding(start = u.dp(4), bottom = u.dp(12))) { T("km/h", p.mu, u.sp(14), F.semi); T("est.", p.mu, u.sp(13)) } }; T("${overs(n)} overs", p.mu, u.sp(14), F.semi) }
            T(usual(e, n), p.tx, u.sp(15), F.semi, Modifier.padding(top = u.dp(7)))
            if (e.runUpSpm > 0) T("Run-up %.0f/min".format(e.runUpSpm), p.mu, u.sp(14), modifier = Modifier.padding(top = u.dp(2)))
        }
    }
}

/** your arm speed against your own usual ball; says so while it is still learning what usual is */
fun usual(e: BallEvent, n: Int): String = when {
    e.fatigueDropPct > 0 -> "Tiring, take a rest"
    e.usualPct.isNaN() -> if (n < 5) "Learning you, $n of 4" else "Good rhythm"
    e.usualPct > 4 -> "Arm %.0f%% faster".format(e.usualPct)
    e.usualPct < -4 -> "Arm %.0f%% slower".format(-e.usualPct)
    else -> "Your usual arm speed"
}
/** running so far. Always "about": it is steps and GPS, not a tape measure */
fun ranWords(s: Live) = "Ran about %.0f m, top %.0f km/h".format(s.ranM, s.topKmh)
fun overs(n: Int) = "${n / 6}.${n % 6}"

/** where did it pitch? The answer is the pitch itself, seen from the bowler's end: the far stumps are at the top. */
@Composable
private fun BoxScope.PitchPicker(p: Palette, u: U, onTag: (BallEvent.Length?) -> Unit) {
    val a = remember { Animatable(0f) }; LaunchedEffect(Unit) { a.animateTo(1f, tween(380, easing = CubicBezierEasing(.2f, .8f, .2f, 1f))) }
    Canvas(Modifier.fillMaxSize()) {
        val top = size.height * .19f; val bot = size.height; val cx = size.width / 2; fun half(y: Float) = size.width * (.21f + .30f * (y - top) / (bot - top))
        val strip = Path().apply { moveTo(cx - half(top), top); lineTo(cx + half(top), top); lineTo(cx + half(bot), bot); lineTo(cx - half(bot), bot); close() }
        clipPath(strip) { drawRect(p.willow.copy(alpha = .92f), size = Size(size.width, top + (bot - top) * a.value)) }
        for (i in 1..3) { val y = size.height * (.19f + .185f * i); drawLine(p.bg, Offset(cx - half(y), y), Offset(cx + half(y), y), 2.5.dp.toPx()) }
        for (i in -1..1) drawLine(p.willow, Offset(cx + i * 7.dp.toPx(), top - 2.dp.toPx()), Offset(cx + i * 7.dp.toPx(), top - 15.dp.toPx()), 3.dp.toPx(), StrokeCap.Round)
    }
    Column(Modifier.fillMaxSize()) {
        Spacer(Modifier.height(u.dp(225 * .19)))
        listOf("Yorker" to BallEvent.Length.YORKER, "Full" to BallEvent.Length.FULL, "Good" to BallEvent.Length.GOOD, "Short" to BallEvent.Length.SHORT).forEach { (l, v) ->
            Box(Modifier.fillMaxWidth().height(u.dp(225 * .185)).clickable(role = Role.Button) { onTag(v) }, contentAlignment = Alignment.Center) { T(l, p.onWillow, u.sp(21), F.wide) }
        }
        Box(Modifier.fillMaxWidth().weight(1f).clickable(role = Role.Button) { onTag(null) }) // below the pitch: no answer
    }
    T("Where did it land?", p.tx, u.sp(13), F.semi, Modifier.align(Alignment.TopCenter).offset(y = u.dp(9)))
}

// ------------------------------------------------------------------ lesson and summary

@Composable
fun LessonScreen(p: Palette, s: Live, onSkip: () -> Unit, onDone: () -> Unit) = Face(p) { u ->
    val l = s.lesson ?: return@Face
    val f by animateFloatAsState(l.count.toFloat(), spring(.6f, 200f), label = "n")
    Canvas(Modifier.fillMaxSize()) { val w = 11.dp.toPx(); val r = size.minDimension / 2 - w / 2 - 2.dp.toPx(); for (i in 0 until 5) { val a = -90f + i * 72 + 2.5f; ring(p.track, a, 67f, r, w); val k = if (l.finished) 1f else (f - i).coerceIn(0f, 1f); if (k > 0) ring(p.willow, a, 67f * k, r, w) } }
    if (l.finished) Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = u.dp(26))) {
        T(if (l.learned > 0) "Learned" else "Skipped", p.tx, u.sp(32), F.wide)
        T(l.tooClose?.let { (a, b) -> "Your ${shotName(a).lowercase()} and ${shotName(b).lowercase()} look alike. I'll ask when I'm not sure." } ?: if (l.learned > 0) "The watch now knows how you play ${l.learned} shots." else "Textbook shots will be used.", p.mu, u.sp(14), modifier = Modifier.padding(top = u.dp(6), bottom = u.dp(12)), lines = 4)
        WideButton("Done", p.willow, p.onWillow, u, onDone)
    } else Column(horizontalAlignment = Alignment.CenterHorizontally) {
        T("Shot ${l.step + 1} of 5", p.mu, u.sp(14), F.semi)
        T(shotName(l.shot), p.tx, u.sp(if (shotName(l.shot).length > 8) 20 else 26), F.wide, Modifier.padding(top = u.dp(3)))
        Row(Modifier.padding(top = u.dp(4)), verticalAlignment = Alignment.Bottom) { T("${l.count}", p.willow, u.sp(66), F.num); T("/5", p.mu, u.sp(28), F.num, Modifier.padding(start = u.dp(3), bottom = u.dp(9))) }
        T(l.note.ifEmpty { if (s.set) "Set. Play it now" else "Stand still, then swing" }, if (l.note.isNotEmpty()) p.late else if (s.set) p.willow else p.mu, u.sp(14), F.semi)
        T("Skip", p.mu, u.sp(15), F.semi, Modifier.padding(top = u.dp(3)).clip(CircleShape).clickable(role = Role.Button, onClick = onSkip).padding(horizontal = u.dp(20), vertical = u.dp(8)))
    }
}

@Composable
fun WideButton(text: String, bg: Color, fg: Color, u: U, onClick: () -> Unit) =
    Box(Modifier.width(u.dp(116)).height(u.dp(42)).clip(RoundedCornerShape(50)).background(bg).clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) { T(text, fg, u.sp(17), F.semi) }

/** the whole session round the glass: one mark per ball, in the order you faced them */
@Composable
fun Summary(p: Palette, s: Live, onDone: () -> Unit) = Face(p) { u ->
    val k = remember { Animatable(0f) }; LaunchedEffect(Unit) { k.animateTo(1f, tween(1300, easing = FastOutSlowInEasing)) }
    val bat = s.bat; val judged = bat.count { it.timing() != Timing.UNKNOWN }
    Canvas(Modifier.fillMaxSize()) {
        val w = 12.dp.toPx(); val r = size.minDimension / 2 - w / 2 - 2.dp.toPx(); ring(p.track, 0f, 360f, r, w)
        val cs = if (bat.isNotEmpty()) bat.map { if (it.timing() == Timing.MISS) p.tx.copy(alpha = .55f) else p.of(it.timing()) } else s.bowl.map { p.leather }
        val step = 360f / maxOf(cs.size, 1); val g = if (cs.size > 60) 0f else minOf(3f, step * .25f)
        cs.forEachIndexed { i, c -> val f = (k.value * (cs.size + 3) - i).coerceIn(0f, 1f); if (f > 0) { ring(p.bg, -90 + i * step, step, r, w + 1); ring(c, -90 + i * step + g / 2, (step - g) * f, r, w) } }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        when {
            bat.isEmpty() && s.bowl.isEmpty() -> { T("No balls", p.tx, u.sp(30), F.wide); T("Stand still, then swing", p.mu, u.sp(15), modifier = Modifier.padding(top = u.dp(4), bottom = u.dp(14))) }
            judged > 0 -> {
                Row(verticalAlignment = Alignment.Bottom) { T("${s.count(Timing.ON_TIME)}", p.tx, u.sp(if (s.bowled > 0) 46 else 58), F.num); T("of $judged", p.mu, u.sp(22), F.num, Modifier.padding(start = u.dp(5), bottom = u.dp(if (s.bowled > 0) 7 else 10))) }
                T("on time", p.on, u.sp(21), F.wide)
                val parts = listOfNotNull(s.count(Timing.EARLY).takeIf { it > 0 }?.let { "$it early" }, s.count(Timing.LATE).takeIf { it > 0 }?.let { "$it late" }, s.count(Timing.MISS).takeIf { it > 0 }?.let { "$it missed" })
                if (parts.isNotEmpty()) T(parts.joinToString("  "), p.tx, u.sp(15), F.semi, Modifier.padding(top = u.dp(2)))
                if (s.bowled > 0) T("${overs(s.bowled)} overs bowled", p.mu, u.sp(14))
                if (s.runs.isNotEmpty() && s.bowled == 0) T(ranWords(s), p.mu, u.sp(14))
                Spacer(Modifier.height(u.dp(6)))
            }
            s.bowled > 0 -> { T(overs(s.bowled), p.tx, u.sp(68), F.num); T("overs bowled", p.tx, u.sp(17), F.semi, Modifier.padding(bottom = u.dp(12))) }
            else -> { T("${bat.size}", p.tx, u.sp(68), F.num); T("balls faced", p.tx, u.sp(17), F.semi, Modifier.padding(bottom = u.dp(12))) }
        }
        WideButton("Done", p.willow, p.onWillow, u, onDone)
    }
}

fun verdict(t: Timing) = when (t) { Timing.ON_TIME -> "On time"; Timing.EARLY -> "Early"; Timing.LATE -> "Late"; Timing.MISS -> "Missed"; Timing.UNKNOWN -> "Hit" }
fun shotName(s: BallEvent.Shot?) = when (s) {
    BallEvent.Shot.COVER_DRIVE -> "Cover drive"; BallEvent.Shot.STRAIGHT_DRIVE -> "Straight drive"; BallEvent.Shot.FLICK -> "Flick"
    BallEvent.Shot.PULL -> "Pull"; BallEvent.Shot.CUT -> "Cut"; BallEvent.Shot.DEFENCE -> "Defence"; null -> "Shot"
}
