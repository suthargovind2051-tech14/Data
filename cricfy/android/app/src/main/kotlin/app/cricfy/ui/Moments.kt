package app.cricfy.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.cricfy.R
import app.cricfy.data.Me
import app.cricfy.data.Person
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** The few moments that get a real animation. They play on top of the app and never hold up a tap. */
sealed class Moment(val ms: Int) {
    class BallIn(val from: Offset, val to: Offset) : Moment(900)
    class Stumps(val at: Offset) : Moment(700)
    class Invites(val from: Offset, val to: List<Offset>) : Moment((420 + 40 * minOf(to.size, 12)).coerceAtMost(900))
    class Coins(val from: Offset, val to: List<Offset>) : Moment((500 + 110 * minOf(to.size, 8)).coerceAtMost(1400))
    class Plane(val picture: ImageBitmap?, val from: Rect, val to: Offset) : Moment(800)
    class Paid(val at: Offset) : Moment(1100)
    class Settled(val field: Rect?) : Moment(1800)
    class NewFriend(val me: Me, val other: Person) : Moment(2600)
}

@Stable class Stage(private val feel: Feel, val still: Boolean) {
    /** Where things are on the screen, so that a ball or a coin knows where to land. */
    val spots = HashMap<String, Rect>()
    val playing = mutableStateListOf<Moment>()
    /** Set after the first vote or match: explain reminders, then ask Android's own question. */
    var askNotifications by mutableStateOf(false)
    fun spot(k: String): Offset? = spots[k]?.center
    fun play(m: Moment) { if (playing.size < 3) playing += m }

    fun ballIn(from: Offset?, to: Offset?) { feel.firm(); feel.play(Feel.Sound.Bat); if (!still && from != null) play(Moment.BallIn(from, to ?: (from - Offset(0f, 500f)))) }
    fun stumps(at: Offset?) { feel.twice(); feel.play(Feel.Sound.Stumps); if (!still && at != null) play(Moment.Stumps(at)) }
    fun invites(from: Offset?, to: List<Offset>) { feel.light(); feel.play(Feel.Sound.Whoosh); if (!still && from != null && to.isNotEmpty()) play(Moment.Invites(from, to)) }
    fun coins(from: Offset?, to: List<Offset>) { if (still || from == null || to.isEmpty()) { feel.light(); feel.play(Feel.Sound.Coin) } else play(Moment.Coins(from, to)) }
    fun plane(picture: ImageBitmap?, from: Rect?, to: Offset?) { feel.medium(); feel.play(Feel.Sound.Whoosh); if (!still && from != null) play(Moment.Plane(picture, from, to ?: Offset(from.center.x, 0f))) }
    fun paid(at: Offset?) { feel.firm(); feel.play(Feel.Sound.Stamp); if (at != null) play(Moment.Paid(at)) }
    fun settled(field: Rect?) { feel.rising(); feel.play(Feel.Sound.Cheer); if (!still) play(Moment.Settled(field)) }
    fun newFriend(me: Me, other: Person) = play(Moment.NewFriend(me, other))
}
val LocalStage = staticCompositionLocalOf<Stage> { error("no stage") }

fun Modifier.spot(key: String): Modifier = composed {
    val s = LocalStage.current
    DisposableEffect(key) { onDispose { s.spots.remove(key) } }
    onGloballyPositioned { s.spots[key] = it.boundsInRoot() }
}

/** Progress from 0 to 1 within a slice of the whole. */
private fun part(t: Float, a: Float, b: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f)
private fun easeOut(t: Float) = 1 - (1 - t) * (1 - t) * (1 - t)
private fun easeIn(t: Float) = t * t
private fun mix(a: Offset, b: Offset, t: Float) = a + (b - a) * t
private fun arc(a: Offset, b: Offset, t: Float, h: Float) = mix(a, b, t) - Offset(0f, h * 4 * t * (1 - t))

@Composable fun MomentLayer() {
    val stage = LocalStage.current
    Box(Modifier.fillMaxSize()) { for (m in stage.playing.toList()) key(m) { Play(m) { stage.playing.remove(m) } } }
}

