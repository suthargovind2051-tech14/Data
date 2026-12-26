package com.keval.vids.ui

import androidx.compose.ui.graphics.asAndroidBitmap
import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.keval.vids.VidsApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.sin

// ---- The colours of a picture ---------------------------------------------------------------------

/** What's left of a picture when only its light is kept: [soft] is tiny and spread out when drawn, [deep] carries white words. */
class Tint(val soft: ImageBitmap, val deep: Color, internal val points: IntArray)

/**
 * The backdrop takes its colours from the picture you're looking at. The picture is softened once,
 * at [SIDE] pixels, and then only stretched: that looks like a wide blur, costs next to nothing to
 * draw, and works on every Android and on slow screens.
 */
object Tints {
    internal const val SIDE = 24
    private val known = LruCache<String, Tint>(80)

    fun ready(url: String): Tint? = known.get(url)

    suspend fun of(context: Context, url: String): Tint? {
        if (url.isBlank()) return null
        known.get(url)?.let { return it }
        return withContext(Dispatchers.Default) {
            try {
                // Its own place in the memory, so it never takes that of the picture in full size.
                val ask = ImageRequest.Builder(context).data(url).size(96).allowHardware(false).memoryCacheKey("tint:$url").build()
                val got = SingletonImageLoader.get(context).execute(ask) as? SuccessResult ?: return@withContext null
                make(got.image.toBitmap()).also { known.put(url, it) }
            } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
        }
    }

    /** The softened picture itself. */
    internal fun light(from: Bitmap): Bitmap = make(from).soft.asAndroidBitmap()

    internal fun make(from: Bitmap): Tint {
        val small = Bitmap.createScaledBitmap(from, SIDE, SIDE, true)
        val px = IntArray(SIDE * SIDE)
        small.getPixels(px, 0, SIDE, 0, 0, SIDE, SIDE)
        val c = Array(3) { i -> FloatArray(px.size) { p -> (px[p] shr (16 - 8 * i) and 0xff).toFloat() } }
        var weight = 0.01f
        val sum = FloatArray(3)
        for (p in px.indices) {
            val r = c[0][p]; val g = c[1][p]; val b = c[2][p]
            val grey = 0.3f * r + 0.59f * g + 0.11f * b
            val w = 0.05f + (maxOf(r, g, b) - minOf(r, g, b)) / 255f
            for (i in 0..2) { sum[i] += c[i][p] * w; c[i][p] = (grey + (c[i][p] - grey) * 1.35f).coerceIn(0f, 255f) }
            weight += w
        }
        for (i in 0..2) repeat(3) { soften(c[i], SIDE, 4) }
        for (p in px.indices) px[p] = (0xff shl 24) or (c[0][p].toInt() shl 16) or (c[1][p].toInt() shl 8) or c[2][p].toInt()
        // The strongest colour, dark enough for white words on it.
        val hsv = FloatArray(3)
        android.graphics.Color.RGBToHSV((sum[0] / weight).toInt().coerceIn(0, 255), (sum[1] / weight).toInt().coerceIn(0, 255), (sum[2] / weight).toInt().coerceIn(0, 255), hsv)
        if (hsv[1] > 0.12f) hsv[1] = (hsv[1] * 1.3f).coerceIn(0.4f, 0.8f)
        hsv[2] = 0.38f
        return Tint(Bitmap.createBitmap(px, SIDE, SIDE, Bitmap.Config.ARGB_8888).asImageBitmap(), Color(android.graphics.Color.HSVToColor(hsv)), px)
    }

    /** One pass sideways and one down, each point becoming the mean of those around it. */
    private fun soften(a: FloatArray, n: Int, r: Int) {
        val line = FloatArray(n)
        for (way in 0..1) for (j in 0 until n) {
            fun at(i: Int) = if (way == 0) j * n + i else i * n + j
            for (i in 0 until n) { var s = 0f; for (k in -r..r) s += a[at((i + k).coerceIn(0, n - 1))]; line[i] = s / (2 * r + 1) }
            for (i in 0 until n) a[at(i)] = line[i]
        }
    }
}

@Composable
fun rememberTint(url: String?): Tint? {
    val context = LocalContext.current
    var tint by remember(url) { mutableStateOf(url?.let(Tints::ready)) }
    LaunchedEffect(url) { if (tint == null && url != null) tint = Tints.of(context, url) }
    return tint
}

