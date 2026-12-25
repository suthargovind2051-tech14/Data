package app.cricfy.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.cricfy.R
import app.cricfy.core.Decisions
import app.cricfy.data.Match
import app.cricfy.data.MatchPerson
import kotlinx.coroutines.delay

/** Bowler, keeper, batter, then the ring. x and y from 0 to 1. */
private val PLACES = listOf(
    .31f to .50f, .77f to .50f, .61f to .50f, .50f to .16f, .50f to .84f, .19f to .22f, .19f to .78f, .83f to .20f, .83f to .80f, .08f to .50f, .925f to .50f, .345f to .17f, .345f to .83f, .665f to .17f,
)

/** Guests come after players, and players in the order they said IN. */
fun fieldOrder(m: Match): List<MatchPerson> = m.going.sortedWith(compareBy<MatchPerson>({ it.guest }, { it.votedAt ?: it.addedAt }, { it.name }))

/** The app's signature: a box turf from above, with everyone who is in standing on it. */
@Composable fun FieldView(m: Match, modifier: Modifier = Modifier, compact: Boolean = false) {
    val p = pal; val people = fieldOrder(m); val still = LocalStill.current
    val shown = people.take(if (people.size > Decisions.MAX_FIELD_PLAYERS) Decisions.MAX_FIELD_PLAYERS - 1 else Decisions.MAX_FIELD_PLAYERS)
    val more = people.size - shown.size
    val names = people.joinToString { it.name }
    val label = if (people.isEmpty()) tr(R.string.nobody_in) else trn(R.plurals.people_in, people.size, people.size, names)
    // People who were here when the screen opened are simply there. Later ones jump on.
    val first = remember(m.id) { shown.map { it.id }.toSet() }
    val leaving = remember(m.id) { mutableStateMapOf<String, Pair<MatchPerson, Int>>() }
    val before = remember(m.id) { HashMap<String, Pair<MatchPerson, Int>>() }
    LaunchedEffect(shown.map { it.id }) {
        val now = shown.mapIndexed { i, x -> x.id to (x to i) }.toMap()
        if (!still) before.filterKeys { it !in now }.forEach { (k, v) -> leaving[k] = v }
        now.keys.forEach { leaving.remove(it) }; before.clear(); before.putAll(now)
    }
    var named by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(named) { if (named != null) { delay(2200); named = null } }

    BoxWithConstraints(modifier.fillMaxWidth().aspectRatio(if (compact) 1.75f else 1.55f).clip(CardShape).turf(p).spot("field:${m.id}").clearAndSetSemantics { contentDescription = label }) {
        val w = maxWidth; val h = maxHeight; val size = if (w < 300.dp) 30.dp else 36.dp
        if (people.isEmpty()) androidx.compose.foundation.Canvas(Modifier.align(Alignment.Center).size(26.dp)) { drawBall(center, this.size.width / 2) }
        if (people.isEmpty()) Column(Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(tr(R.string.nobody_in), color = Color.White, style = Type.small.copy(fontSize = 15.sp), modifier = Modifier.clip(CircleShape).background(p.turfDark).padding(horizontal = 12.dp, vertical = 4.dp))
        }
        @Composable fun Stand(x: MatchPerson, slot: Int, goes: Boolean) = key(x.id) {
            val spot = PLACES[slot]; val to = Offset(spot.first, spot.second)
            val at = remember { Animatable(to, Offset.VectorConverter) }
            val new = remember { x.id !in first && !still && !goes }
            val drop = remember { Animatable(if (new) 0f else 1f) }; val gone = remember { Animatable(0f) }
            LaunchedEffect(to) { at.animateTo(to, spring(.8f, 380f)) }
            LaunchedEffect(Unit) { if (new) { if (x.id == m.myPersonId) delay(500); drop.animateTo(1f, spring(.45f, 380f)) } }
            if (goes) LaunchedEffect(Unit) { delay(180); gone.animateTo(1f, tween(480)); leaving.remove(x.id) }
            Box(Modifier.offset(w * at.value.x - 24.dp, h * at.value.y - 24.dp).size(48.dp).graphicsLayer {
                val d = drop.value; translationY = (1 - d) * -70.dp.toPx(); scaleX = 1 + (1 - d) * .5f; scaleY = scaleX; alpha = (d * 3).coerceIn(0f, 1f) * (1 - gone.value)
                translationX = gone.value * (if (to.x < .5f) -1 else 1) * (kotlin.math.min(to.x, 1 - to.x) + .1f) * w.toPx()
            }.tap(CircleShape) { named = if (named == x.id) null else x.id }.then(if (x.id == m.myPersonId) Modifier.spot("me:${m.id}") else Modifier), Alignment.Center) {
                Box(Modifier.clip(CircleShape).background(if (x.guest) p.turfDark else Color.White).padding(if (x.guest) 0.dp else 2.dp)) { Avatar(x, size + if (x.guest) 4.dp else 0.dp, ring = Color.White) }
            }
        }
        shown.forEachIndexed { i, x -> Stand(x, i, false) }
        leaving.values.toList().forEach { (x, i) -> Stand(x, i, true) }
        if (more > 0) { val q = PLACES.last(); Box(Modifier.offset(w * q.first - 20.dp, h * q.second - 20.dp).size(40.dp).clip(CircleShape).background(Color.White), Alignment.Center) { Text("+$more", color = Color(0xFF0B1437), style = Type.small.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold), maxLines = 1) } }
        named?.let { id -> shown.withIndex().firstOrNull { it.value.id == id }?.let { (i, x) ->
            val q = PLACES[i]; val below = q.second < .3f
            Box(Modifier.offset((w * q.first - 70.dp).coerceIn(4.dp, w - 144.dp), h * q.second + if (below) 20.dp else (-48).dp).width(140.dp), Alignment.Center) {
                Text(if (x.guest) tr(R.string.guest_name, x.name) else x.name, Modifier.clip(CircleShape).background(Color(0xFF0B1437)).padding(horizontal = 12.dp, vertical = 5.dp), Color.White, style = Type.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        } }
    }
}

private fun Modifier.turf(p: Palette) = drawWithCache {
    val stripes = 9; val s = size.width / stripes; val net = Path(); val step = 9.dp.toPx(); val edge = 10.dp.toPx()
    // The net: small diamonds all round the edge.
    var x = 0f; while (x < size.width) { for (y in listOf(0f, size.height - edge)) { net.moveTo(x, y); net.lineTo(x + step, y + edge); net.moveTo(x + step, y); net.lineTo(x, y + edge) }; x += step }
    var y = edge; while (y < size.height - edge) { for (q in listOf(0f, size.width - edge)) { net.moveTo(q, y); net.lineTo(q + edge, y + step); net.moveTo(q + edge, y); net.lineTo(q, y + step) }; y += step }
    val pw = size.width * .42f; val ph = size.height * .2f; val l = (size.width - pw) / 2 - size.width * .03f; val t = (size.height - ph) / 2
    onDrawBehind {
        for (i in 0 until stripes) drawRect(if (i % 2 == 0) p.turf else p.turfDark, Offset(i * s, 0f), Size(s + 1, size.height))
        drawPath(net, Color.White.copy(alpha = .2f), style = Stroke(1.dp.toPx())); drawRoundRect(Color.White.copy(alpha = .35f), Offset(edge, edge), Size(size.width - 2 * edge, size.height - 2 * edge), CornerRadius(12.dp.toPx()), Stroke(1.5.dp.toPx()))
        drawRoundRect(if (p.dark) Color(0xFF6D8A55) else Color(0xFFC9B987), Offset(l, t), Size(pw, ph), CornerRadius(4.dp.toPx()))
        val crease = Color.White.copy(alpha = .85f); for (c in listOf(l + pw * .1f, l + pw * .9f)) drawLine(crease, Offset(c, t + ph * .08f), Offset(c, t + ph * .92f), 2.dp.toPx())
        for (k in -1..1) for (c in listOf(l + pw * .035f, l + pw * .965f)) drawCircle(crease, 1.6.dp.toPx(), Offset(c, size.height / 2 + k * 5.dp.toPx()))
    }
}