@Composable private fun Play(m: Moment, done: () -> Unit) {
    val t = remember { Animatable(0f) }; val f = feel; val still = LocalStill.current
    LaunchedEffect(Unit) {
        cues(m, f, still)
        ownPace { t.animateTo(1f, tween(m.ms, easing = LinearEasing)) }
        done()
    }
    when (m) {
        is Moment.NewFriend -> FriendCard(m, t.value)
        is Moment.Paid -> Paid(m, t.value)
        else -> {
            val p = pal; val text = rememberTextMeasurer(); val rnd = remember { List(46) { FloatArray(6) { Random.nextFloat() } } }
            Canvas(Modifier.fillMaxSize()) { when (m) {
                is Moment.BallIn -> ballIn(m, t.value, rnd, p); is Moment.Stumps -> stumps(m, t.value, p); is Moment.Invites -> invites(m, t.value, p)
                is Moment.Coins -> coins(m, t.value) { c, r, a -> val l = text.measure("₹", TextStyle(fontFamily = ArchivoWide, fontSize = (r * 1.1f / density / fontScale).sp, color = Color(0xFF7A3208))); drawText(l, alpha = a, topLeft = c - Offset(l.size.width / 2f, l.size.height / 2f)) }
                is Moment.Plane -> plane(m, t.value, p); is Moment.Settled -> settled(m, t.value, rnd, p); else -> Unit
            } }
        }
    }
}

/** Vibration and sound that belong inside a moment, at the time things land. */
private fun CoroutineScope.cues(m: Moment, f: Feel, still: Boolean) { when (m) {
    is Moment.BallIn -> launch { delay(560); f.light() }
    is Moment.Coins -> launch { repeat(minOf(m.to.size, 5)) { delay(if (it == 0) 330 else 110); f.light(); f.play(Feel.Sound.Coin, .35f) } }
    is Moment.NewFriend -> launch { if (!still) delay(260); f.rising(); f.play(Feel.Sound.Friends) }
    else -> Unit
} }

private fun DrawScope.ballIn(m: Moment.BallIn, t: Float, rnd: List<FloatArray>, p: Palette) {
    val fly = part(t, 0f, .6f); val h = (abs(m.to.y - m.from.y) * .35f).coerceIn(90.dp.toPx(), 200.dp.toPx())
    if (fly < 1f) {
        for (i in 6 downTo 1) { val b = fly - i * .03f; if (b > 0) drawCircle(p.accent.copy(alpha = .28f - i * .04f), (8 - i).dp.toPx(), arc(m.from, m.to, b, h)) }
        drawBall(arc(m.from, m.to, fly, h), (10 - 3 * fly).dp.toPx(), 720 * fly)
    } else {
        val b = part(t, .6f, 1f)
        rnd.take(14).forEachIndexed { i, r -> val a = 2 * PI * (i + r[0]) / 14; val d = easeOut(b) * (26 + 34 * r[1]).dp.toPx(); drawCircle((if (i % 2 == 0) p.yes else p.accent).copy(alpha = 1 - b), (2 + 2 * r[2]).dp.toPx(), m.to + Offset((cos(a) * d).toFloat(), (sin(a) * d).toFloat())) }
    }
}

private fun DrawScope.stumps(m: Moment.Stumps, t: Float, p: Palette) {
    val base = m.at - Offset(0f, 44.dp.toPx()); val h = 52.dp.toPx(); val gap = 11.dp.toPx(); val grow = easeOut(part(t, 0f, .2f)); val hit = part(t, .38f, 1f); val a = 1 - part(t, .75f, 1f)
    val wood = (if (p.dark) Color(0xFFF1D9A8) else Color(0xFF9A6A2B)).copy(alpha = a)
    for (i in -1..1) rotate(if (hit > 0) i * 9f * easeOut(hit) + (if (i == 0) -6f * hit else 0f) else 0f, base + Offset(i * gap, 0f)) { drawLine(wood, base + Offset(i * gap, 0f), base + Offset(i * gap, -h * grow), 5.dp.toPx(), StrokeCap.Round) }
    for (i in 0..1) {
        val c = base + Offset((i - .5f) * gap, -h - 3.dp.toPx()); val s = if (i == 0) -1 else 1
        val q = c + Offset(s * 34.dp.toPx() * hit, -60.dp.toPx() * hit + 110.dp.toPx() * hit * hit)
        rotate(s * 300 * hit, q) { drawLine(wood.copy(alpha = a * grow), q - Offset(gap * .42f, 0f), q + Offset(gap * .42f, 0f), 4.dp.toPx(), StrokeCap.Round) }
    }
    val b = part(t, .05f, .38f); val from = base + Offset(-120.dp.toPx(), -20.dp.toPx()); val to = base + Offset(-6.dp.toPx(), -h * .7f)
    if (b > 0 && a > 0) drawBall(if (hit > 0) to + Offset(-20.dp.toPx() * hit, 60.dp.toPx() * hit * hit) else mix(from, to, b), 8.dp.toPx() * (if (hit > 0) a else 1f), 540 * b)
}