/** The tint of [url]; until it's known, the one before, so a bar doesn't fall back to grey in between. */
@Composable
fun rememberSteadyTint(url: String?): Tint? {
    val now = rememberTint(url)
    var last by remember { mutableStateOf(now) }
    if (now != null) last = now
    return if (url == null) null else now ?: last
}

/** The big cards of Home as light: between two of them the page has the colours of both, as far as the finger is. */
class HeroLight(val images: List<String>, val state: PagerState)

private class Going(val one: Tint? = null, val hero: HeroLight? = null, val tints: List<Tint?> = emptyList())

/**
 * What the page shows now, on its way to what it's going to. The colours themselves are mixed, a
 * few hundred points in all, rather than one picture laid over the other: so there's nothing to take
 * away at the end, and a new colour may come at any moment and starts from exactly what's there.
 */
internal class Melt {
    private var from: IntArray? = null
    private val now = IntArray(Tints.SIDE * Tints.SIDE)
    private var drawn = false
    // More than one, as the screen may still be drawing the last.
    private val ring = Array(3) { Bitmap.createBitmap(Tints.SIDE, Tints.SIDE, Bitmap.Config.ARGB_8888) }
    private val shown = Array(3) { ring[it].asImageBitmap() }
    private var at = 0
    private var last: Any? = null

    /** From here on it goes from what's there now. */
    fun hold() { if (drawn) from = now.copyOf() }
    val first: Boolean get() = from == null

    /** [a] and, as far as [part], [b]; and all of that as far as [f]. */
    fun mix(a: IntArray, b: IntArray, part: Float, f: Float): ImageBitmap {
        val key = listOf(System.identityHashCode(a), System.identityHashCode(b), part, f)
        if (key == last) return shown[at]
        last = key
        val start = from
        for (i in now.indices) {
            val to = blend(a[i], b[i], part)
            now[i] = if (start == null) to else blend(start[i], to, f)
        }
        drawn = true
        at = (at + 1) % ring.size
        ring[at].setPixels(now, 0, Tints.SIDE, 0, 0, Tints.SIDE, Tints.SIDE)
        return shown[at]
    }

    companion object {
        fun blend(a: Int, b: Int, f: Float): Int {
            if (f <= 0f || a == b) return a
            if (f >= 1f) return b
            fun c(s: Int): Int { val x = a shr s and 0xff; val y = b shr s and 0xff; return (x + (y - x) * f + 0.5f).toInt() }
            return (0xff shl 24) or (c(16) shl 16) or (c(8) shl 8) or c(0)
        }
    }
}

private fun DrawScope.soft(b: ImageBitmap, alpha: Float) {
    // A little larger than the page, so its own edges never show.
    val over = 0.04f
    val w = size.width * (1 + 2 * over); val h = size.height * (1 + 2 * over)
    drawImage(b, dstOffset = androidx.compose.ui.unit.IntOffset((-size.width * over).toInt(), (-size.height * over).toInt()), dstSize = IntSize(w.toInt().coerceAtLeast(1), h.toInt().coerceAtLeast(1)), alpha = alpha, filterQuality = FilterQuality.High)
}

/** How long a new colour takes. */
internal const val MELT_MS = 900

/** The page's backdrop: the light of the picture at [url], melting into the page's own colour. With [along] it follows the cards under the finger instead. */
fun Modifier.aura(url: String?, reach: Float = 0.9f, along: HeroLight? = null): Modifier = composed {
    val c = V
    if (c.clean) return@composed background(c.bg)
    val context = LocalContext.current
    val one = rememberTint(if (along == null) url else null)
    var many by remember(along) { mutableStateOf(along?.images?.map(Tints::ready).orEmpty()) }
    LaunchedEffect(along) { along?.images?.forEachIndexed { i, u -> if (many[i] == null) Tints.of(context, u)?.let { t -> many = many.toMutableList().also { it[i] = t } } } }
    val melt = remember { Melt() }
    val t = remember { Animatable(1f) }
    var going by remember { mutableStateOf(Going()) }
    val next = remember(one, along, many) { if (along != null && many.any { it != null }) Going(hero = along, tints = many) else Going(one) }
    LaunchedEffect(next) {
        if (next.one == null && next.hero == null || next.one != null && next.one === going.one) return@LaunchedEffect
        // First what's there is held, then the way to the new one begins: no frame shows it early.
        melt.hold(); t.snapTo(0f); going = next
        t.animateTo(1f, tween(MELT_MS, easing = androidx.compose.animation.core.FastOutSlowInEasing))
    }
    drawBehind {
        drawRect(c.bg)
        val strength = if (c.dark) 0.66f else 0.5f
        val f = t.value
        val g = going
        val picture = if (g.hero != null) {
            val p = (g.hero.state.currentPage + g.hero.state.currentPageOffsetFraction).coerceIn(0f, (g.tints.size - 1).coerceAtLeast(0).toFloat())
            val i = p.toInt()
            val a = g.tints.getOrNull(i); val b = g.tints.getOrNull(i + 1)
            val x = p - i
            (a ?: b)?.let { melt.mix(it.points, (b ?: it).points, x * x * (3 - 2 * x), f) }
        } else g.one?.let { melt.mix(it.points, it.points, 0f, f) }
        if (picture != null) soft(picture, if (melt.first) strength * f else strength)
        drawRect(Brush.verticalGradient(0f to c.bg.copy(alpha = if (c.dark) 0.08f else 0.1f), reach to c.bg.copy(alpha = 0.94f), 1f to c.bg.copy(alpha = 0.94f)))
    }
}

/** A floating panel. */
fun Modifier.glass(corner: Dp): Modifier = composed {
    val s = RoundedCornerShape(corner)
    clip(s).background(V.glass).border(1.dp, V.rim, s)
}

// ---- The dock's room -------------------------------------------------------------------------------

/** How much of a page's lower end lies under the dock; lists end with this much room. */
val LocalDock = compositionLocalOf { 0.dp }

@Composable
fun DockRoom() = Spacer(Modifier.height(LocalDock.current))

// ---- The first cards -------------------------------------------------------------------------------

/** One of the big cards at the top of Home. */
class HeroItem(val id: String, val title: String, val line: String, val image: String, val wide: Boolean, val live: Boolean = false, val label: String = "", val open: () -> Unit)

/** The cards you swipe through. The middle one lights the whole page ([onSee] gets its picture). */
@Composable
fun Hero(items: List<HeroItem>, state: PagerState, onSee: (String) -> Unit) {
    if (items.isEmpty()) return
    val cfg = LocalConfiguration.current
    val screen = cfg.screenWidthDp.dp - if (sideTabs) 88.dp else 0.dp
    val roomy = wideScreen
    val low = cfg.screenHeightDp < 560
    val cover = !items.first().wide
    val width = when {
        cover && !roomy -> minOf(screen * 0.76f, (cfg.screenHeightDp * 0.38f).dp).coerceAtLeast(150.dp)
        cover -> if (low) 190.dp else 280.dp
        !roomy -> if (low) 240.dp else screen * 0.84f
        else -> if (low) 270.dp else minOf(400.dp, screen * 0.44f)
    }
    val side = if (roomy || low) 16.dp else (screen - width) / 2
    LaunchedEffect(state, items) { snapshotFlow { state.currentPage }.collect { i -> items.getOrNull(i)?.let { onSee(it.image) } } }
    Column(Modifier.fillMaxWidth()) {
        HorizontalPager(
            state, contentPadding = PaddingValues(start = side, end = maxOf(side, screen - width - side)), pageSize = PageSize.Fixed(width), pageSpacing = if (roomy) 14.dp else 10.dp,
            beyondViewportPageCount = 1, key = { items.getOrNull(it)?.id ?: it }, modifier = Modifier.fillMaxWidth(),
        ) { i ->
            val item = items.getOrNull(i) ?: return@HorizontalPager
            val turn = if (roomy) Modifier else Modifier.graphicsLayer {
                // Not getOffsetDistanceInPages: that throws for a card that has just gone, as when you pick a mood.
                val d = (state.currentPage + state.currentPageOffsetFraction - i).coerceIn(-1f, 1f)
                scaleX = 1f - 0.08f * abs(d); scaleY = scaleX
                rotationZ = -d * 1.6f
            }
            Box(turn.press(to = 0.97f, onClick = item.open)) { if (item.wide) FilmCard(item, low) else CoverCard(item, low) }
        }
        val ink = V.ink
        if (items.size > 1) Box(
            Modifier.fillMaxWidth().padding(top = 14.dp).height(7.dp).drawBehind {
                val dot = size.height; val gap = 6.dp.toPx(); val long = 24.dp.toPx()
                var x = (size.width - (dot * (items.size - 1) + long + gap * (items.size - 1))) / 2
                for (i in items.indices) {
                    val on = (1f - abs(state.currentPage + state.currentPageOffsetFraction - i)).coerceIn(0f, 1f)
                    val w = dot + (long - dot) * on
                    drawRoundRect(ink, Offset(x, 0f), Size(w, dot), CornerRadius(dot / 2), alpha = 0.3f + 0.7f * on)
                    x += w + gap
                }
            },
        )
    }
}