private fun DrawScope.invites(m: Moment.Invites, t: Float, p: Palette) {
    val now = t * m.ms
    m.to.take(12).forEachIndexed { i, to ->
        val k = part(now, i * 40f, i * 40f + 420f); if (k <= 0f || k >= 1f) return@forEachIndexed
        val e = easeOut(k); val c = arc(m.from, to, e, 70.dp.toPx()); val s = Size(30.dp.toPx(), 21.dp.toPx()); val a = 1 - part(k, .8f, 1f)
        rotate(-14 + 20 * e, c) { val o = c - Offset(s.width / 2, s.height / 2); drawRoundRect(p.primary.copy(alpha = a), o, s, CornerRadius(5.dp.toPx())); drawPath(Path().apply { moveTo(o.x + 3.dp.toPx(), o.y + 4.dp.toPx()); lineTo(c.x, c.y + 2.dp.toPx()); lineTo(o.x + s.width - 3.dp.toPx(), o.y + 4.dp.toPx()) }, p.onPrimary.copy(alpha = a), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round)) }
    }
}

private fun DrawScope.coins(m: Moment.Coins, t: Float, sign: DrawScope.(Offset, Float, Float) -> Unit) {
    val now = t * m.ms; val list = m.to.take(8); val step = if (list.size > 1) ((m.ms - 480f) / (list.size - 1)).coerceAtMost(110f) else 0f
    list.forEachIndexed { i, to ->
        val k = part(now, i * step, i * step + 440f); if (k <= 0f || k >= 1f) return@forEachIndexed
        val c = arc(m.from, to, easeIn(k) * .5f + k * .5f, 90.dp.toPx()); val r = 14.dp.toPx(); val flip = abs(cos(k * PI * 3)).toFloat().coerceAtLeast(.15f); val a = 1 - part(k, .88f, 1f)
        drawOval(Color(0xFFC2410C).copy(alpha = a), c - Offset(r * flip, r), Size(r * 2 * flip, r * 2)); drawOval(Color(0xFFFFB45E).copy(alpha = a), c - Offset(r * .84f * flip, r * .84f), Size(r * 1.68f * flip, r * 1.68f))
        if (flip > .6f) sign(c, r, a)
    }
}

private fun DrawScope.plane(m: Moment.Plane, t: Float, p: Palette) {
    val fold = easeOut(part(t, 0f, .4f)); val go = part(t, .36f, 1f)
    if (go <= 0f) {
        val w = m.from.width + (40.dp.toPx() - m.from.width) * fold; val h = m.from.height + (26.dp.toPx() - m.from.height) * fold; val o = m.from.center - Offset(w / 2, h / 2)
        if (m.picture != null) drawImage(m.picture, dstOffset = IntOffset(o.x.toInt(), o.y.toInt()), dstSize = IntSize(w.toInt().coerceAtLeast(1), h.toInt().coerceAtLeast(1)), alpha = 1 - fold * .5f) else drawRoundRect(p.surface, o, Size(w, h), CornerRadius(12.dp.toPx()))
    } else {
        val h = 60.dp.toPx(); val e = easeIn(go) * .6f + go * .4f; val c = arc(m.from.center, m.to, e, h); val d = arc(m.from.center, m.to, (e + .02f), h) - c
        val trail = Path().apply { moveTo(m.from.center.x, m.from.center.y); for (i in 1..20) arc(m.from.center, m.to, e * i / 20, h).let { lineTo(it.x, it.y) } }
        drawPath(trail, p.primary.copy(alpha = .5f * (1 - part(go, .7f, 1f))), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 6.dp.toPx()))))
        rotate(Math.toDegrees(kotlin.math.atan2(d.y, d.x).toDouble()).toFloat(), c) {
            val s = 15.dp.toPx() * (1 - .4f * go); val a = 1 - part(go, .92f, 1f)
            drawPath(Path().apply { moveTo(c.x + s, c.y); lineTo(c.x - s, c.y - s * .75f); lineTo(c.x - s * .5f, c.y); lineTo(c.x - s, c.y + s * .75f); close() }, p.primary.copy(alpha = a)); drawLine(p.onPrimary.copy(alpha = a), c + Offset(-s * .5f, 0f), c + Offset(s, 0f), 1.5.dp.toPx())
        }
    }
}