/** A video: its whole picture, melting into its own colours, with the title big below. Nothing of the thumbnail is cut off. */
@Composable
private fun FilmCard(h: HeroItem, low: Boolean) {
    val tint = rememberTint(h.image)
    val shape = RoundedCornerShape(30.dp)
    val deep = tint?.deep ?: Color(0xFF26222B)
    Column(Modifier.fillMaxWidth().clip(shape).drawBehind { drawRect(deep) }) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).flies(h.id, h.image, 30.dp)) {
            AsyncImage(
                h.image, null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().drawWithContent { drawContent(); drawRect(Brush.verticalGradient(0.72f to deep.copy(alpha = 0f), 1f to deep)) },
            )
            if (h.live) TimeBadge("LIVE", Modifier.padding(14.dp), live = true)
        }
        Row(Modifier.fillMaxWidth().height(if (low) 84.dp else 112.dp).padding(start = 20.dp, end = 16.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(h.title, style = if (low) Type.cardTitle else Type.hero.copy(fontSize = Type.header.fontSize, lineHeight = Type.header.lineHeight), color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(h.line, style = Type.meta, color = Color(0xD1FFFFFF), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            GoButton(if (low) 44.dp else 52.dp)
        }
    }
}

/** A song or list: its cover, with the name on it. */
@Composable
private fun CoverCard(h: HeroItem, low: Boolean) {
    val corner = 30.dp
    Box(Modifier.fillMaxWidth().aspectRatio(1f).flies(h.id, h.image, corner).clip(RoundedCornerShape(corner)).background(V.chip)) {
        AsyncImage(
            h.image, null, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().drawWithContent { drawContent(); drawRect(Brush.verticalGradient(0.4f to Color.Transparent, 1f to Color(0xCC000000))) },
        )
        if (h.label.isNotBlank()) Text(h.label, style = Type.meta.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), color = Color.White, maxLines = 1, modifier = Modifier.padding(14.dp).clip(RoundedCornerShape(50)).background(Color(0x73000000)).padding(horizontal = 11.dp, vertical = 5.dp))
        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 20.dp, end = 16.dp, bottom = 18.dp), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(h.title, style = if (low) Type.cardTitle else Type.hero, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (h.line.isNotBlank()) Text(h.line, style = Type.meta, color = Color(0xD1FFFFFF), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            GoButton(if (low) 40.dp else 52.dp)
        }
    }
}

@Composable
private fun GoButton(size: Dp) = Box(Modifier.size(size).clip(CircleShape).background(Color(0xF0FFFFFF)), contentAlignment = Alignment.Center) {
    Icon(Icons.Rounded.PlayArrow, null, tint = Color(0xFF141116), modifier = Modifier.size(size * 0.56f))
}

/** The same place while Home loads. */
@Composable
fun HeroSkeleton(cover: Boolean) {
    val cfg = LocalConfiguration.current
    val light = rememberShimmer(V.chip, V.line).block
    val roomy = wideScreen
    Row(Modifier.fillMaxWidth().padding(horizontal = if (roomy) 16.dp else 32.dp), horizontalArrangement = Arrangement.spacedBy(14.dp, if (roomy) Alignment.Start else Alignment.CenterHorizontally)) {
        repeat(if (roomy) 2 else 1) {
            val w = if (cover) minOf(280, (cfg.screenHeightDp * 0.38f).toInt()).dp else if (roomy) minOf(400, cfg.screenHeightDp * 3 / 5).dp else 330.dp
            Box(Modifier.weight(1f, fill = false).width(w).aspectRatio(if (cover) 1f else 1.12f).clip(RoundedCornerShape(30.dp)).then(light))
        }
    }
}

@Composable
fun rememberHero(size: Int): PagerState { val n = androidx.compose.runtime.rememberUpdatedState(size); return rememberPagerState { n.value } }

// ---- Pictures ahead of the finger ------------------------------------------------------------------

/** Gets the next pictures of a list before they scroll in, so cards don't come up grey. */
@Composable
fun PicturesAhead(list: LazyListState, pictures: List<String>, width: Dp = 400.dp) {
    val context = LocalContext.current
    val px = with(androidx.compose.ui.platform.LocalDensity.current) { width.roundToPx() }
    LaunchedEffect(list, pictures) {
        val asked = HashSet<String>()
        snapshotFlow { list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }.collect { last ->
            pictures.drop(last).take(8).forEach { url ->
                if (url.isNotBlank() && asked.add(url)) SingletonImageLoader.get(context).enqueue(ImageRequest.Builder(context).data(url).size(px, px * 9 / 16).scale(coil3.size.Scale.FILL).build())
            }
        }
    }
}

// ---- The wave ---------------------------------------------------------------------------------------

/** Where you are in a song, as a wave. Its shape belongs to the song but is drawn, not measured. Tap or drag to go somewhere. */
@Composable
fun WaveBar(id: String, place: Place, onSeek: (Long) -> Unit, modifier: Modifier = Modifier, height: Dp = 50.dp) {
    var drag by remember { mutableStateOf<Float?>(null) }
    val grab = animateFloatAsState(if (drag != null) 1f else 0f, spring(dampingRatio = 0.6f, stiffness = 700f), label = "grab")
    val ink = V.ink
    val shape = remember(id) { waveOf(id) }
    val exo = VidsApp.app.player.exo
    Box(
        modifier.fillMaxWidth().height(height).semantics {
            contentDescription = "Seek"
            progressBarRangeInfo = ProgressBarRangeInfo(if (place.dur > 0) (place.pos.toFloat() / place.dur).coerceIn(0f, 1f) else 0f, 0f..1f)
            setProgress { f -> if (place.dur > 0) onSeek((f * place.dur).toLong()); place.dur > 0 }
        }.pointerInput(id) { detectTapGestures { o -> if (exo.duration > 0) onSeek(((o.x / size.width).coerceIn(0f, 1f) * exo.duration).toLong()) } }
            .pointerInput(id) {
                detectHorizontalDragGestures(
                    onDragStart = { o -> drag = (o.x / size.width).coerceIn(0f, 1f) },
                    onDragEnd = { drag?.let { if (exo.duration > 0) onSeek((it * exo.duration).toLong()) }; drag = null },
                    onDragCancel = { drag = null },
                ) { c, _ -> c.consume(); drag = (c.position.x / size.width).coerceIn(0f, 1f) }
            }.drawBehind {
                val step = 5.dp.toPx(); val w = 3.dp.toPx()
                val n = (size.width / step).toInt().coerceAtLeast(1)
                val gap = (size.width - w) / (n - 1).coerceAtLeast(1)
                val here = (drag ?: if (place.dur > 0) (place.pos.toFloat() / place.dur).coerceIn(0f, 1f) else 0f) * n
                val loaded = if (place.dur > 0) place.buffered.toFloat() / place.dur * n else 0f
                for (i in 0 until n) {
                    // Around the finger the wave swells a little.
                    val near = if (grab.value > 0f) (1f - abs(i - here) / 6f).coerceIn(0f, 1f) * grab.value * 0.3f else 0f
                    val h = size.height * (shape[i % shape.size] * 0.8f + near).coerceAtMost(1f)
                    val full = (here - i).coerceIn(0f, 1f)
                    val quiet = if (i < loaded) 0.34f else 0.2f
                    drawRoundRect(ink, Offset(i * gap, (size.height - h) / 2), Size(w, h), CornerRadius(w / 2), alpha = quiet + (1f - quiet) * full)
                }
            },
    )
}

/** A song's own wave, always the same one: made from its id, not measured from the sound. */
internal fun waveOf(id: String): FloatArray {
    val r = java.util.Random(id.hashCode().toLong())
    val a = r.nextFloat() * 6f; val b = 0.35f + r.nextFloat() * 0.3f
    return FloatArray(96) { i -> (0.18f + 0.55f * abs(sin(i * b + a) * sin(i * 0.17f + a * 2)) + 0.27f * r.nextFloat()).coerceIn(0.12f, 1f) }
}