private fun DrawScope.settled(m: Moment.Settled, t: Float, rnd: List<FloatArray>, p: Palette) {
    m.field?.let { f -> // two floodlights sweep over the turf
        val a = .34f * (1 - part(t, .55f, .8f)) * part(t, 0f, .12f); val s = easeOut(part(t, 0f, .6f))
        if (a > 0) for (side in 0..1) {
            val top = Offset(if (side == 0) f.left else f.right, f.top); val x = if (side == 0) f.left + f.width * s else f.right - f.width * s
            drawPath(Path().apply { moveTo(top.x, top.y); lineTo(x - f.width * .16f, f.bottom); lineTo(x + f.width * .16f, f.bottom); close() }, Brush.verticalGradient(listOf(Color.White.copy(alpha = a), Color.White.copy(alpha = a * .3f)), f.top, f.bottom))
        }
    }
    val colours = listOf(p.primary, p.accent, p.yes, Color(0xFFFFC94D)); val fall = part(t, .15f, 1f)
    if (fall > 0) rnd.forEachIndexed { i, r ->
        val y = -30.dp.toPx() + (size.height * .75f + 60.dp.toPx()) * (fall * (.7f + .5f * r[1])); val x = size.width * r[0] + sin(fall * 8 + r[2] * 6) * 16.dp.toPx(); val o = Offset(x, y)
        rotate(fall * 720 * (r[3] - .5f), o) { drawRect(colours[i % 4].copy(alpha = 1 - part(fall, .75f, 1f)), o, Size((5 + 4 * r[4]).dp.toPx(), (8 + 5 * r[5]).dp.toPx() * abs(cos(fall * 9 + r[2] * 6)).coerceAtLeast(.2f))) }
    }
}

@Composable private fun Paid(m: Moment.Paid, t: Float) {
    val still = LocalStill.current; val down = if (still) 1f else easeIn(part(t, 0f, .22f)); val a = (if (still) part(t, 0f, .14f) else part(t, 0f, .1f)) * (1 - part(t, .8f, 1f))
    val c = pal.yes; val bg = pal.surface; val text = rememberTextMeasurer().measure(tr(R.string.stamp_paid), Type.title.copy(color = c, letterSpacing = 2.sp))
    Canvas(Modifier.fillMaxSize()) {
        val w = text.size.width + 32.dp.toPx(); val h = text.size.height + 12.dp.toPx(); val s = 2.4f - 1.4f * down
        rotate(-9f, m.at) { drawContext.transform.scale(s, s, m.at)
            val o = m.at - Offset(w / 2, h / 2); drawRoundRect(bg.copy(alpha = .92f * a), o, Size(w, h), CornerRadius(10.dp.toPx())); drawRoundRect(c.copy(alpha = a), o, Size(w, h), CornerRadius(10.dp.toPx()), Stroke(4.dp.toPx())); drawText(text, alpha = a, topLeft = m.at - Offset(text.size.width / 2f, text.size.height / 2f)) }
    }
}

/** The two avatars slide together, touch, and a ring of light opens around them. `t` runs from 0 to 1. */
@Composable fun MeetingAvatars(left: @Composable () -> Unit, right: @Composable () -> Unit, t: Float, modifier: Modifier = Modifier) {
    val glow = pal.yes
    val x = if (LocalStill.current) 1f else if (t < .45f) 1 - (1 - t / .45f).let { it * it } else 1f + .06f * sin((t - .45f) * 18f) * (1 - part(t, .45f, .8f))
    val ring = part(t, .4f, 1f)
    Box(modifier.size(190.dp, 92.dp).drawBehind { if (ring > 0 && ring < 1) for (i in 0..1) drawCircle(glow.copy(alpha = (1 - ring) * (.7f - .35f * i)), (30 + 62 * easeOut(ring) - i * 12).dp.toPx(), style = Stroke((5 - 3 * ring).dp.toPx())) }, Alignment.Center) {
        Box(Modifier.graphicsLayer { translationX = (-62 + 38 * x).dp.toPx() }) { left() }; Box(Modifier.graphicsLayer { translationX = (62 - 38 * x).dp.toPx() }) { right() }
    }
}

@Composable private fun FriendCard(m: Moment.NewFriend, t: Float) = Box(Modifier.fillMaxSize().padding(24.dp), Alignment.Center) {
    val a = part(t, 0f, .06f) * (1 - part(t, .92f, 1f))
    Column(Modifier.graphicsLayer { alpha = a }.widthIn(max = 340.dp).fillMaxWidth().panel().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        MeetingAvatars({ Avatar(m.me, 52.dp) }, { Avatar(m.other, 52.dp) }, part(t, .06f, .5f)); Spacer(Modifier.height(12.dp))
        Text(tr(R.string.you_and_friends, m.other.name), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = Type.heading, textAlign = TextAlign.Center)
    }
}
