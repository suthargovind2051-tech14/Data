package com.keval.vids.wear

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material.icons.rounded.WatchLater
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.wear.compose.foundation.BasicSwipeToDismissBox
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.ScalingLazyListScope
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.foundation.rememberSwipeToDismissBoxState
import coil3.compose.AsyncImage
import com.keval.music.core.Lyrics
import com.keval.music.core.vids.Video
import com.keval.music.core.watch.ListAsk
import com.keval.music.core.watch.Sleep
import com.keval.music.core.watch.Vtt
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt

/** What the screens need from the watch itself. */
interface Host {
    /** Asks what to look for; [got] has the words. */
    fun listen(got: (String) -> Unit)
    fun connectBuds()
    fun joinWifi()
    fun awake(on: Boolean)
    fun leave()
}

sealed interface Page {
    data object Start : Page
    data class Home(val video: Boolean) : Page
    data class Songs(val id: String, val title: String) : Page
    data class Films(val id: String, val title: String) : Page
    data class Found(val words: String, val video: Boolean) : Page
    data object Now : Page
    data object Volume : Page
    data object More : Page
    data object Next : Page
    data object Lyrics : Page
    data object Sleep : Page
    data object PlayOn : Page
    data object Tvs : Page
}
const val LIKED = "liked"; const val RECENT = "recent"; const val OWN = "own"; const val STOPPED = "stopped"; const val LATER = "later"

class Nav {
    val stack = mutableStateListOf<Page>(Page.Start)
    val now get() = stack.last()
    fun go(p: Page) { if (now != p) stack += p }
    fun back(): Boolean { if (stack.size < 2) return false; stack.removeAt(stack.lastIndex); return true }
    /** Something was picked: the player opens over the list it was picked in. */
    fun player() { while (stack.last() in listOf(Page.More, Page.Next, Page.PlayOn, Page.Tvs, Page.Volume, Page.Sleep, Page.Lyrics) && stack.size > 1) stack.removeAt(stack.lastIndex); go(Page.Now) }
    fun home(video: Boolean) { stack.clear(); stack += Page.Start; stack += Page.Home(video) }
}

/** The whole app. Everything is drawn for a screen of 225 and made to fit others. */
@Composable
fun App(deck: Deck, nav: Nav, host: Host, dim: Boolean, seen: Boolean) {
    val d = LocalDensity.current
    val wide = LocalConfiguration.current.let { minOf(it.screenWidthDp, it.screenHeightDp) }
    CompositionLocalProvider(LocalDensity provides Density(d.density * wide / 225f, d.fontScale.coerceAtMost(1.15f))) {
        val s by deck.state.collectAsState()
        val trouble by deck.trouble.collectAsState()
        // The picture is only loaded while someone sees it.
        val film = nav.now == Page.Now && !s.song && s.out == Out.WATCH && trouble == null
        LaunchedEffect(film, dim, seen, s.video?.id) { deck.player.picture(film && !dim && seen) }
        LaunchedEffect(film && s.playing) { host.awake(film && s.playing) }
        // Round the edge of the glass with a finger: louder clockwise, as with a bezel that turns.
        var loud by remember { mutableIntStateOf(0) }
        // Where the finger has it: it moves with the finger, the volume itself in whole steps.
        var level by remember { mutableFloatStateOf(-1f) }
        var sent by remember { mutableIntStateOf(0) }
        val tick = rememberTick(); val inner = with(LocalDensity.current) { EDGE.toPx() }
        LaunchedEffect(loud) { if (loud > 0) { delay(1_300); loud = 0; level = -1f } }
        val edge = Modifier.turns(EDGE, 200.dp, edge = true, begin = {
            val now = deck.state.value
            ((nav.now == Page.Now || nav.now == Page.Volume) && deck.trouble.value == null && !dim && now.video != null && now.out != Out.TV && now.volumeMax > 0).also { if (it) { if (level < 0) { level = now.volume.toFloat(); sent = now.volume }; loud++ } }
        }, turn = { by, out ->
            level = Turn.louder(level, by, deck.state.value.volumeMax, out, inner); loud++
            val n = level.roundToInt() - sent
            if (n != 0) { deck.volume(n); sent += n; tick() }
        }, end = { loud++ })
        Box(Modifier.fillMaxSize().background(Color.Black).then(edge)) {
            val t = trouble
            if (dim) Dim(s) else {
                val swipe = rememberSwipeToDismissBoxState()
                val back = { if (deck.trouble.value != null) deck.leaveTrouble() else if (!nav.back()) host.leave() }
                BackHandler(onBack = back)
                val top: Any = t ?: nav.now
                BasicSwipeToDismissBox(onDismissed = back, state = swipe, backgroundKey = if (t != null) nav.now else nav.stack.getOrNull(nav.stack.lastIndex - 1) ?: "out", contentKey = top) { behind ->
                    val p: Any? = if (!behind) top else if (t != null) nav.now else nav.stack.getOrNull(nav.stack.lastIndex - 1)
                    Box(Modifier.fillMaxSize().background(Color.Black)) {
                        when (p) { is Trouble -> TroubleScreen(p, deck, nav, host); is Page -> PageOf(p, s, deck, nav, host, behind); else -> Unit }
                    }
                }
                if (loud > 0 && level >= 0 && nav.now != Page.Volume) Loudness(s, level)
            }
        }
    }
}

@Composable
private fun PageOf(p: Page, s: Playing, deck: Deck, nav: Nav, host: Host, behind: Boolean) {
    when (p) {
        Page.Start -> Start(s, nav, deck::music)
        is Page.Home -> Home(p, s, deck, nav, host)
        is Page.Songs -> Songs(p, s, deck, nav)
        is Page.Films -> Films(p, s, deck, nav)
        is Page.Found -> Found(p, s, deck, nav, host)
        Page.Now -> if (!s.song && s.out == Out.WATCH) Film(s, deck, nav, behind) else Song(s, deck, nav)
        Page.Volume -> Volume(s, deck)
        Page.More -> More(s, deck, nav)
        Page.Next -> Next(s, deck, nav)
        Page.Lyrics -> LyricsPage(s, deck)
        Page.Sleep -> SleepPage(s, deck, nav)
        Page.PlayOn -> PlayOn(s, deck, nav, host)
        Page.Tvs -> Tvs(s, deck, nav)
    }
}

/** How far from the middle the edge begins: a strip a thumb finds without looking. */
private val EDGE = 70.dp

/** The volume over what's there, while a finger goes round the edge. */
@Composable
private fun Loudness(s: Playing, level: Float) {
    val tint = rememberTint(s.video); val part = if (s.volumeMax > 0) level / s.volumeMax else 0f; val shown = level.roundToInt()
    Box(Modifier.fillMaxSize().semantics { contentDescription = "Volume $shown" }.drawBehind {
        val w = 7.dp.toPx(); val o = Offset(w, w); val z = Size(size.width - 2 * w, size.height - 2 * w)
        drawArc(Color(0xB0000000), 0f, 360f, false, o, z, style = Stroke(w * 2.4f))
        drawArc(Color(0x40FFFFFF), 120f, 300f, false, o, z, style = Stroke(w, cap = StrokeCap.Round))
        if (part > 0) drawArc(if (s.song) light(tint) else C.red, 120f, 300f * part, false, o, z, style = Stroke(w, cap = StrokeCap.Round))
    }, Alignment.BottomCenter) {
        Row(Modifier.padding(bottom = 9.dp).size(112.dp, 46.dp).clip(CircleShape).background(Color(0xFF17141B)), Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
            Icon(Icons.AutoMirrored.Rounded.VolumeUp, 20); Words("$shown", 17.sp, weight = FontWeight.SemiBold)
        }
    }
}

private fun clock(ms: Long): String { val s = (ms + 500) / 1000; return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60) }
/** "2:04" and "+1:17": where you'd go, and how far that is. */
internal fun gone(part: Float, from: Long, length: Long): Pair<String, String> { val to = (part * length).toLong(); return clock(to) to (if (to < from) "-" else "+") + clock(abs(to - from)) }

/** The running clock, once a second while [on]. */
@Composable
private fun rememberClock(on: Boolean, every: Long = 1_000): Long {
    var t by remember { mutableLongStateOf(android.os.SystemClock.elapsedRealtime()) }
    LaunchedEffect(on) { t = android.os.SystemClock.elapsedRealtime(); while (on) { delay(every); t = android.os.SystemClock.elapsedRealtime() } }
    return if (on) t else android.os.SystemClock.elapsedRealtime()
}

/** Turning the rim: once per notch. */
@Composable
private fun Modifier.rim(turn: (Int) -> Unit): Modifier {
    val f = remember { FocusRequester() }
    var sum by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) { runCatching { f.requestFocus() } }
    return onRotaryScrollEvent { e ->
        if (sum != 0f && (sum > 0) != (e.verticalScrollPixels > 0)) sum = 0f
        sum += e.verticalScrollPixels
        if (abs(sum) >= 40f) { turn(if (sum > 0) 1 else -1); sum = 0f }
        true
    }.focusRequester(f).focusable()
}

private fun where(s: Playing) = if (s.out == Out.TV) Icons.Rounded.Tv to s.tv.ifBlank { "TV" } else if (s.out == Out.PHONE) Icons.Rounded.Smartphone to "Phone" else if (s.buds) Icons.Rounded.Watch to "Watch, earbuds" else Icons.Rounded.Watch to "Watch speaker"

// ---- Start ----

@Composable
private fun Start(s: Playing, nav: Nav, last: () -> Boolean) = Box(Modifier.fillMaxSize()) {
    @Composable fun BoxScope.half(side: Alignment, colours: List<Color>, icon: ImageVector, ink: Color, t: String, pad: PaddingValues, go: () -> Unit) =
        Column(Modifier.align(side).width(112.3.dp).fillMaxHeight().press(onClick = go).background(Brush.linearGradient(colours)).padding(pad), Arrangement.spacedBy(8.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            Box(Modifier.size(58.dp).clip(CircleShape).background(Color.White), Alignment.Center) { Icon(icon, 36, color = ink) }
            Words(t, 18.sp, weight = FontWeight.SemiBold)
        }
    half(Alignment.CenterStart, listOf(Color(0xFFFF4A3D), Color(0xFFB00D2A), Color(0xFF3A0510)), Icons.Rounded.PlayArrow, Color(0xFFB00D2A), "Video", PaddingValues(start = 14.dp)) { nav.go(Page.Home(true)) }
    half(Alignment.CenterEnd, listOf(Color(0xFFC25CFF), Color(0xFFD13B8D), Color(0xFF43103C)), Icons.Rounded.MusicNote, Color(0xFFA02C80), "Music", PaddingValues(end = 14.dp)) { nav.go(Page.Home(false)); if (last()) nav.go(Page.Now) }
    if (s.video != null) Row(
        Modifier.align(Alignment.BottomCenter).padding(bottom = 9.dp).press(label = "Open what plays: ${s.video.title}") { nav.go(Page.Now) }.size(112.dp, 48.dp).clip(CircleShape).background(C.bg),
        Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
    ) { Cover(s.video, 30); Words(if (s.playing) "Playing" else "Paused", 13.sp, weight = FontWeight.SemiBold) }
}

// ---- The player ----

@Composable
private fun BoxScope.Source(s: Playing, nav: Nav) {
    val (i, t) = where(s)
    Row(Modifier.align(Alignment.TopCenter).size(125.dp, 30.dp).press(label = "Playing on $t. Change") { nav.go(Page.PlayOn) }.padding(top = 8.dp), Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
        Icon(i, 13, color = C.ink2); Words(t, 12.5.sp, color = C.ink2)
    }
}

@Composable
private fun Round(i: ImageVector, label: String, x: Int, y: Int, on: Boolean = false, size: Int = 42, plain: Boolean = false, state: String? = null, go: () -> Unit) =
    Box(Modifier.offset(x.dp, y.dp).size(50.dp, 48.dp).press(label, state, go), Alignment.Center) {
        Box(Modifier.size(size.dp).clip(CircleShape).background(if (on) Color.White else if (plain) Color.Transparent else C.chip), Alignment.Center) { Icon(i, 22, color = if (on) C.bg else C.ink) }
    }

/** The two other places it can play: one tap and it goes on there, from the same second. */
@Composable
private fun Places(s: Playing, deck: Deck, nav: Nav, y: Int, plain: Boolean = false) {
    val all = listOf(Out.WATCH, Out.PHONE, Out.TV).filter { it != s.out }
    all.forEachIndexed { i, o ->
        val x = if (i == 0) 65 else 110
        when (o) {
            Out.WATCH -> Round(Icons.Rounded.Watch, "Play on watch", x, y, plain = plain, size = 38) { deck.moveTo(o) }
            Out.PHONE -> Round(Icons.Rounded.Smartphone, "Play on phone", x, y, plain = plain, size = 38) { deck.moveTo(o) }
            // Your own files can't go to the TV, which plays from YouTube.
            Out.TV -> if (s.video?.own != true) Round(Icons.Rounded.Tv, "Play on TV", x, y, plain = plain, size = 38) { nav.go(Page.Tvs) }
        }
    }
}

@Composable
private fun Song(s: Playing, deck: Deck, nav: Nav) {
    val v = s.video
    val tint = rememberTint(v)
    val t = rememberClock(s.playing)
    // Where the finger took the ring, and where it was before: one whole turn is the whole song.
    var pull by remember(v?.id) { mutableStateOf<Float?>(null) }
    var was by remember { mutableLongStateOf(0L) }
    val tick = rememberTick()
    val ringed = Modifier.turns(27.dp, 55.dp, lift = 1.dp, begin = { if (s.durMs <= 0 || v == null) false else { was = s.now(); pull = s.part(); tick(); true } },
        turn = { d, _ -> pull?.let { p -> val n = (p + d / 360f).coerceIn(0f, 1f); if ((n * 40).toInt() != (p * 40).toInt()) tick(); pull = n } },
        end = { ok -> pull?.let { if (ok) deck.seekTo((it * s.durMs).toLong()) }; pull = null })
    Box(Modifier.fillMaxSize().aura(tint).rim { if (s.out != Out.TV) { deck.volume(it); nav.go(Page.Volume) } }.then(ringed)) {
        Source(s, nav)
        if (v == null) { Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) { Words("Nothing plays", 17.sp, weight = FontWeight.SemiBold); Box(Modifier.padding(top = 10.dp)) { Pill("Browse") { nav.home(false) } } }; return@Box }
        Column(Modifier.align(Alignment.TopCenter).padding(top = 29.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Words(v.title, 16.sp, Modifier.width(150.dp).basicMarquee(iterations = 2), weight = FontWeight.SemiBold, align = TextAlign.Center)
            Words(v.channel, 13.sp, Modifier.width(168.dp), color = C.ink2, align = TextAlign.Center)
        }
        Box(Modifier.offset(10.dp, 83.dp).size(56.dp, 58.dp).press(if (s.song) "Previous song" else "Back 10 seconds") { if (s.song) deck.previous() else deck.seekBy(-10_000) }, Alignment.Center) { Icon(if (s.song) Icons.Rounded.SkipPrevious else Icons.Rounded.Replay10, 36) }
        Box(Modifier.offset(159.dp, 83.dp).size(56.dp, 58.dp).press(if (s.song) "Next song" else "Forward 10 seconds") { if (s.song) deck.next() else deck.seekBy(10_000) }, Alignment.Center) { Icon(if (s.song) Icons.Rounded.SkipNext else Icons.Rounded.Forward10, 36) }
        val part = pull ?: s.part(t); val held = pull != null; val ring = if (s.song) light(tint) else C.red
        Box(Modifier.offset(70.dp, 69.dp).size(85.dp).press(if (s.playing) "Pause" else "Play") { deck.toggle() }.drawBehind {
            val w = (if (held) 6.dp else 4.dp).toPx(); val o = Offset(w / 2 + 1, w / 2 + 1); val z = Size(size.width - w - 2, size.height - w - 2)
            drawArc(Color(0x38FFFFFF), 0f, 360f, false, o, z, style = Stroke(w))
            if (s.loading) drawArc(ring, (t % 1_000) * .36f - 90f, 70f, false, o, z, style = Stroke(w, cap = StrokeCap.Round))
            else if (part > 0) drawArc(ring, -90f, 360f * part, false, o, z, style = Stroke(w, cap = StrokeCap.Round))
            // A bead to take hold of.
            if (s.durMs > 0 && (!s.loading || held)) { val a = (part * 360f - 90f) * Math.PI.toFloat() / 180f; drawCircle(Color.White, (if (held) 6.5f else 4f).dp.toPx(), center + Offset(kotlin.math.cos(a), kotlin.math.sin(a)) * (z.width / 2)) }
        }, Alignment.Center) {
            Cover(v, 71); Box(Modifier.size(71.dp).clip(CircleShape).background(Color(if (held) 0xC8000000 else 0x6B000000)), Alignment.Center) {
                val p = pull
                if (p != null) Column(horizontalAlignment = Alignment.CenterHorizontally) { val (to, by) = gone(p, was, s.durMs); Words(to, 20.sp, weight = FontWeight.Bold); Words(by, 12.sp, color = ring) }
                else Icon(if (s.playing || s.loading) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, 38) }
        }
        // The TV keeps its own volume.
        if (!s.song && s.out != Out.TV) Round(Icons.AutoMirrored.Rounded.VolumeUp, "Volume", 28, 151) { nav.go(Page.Volume) }
        else if (!v.own) Round(Icons.Rounded.ThumbUp, "Like", 28, 151, s.liked, state = if (s.liked) "On" else "Off") { deck.like() }
        Places(s, deck, nav, 171)
        Round(Icons.Rounded.MoreHoriz, "More", 147, 151) { nav.go(Page.More) }
    }
}

@Composable
private fun Film(s: Playing, deck: Deck, nav: Nav, behind: Boolean) {
    var buttons by remember { mutableStateOf(true) }
    var fill by remember { mutableStateOf(false) }
    var pull by remember(s.video?.id) { mutableStateOf<Float?>(null) }
    var was by remember { mutableLongStateOf(0L) }
    LaunchedEffect(buttons, s.playing, pull != null) { if (buttons && s.playing && pull == null) { delay(5_000); buttons = false } }
    val t = rememberClock(s.playing, 500)
    Box(Modifier.fillMaxSize().background(Color.Black).rim { deck.volume(it); nav.go(Page.Volume) }, Alignment.Center) {
        val high = if (fill) 225f else 225f / s.shape.coerceAtLeast(1f)
        if (!behind) Picture(deck, Modifier.requiredSize((high * s.shape).dp, high.dp))
        if (behind || !s.pictured) s.video?.let { AsyncImage(it.cover(480), null, Modifier.requiredSize((high * s.shape).dp, high.dp), contentScale = ContentScale.Crop) }
        Box(Modifier.fillMaxSize().press(if (buttons) "Hide buttons" else "Show buttons") { buttons = !buttons })
        val said = if (s.captions) Vtt.at(s.line, s.now(t)) else ""
        if (said.isNotBlank() && !buttons) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = if (fill) 40.dp else 26.dp).width(150.dp), Alignment.BottomCenter) { Words(said, 13.sp, Modifier.background(Color(0xA6000000)).padding(horizontal = 4.dp), lines = 3, align = TextAlign.Center) }
        if (s.loading && !buttons) Words("Loading", 14.sp, Modifier.background(Color(0xA6000000), CircleShape).padding(horizontal = 12.dp, vertical = 6.dp))
        if (buttons) Box(Modifier.fillMaxSize().drawBehind { drawRect(Brush.radialGradient(listOf(Color(0x66000000), Color(0xBB000000)))) }) {
            Source(s, nav)
            Words(s.video?.title.orEmpty(), 14.sp, Modifier.align(Alignment.TopCenter).padding(top = 30.dp).width(145.dp), weight = FontWeight.SemiBold, align = TextAlign.Center)
            Box(Modifier.offset(10.dp, 83.dp).size(56.dp, 58.dp).press("Back 10 seconds") { deck.seekBy(-10_000) }, Alignment.Center) { Icon(Icons.Rounded.Replay10, 34) }
            Box(Modifier.offset(80.dp, 80.dp).size(65.dp).press(if (s.playing) "Pause" else "Play") { deck.toggle() }.clip(CircleShape).background(Color(0xA6000000)), Alignment.Center) {
                val p = pull
                if (p != null) Column(horizontalAlignment = Alignment.CenterHorizontally) { val (to, by) = gone(p, was, s.durMs); Words(to, if (s.durMs >= 3_600_000) 14.sp else 18.sp, weight = FontWeight.Bold); Words(by, 11.sp, color = C.ink2) }
                else if (s.loading) Words("Loading", 13.sp) else Icon(if (s.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, 40)
            }
            Box(Modifier.offset(159.dp, 83.dp).size(56.dp, 58.dp).press("Forward 10 seconds") { deck.seekBy(10_000) }, Alignment.Center) { Icon(Icons.Rounded.Forward10, 34) }
            Round(if (fill) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen, if (fill) "Whole picture" else "Fill the screen", 28, 158, plain = true) { fill = !fill }
            Places(s, deck, nav, 173, plain = true)
            Round(Icons.Rounded.MoreHoriz, "More", 147, 158, plain = true) { nav.go(Page.More) }
            // Over the buttons, so that a thumb on the line is never a tap on one of them.
            Box(Modifier.offset(30.dp, 142.dp).size(165.dp, 26.dp).semantics { contentDescription = "Place in the video" }
                .pulls(10.dp, begin = { if (s.durMs <= 0) false else { was = s.now(); true } }, move = { pull = it }, end = { ok -> pull?.let { if (ok) deck.seekTo((it * s.durMs).toLong()) }; pull = null })
                .drawBehind {
                    val part = pull ?: s.part(t); val x0 = 10.dp.toPx(); val long = size.width - 2 * x0; val h = (if (pull != null) 7.dp else 4.dp).toPx(); val y = size.height / 2
                    drawLine(Color(0x4DFFFFFF), Offset(x0, y), Offset(x0 + long, y), h, StrokeCap.Round)
                    if (part > 0) drawLine(C.red, Offset(x0, y), Offset(x0 + long * part, y), h, StrokeCap.Round)
                    if (s.durMs > 0) drawCircle(Color.White, (if (pull != null) 7.dp else 4.5.dp).toPx(), Offset(x0 + long * part, y))
                })
        }
    }
}

/** Off only where a video can't be drawn, as in pictures of the screens. */
val LocalFilm = androidx.compose.runtime.staticCompositionLocalOf { true }

/** The video itself. Seen working on a real watch in 1.0.1. */
@Composable
private fun Picture(deck: Deck, modifier: Modifier) {
    if (!LocalFilm.current) return
    AndroidView({ c -> android.view.SurfaceView(c).also { deck.player.exo.setVideoSurfaceView(it) } }, modifier, onRelease = { deck.player.exo.clearVideoSurfaceView(it) })
}

@Composable
private fun Volume(s: Playing, deck: Deck) {
    val tint = rememberTint(s.video)
    val part = if (s.volumeMax > 0) s.volume / s.volumeMax.toFloat() else 0f
    Box(Modifier.fillMaxSize().aura(if (s.song) tint else C.bg).rim(deck::volume).drawBehind {
        val w = 6.dp.toPx(); val o = Offset(w, w); val z = Size(size.width - 2 * w, size.height - 2 * w)
        drawArc(Color(0x2EFFFFFF), 120f, 300f, false, o, z, style = Stroke(w, cap = StrokeCap.Round))
        if (part > 0) drawArc(if (s.song) light(tint) else C.red, 120f, 300f * part, false, o, z, style = Stroke(w, cap = StrokeCap.Round))
    }, Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Words("Volume", 14.sp, color = C.ink2)
            Words("${s.volume}", 54.sp, weight = FontWeight.SemiBold, line = 1f)
            val (i, t) = where(s)
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) { Icon(i, 15); Words(t, 14.sp) }
        }
        @Composable fun key(i: ImageVector, label: String, side: Alignment, step: Int) =
            Box(Modifier.align(side).padding(horizontal = 15.dp).press(label) { deck.volume(step) }.size(52.dp, 56.dp).clip(CircleShape).background(C.chip), Alignment.Center) { Icon(i, 24) }
        key(Icons.Rounded.Remove, "Quieter", Alignment.CenterStart, -1)
        key(Icons.Rounded.Add, "Louder", Alignment.CenterEnd, 1)
    }
}

// ---- Lists ----

@Composable
private fun Rows(tint: Color, video: Boolean, title: String = "", content: ScalingLazyListScope.() -> Unit) {
    val state = rememberScalingLazyListState(0)
    ScalingLazyColumn(
        Modifier.fillMaxSize().then(if (video) Modifier.background(Color.Black) else Modifier.aura(tint)), state,
        contentPadding = PaddingValues(start = 17.dp, end = 17.dp, top = 22.dp, bottom = 64.dp), verticalArrangement = Arrangement.spacedBy(5.dp), autoCentering = null,
    ) {
        if (title.isNotBlank()) item { Words(title, 16.sp, Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 6.dp, bottom = 4.dp), weight = FontWeight.SemiBold, lines = 2, align = TextAlign.Center) }
        content()
    }
}
private fun ScalingLazyListScope.say(t: String) = item { Words(t, 13.sp, Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp), color = C.ink2, lines = 6, align = TextAlign.Center, line = 1.3f) }

private fun ScalingLazyListScope.plays(s: Playing, l: List<Video>, wide: Boolean, open: (Video) -> Unit) =
    items(l, key = { it.id }) { v -> Line(v.title, v.channel, video = v, wide = wide, live = s.playing && s.video?.id == v.id) { open(v) } }

@Composable
private fun Home(p: Page.Home, s: Playing, deck: Deck, nav: Nav, host: Host) {
    val k by deck.kept.collectAsState()
    val tint = rememberTint(s.video?.takeIf { s.song })
    val videoTint = rememberTint(s.video)
    Rows(tint, p.video) {
        item {
            Row(Modifier.size(150.dp, 48.dp).clip(CircleShape).background(Color(0x20FFFFFF)).padding(4.dp)) {
                @Composable fun side(t: String, video: Boolean) = Box(
                    Modifier.weight(1f).fillMaxHeight().press(state = if (p.video == video) "Selected" else null) { nav.home(video) }.clip(CircleShape).background(if (p.video != video) Brush.linearGradient(listOf(Color.Transparent, Color.Transparent)) else if (video) C.video else C.music),
                    Alignment.Center,
                ) { Words(t, 14.sp, color = if (p.video == video) Color.White else C.ink2, weight = FontWeight.SemiBold) }
                side("Video", true); side("Music", false)
            }
        }
        val v = s.video
        // Each side goes on with its own: after a song, Video still has the last video.
        val other = if (v != null && s.song == p.video || v == null) (if (p.video) deck.lastFilm() else deck.lastSong()) else null
        if (other != null) item { Line(other.video.title, if (p.video) "Last video" else "Last song", video = other.video, wide = p.video, tint = if (p.video) C.bg else tint) { if (deck.goOnWith(p.video)) nav.go(Page.Now) } }
        else if (v != null && s.song != p.video) item { Line(v.title, if (s.playing) "Playing now" else "Paused", video = v, wide = !s.song, tint = if (s.song) tint else videoTint, live = s.playing) { nav.go(Page.Now) } }
        item { Line("Search by voice", icon = Icons.Rounded.Mic) { host.listen { nav.go(Page.Found(it, p.video)) } } }
        if (k.lists.at == 0L) say("Open Duet on your phone once, near the watch, to copy your lists here.")
        fun count(n: Int, one: String, many: String) = if (n == 0) "Empty" else if (n == 1) "1 $one" else "$n $many"
        if (p.video) {
            item { Line("Continue watching", count(k.lists.stopped.size, "video", "videos"), icon = Icons.Rounded.History) { nav.go(Page.Films(STOPPED, "Continue watching")) } }
            item { Line("Watch later", count(k.lists.later.size, "video", "videos"), icon = Icons.Rounded.WatchLater) { nav.go(Page.Films(LATER, "Watch later")) } }
            item { Line("Subscriptions", "New videos", icon = Icons.Rounded.Subscriptions) { nav.go(Page.Films(ListAsk.SUBSCRIPTIONS, "Subscriptions")) } }
        } else {
            item { Line("Liked songs", count(k.lists.liked.size, "song", "songs"), icon = Icons.Rounded.ThumbUp) { nav.go(Page.Songs(LIKED, "Liked songs")) } }
            item { Line("Recent", count(k.lists.recent.size, "song", "songs"), icon = Icons.Rounded.History) { nav.go(Page.Songs(RECENT, "Recent")) } }
            if (deck.canMix) item { Line("Your mix", "Songs like yours", icon = Icons.Rounded.AutoAwesome) { deck.mix(); nav.player() } }
            item { Line("On this watch", count(k.files.size, "song", "songs"), icon = Icons.Rounded.Watch) { nav.go(Page.Songs(OWN, "On this watch")) } }
        }
        items(k.lists.playlists, key = { it.id }) { l -> Line(l.title, if (l.count > 0) count(l.count.toInt(), if (p.video) "video" else "song", if (p.video) "videos" else "songs") else "Playlist", video = Video("", l.title, thumb = l.thumb.ifBlank { Store.NO_ART }), wide = true) { nav.go(if (p.video) Page.Films(l.id, l.title) else Page.Songs(l.id, l.title)) } }
    }
}

/** A list by its id: one that's kept here, or one that has to be fetched. */
@Composable
private fun rememberList(id: String, deck: Deck): Got {
    val k by deck.kept.collectAsState()
    when (id) {
        LIKED -> return Got.Songs(k.lists.liked)
        RECENT -> return Got.Songs(k.lists.recent)
        LATER -> return Got.Songs(k.lists.later)
        STOPPED -> return Got.Songs(k.lists.stopped.map { it.video })
        OWN -> return Got.Songs(remember(k.files) { deck.own() })
    }
    var got by remember(id) { mutableStateOf<Got>(Got.Wait) }
    LaunchedEffect(id) { got = deck.list(id) }
    return got
}

private fun ScalingLazyListScope.missing(g: Got) {
    when (g) {
        Got.Wait -> say("Loading")
        is Got.No -> say(when (g.trouble) {
            Trouble.NO_NET -> "No internet here. This list opens when there is."
            Trouble.REFUSED -> "YouTube refused this for now. Try again later."
            else -> "Nothing came back. Try again with your phone near."
        })
        is Got.Songs -> Unit
    }
}

@Composable
private fun Songs(p: Page.Songs, s: Playing, deck: Deck, nav: Nav) {
    val g = rememberList(p.id, deck)
    Rows(rememberTint(s.video?.takeIf { s.song }), false, p.title) {
        missing(g)
        val l = (g as? Got.Songs)?.list ?: return@Rows
        if (l.isEmpty()) say(if (p.id == OWN) "To copy your own music files here, open Songs on this device in Duet on your phone." else "Nothing here yet.")
        else {
            item { Line("Shuffle all", icon = Icons.Rounded.Shuffle, on = true) { val m = l.shuffled(); deck.open(m[0], m, p.title, true); nav.player() } }
            plays(s, l, false) { deck.open(it, l, p.title, true); nav.player() }
            if (p.id == OWN) say("Your own music files. No phone or internet needed.")
        }
    }
}

@Composable
private fun Films(p: Page.Films, s: Playing, deck: Deck, nav: Nav) {
    val g = rememberList(p.id, deck)
    Rows(C.plain, true, p.title) {
        missing(g)
        val l = (g as? Got.Songs)?.list ?: return@Rows
        if (l.isEmpty()) say("Nothing here yet.")
        plays(s, l, true) { deck.open(it, l, p.title, false); nav.player() }
    }
}

@Composable
private fun Found(p: Page.Found, s: Playing, deck: Deck, nav: Nav, host: Host) {
    var g by remember(p) { mutableStateOf<Got>(Got.Wait) }
    LaunchedEffect(p) { g = deck.find(p.words, p.video) }
    Rows(rememberTint(s.video?.takeIf { s.song }), p.video, "“${p.words}”") {
        when (val r = g) {
            Got.Wait -> say("Searching")
            is Got.No -> say(when (r.trouble) { Trouble.NO_NET -> "No internet here. Your own songs still play."; Trouble.REFUSED -> "YouTube refused this for now. Try again later."; null -> "Nothing found."; else -> "The search didn't work. Try again." })
            is Got.Songs -> plays(s, r.list, p.video) { deck.open(it, listOf(it), "", !p.video); nav.player() }
        }
        item { Line("Say it again", icon = Icons.Rounded.Mic) { host.listen { w -> nav.back(); nav.go(Page.Found(w, p.video)) } } }
    }
}

// ---- What the player's More button leads to ----

@Composable
private fun More(s: Playing, deck: Deck, nav: Nav) {
    val v = s.video ?: return
    fun word(on: Boolean) = if (on) "On" else "Off"
    Rows(rememberTint(v), !s.song, v.title) {
        if (s.song) {
            item { Line("Up next", s.next.firstOrNull()?.title.orEmpty(), icon = Icons.AutoMirrored.Rounded.QueueMusic) { nav.go(Page.Next) } }
            item { Line("Lyrics", icon = Icons.Rounded.Lyrics) { nav.go(Page.Lyrics) } }
            if (s.out != Out.TV) item { Line("Shuffle", s.shuffled?.let(::word) ?: "Mix what's left", icon = Icons.Rounded.Shuffle, on = s.shuffled == true, state = s.shuffled?.let(::word)) { deck.shuffle() } }
            if (s.out != Out.TV) item { Line("Repeat song", word(s.repeat), icon = Icons.Rounded.Repeat, on = s.repeat, state = word(s.repeat)) { deck.repeat() } }
            if (!v.own && s.out != Out.TV) item { Line("Start radio", "Songs like this one", icon = Icons.Rounded.Radio) { deck.radio(); nav.player() } }
        } else {
            item { Line("Next video", s.next.firstOrNull()?.title.orEmpty(), icon = Icons.Rounded.SkipNext) { deck.next(); nav.player() } }
            if (s.out != Out.TV) item { Line("Captions", word(s.captions), icon = Icons.Rounded.ClosedCaption, on = s.captions, state = word(s.captions)) { deck.captions() } }
            item { Line("Like", word(s.liked), icon = Icons.Rounded.ThumbUp, on = s.liked, state = word(s.liked)) { deck.like() } }
        }
        if (s.out != Out.TV) item { Line("Sleep timer", s.sleep.ifBlank { "Off" }, icon = Icons.Rounded.Bedtime) { nav.go(Page.Sleep) } }
        item { Line("Play on", where(s).second, icon = where(s).first) { nav.go(Page.PlayOn) } }
        if (s.out != Out.TV) item { Line("Volume", "${s.volume}", icon = Icons.AutoMirrored.Rounded.VolumeUp) { nav.go(Page.Volume) } }
        item { Line("Browse", if (s.song) "More songs" else "More videos", icon = if (s.song) Icons.Rounded.MusicNote else Icons.Rounded.Subscriptions) { nav.home(!s.song) } }
        if (v.own && deck.own().any { it.id == v.id }) item { Line("Remove from watch", "Stays on your phone", icon = Icons.Rounded.DeleteOutline) { deck.removeOwn(v.id); nav.home(false) } }
    }
}

@Composable
private fun Next(s: Playing, deck: Deck, nav: Nav) {
    val tint = rememberTint(s.video)
    Rows(tint, !s.song, "Up next") {
        s.video?.let { v -> item { Line(v.title, "Playing now", video = v, wide = !s.song, tint = tint, live = s.playing) { nav.player() } } }
        if (s.next.isEmpty()) say(if (s.video?.own == true) "This is the last one." else "More songs come when this one is nearly over.")
        plays(s, s.next.filter { it.id != s.video?.id }.distinctBy { it.id }.take(40), !s.song) { deck.pick(it); nav.player() }
    }
}

@Composable
private fun SleepPage(s: Playing, deck: Deck, nav: Nav) = Rows(rememberTint(s.video), !s.song, "Sleep timer") {
    items(Sleep.MINUTES + 0) { m -> val w = Sleep.words(m, s.song); Line(w, on = s.sleep == w, state = if (s.sleep == w) "On" else null) { deck.sleep(m); nav.back() } }
    if (s.sleep.isNotBlank()) item { Line("Turn off") { deck.sleep(null); nav.back() } }
}

@Composable
private fun PlayOn(s: Playing, deck: Deck, nav: Nav, host: Host) = Rows(rememberTint(s.video), !s.song, "Play on") {
    item { Line("This watch", if (s.buds) "Your earbuds" else "Watch speaker", icon = Icons.Rounded.Watch, on = s.out == Out.WATCH, state = if (s.out == Out.WATCH) "On" else null) { deck.moveTo(Out.WATCH); nav.player() } }
    item { Line("Phone", if (s.near) "Nearby" else "Out of reach", icon = Icons.Rounded.Smartphone, on = s.out == Out.PHONE, state = if (s.out == Out.PHONE) "On" else null) { deck.moveTo(Out.PHONE); nav.player() } }
    item { Line("TV", if (s.out == Out.TV) s.tv else "With Duet open on it", icon = Icons.Rounded.Tv, on = s.out == Out.TV, state = if (s.out == Out.TV) "On" else null) { nav.go(Page.Tvs) } }
    if (!s.buds) item { Line("Connect earbuds", icon = Icons.Rounded.Headphones) { host.connectBuds() } }
}

/** Finds TVs with Duet open, and types the code of a new one. */
@Composable
private fun Tvs(s: Playing, deck: Deck, nav: Nav) {
    val t by deck.tv.state.collectAsState()
    val l by deck.tv.found.collectAsState()
    DisposableEffect(Unit) { if (!deck.tv.on) deck.tv.look(); onDispose { deck.tv.stopLooking() } }
    var long by remember { mutableStateOf(false) }
    LaunchedEffect(l.isEmpty()) { long = false; if (l.isEmpty()) { delay(9_000); long = true } }
    // The TV you used last needs no second tap.
    LaunchedEffect(l) { if (t == Tv.State.Off) l.firstOrNull { it.name == deck.tv.last }?.let(deck::toTv) }
    val now = t
    if (now is Tv.State.Code) { Code(now.tv.name) { deck.tv.typed(it) }; return }
    Rows(rememberTint(s.video), !s.song, "Play on TV") {
        when (now) {
            is Tv.State.On -> { say("Playing on ${now.tv.name}."); item { Line("Bring it to the watch", icon = Icons.Rounded.Watch, on = true) { deck.moveTo(Out.WATCH); nav.player() } }; item { Line("Let go of the TV", "It plays on there") { deck.leaveTv(); nav.back() } } }
            is Tv.State.Connecting -> say("Connecting to ${now.tv.name}")
            else -> {
                if (now is Tv.State.Failed) say(now.why)
                if (l.isEmpty()) say(if (long) "No TV found. Open Duet on the TV. The watch and the TV need the same Wi-Fi." else "Looking for TVs with Duet open")
                items(l, key = { it.name }) { x -> Line(x.name, icon = Icons.Rounded.Tv) { deck.toTv(x) } }
            }
        }
    }
    // Once it's there, its buttons are what you need.
    var before by remember { mutableStateOf(now is Tv.State.On) }
    LaunchedEffect(now is Tv.State.On) { if (now is Tv.State.On && !before) nav.player(); before = now is Tv.State.On }
}

/** The six digits on the TV. */
@Composable
private fun Code(tv: String, done: (String) -> Unit) {
    var typed by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().background(Color.Black).padding(top = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Words("Code on $tv", 13.sp, Modifier.width(130.dp), color = C.ink2, align = TextAlign.Center)
        Words(typed.padEnd(6, '·').toList().joinToString(" "), 20.sp, Modifier.padding(top = 1.dp, bottom = 2.dp), weight = FontWeight.SemiBold)
        listOf("123", "456", "789", "<0").forEach { r ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(bottom = 3.dp)) {
                r.forEach { k ->
                    Box(Modifier.size(54.dp, 37.dp).press(if (k == '<') "Delete" else null) { if (k == '<') typed = typed.dropLast(1) else if (typed.length < 6) { typed += k; if (typed.length == 6) done(typed) } }.clip(CircleShape).background(C.chip), Alignment.Center) {
                        if (k == '<') Icon(Icons.AutoMirrored.Rounded.Backspace, 18) else Words("$k", 18.sp, weight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun LyricsPage(s: Playing, deck: Deck) {
    val v = s.video ?: return
    var got by remember(v.id) { mutableStateOf<Lyrics?>(null) }
    var done by remember(v.id) { mutableStateOf(false) }
    val letters = deck.kept.collectAsState().value.letters
    LaunchedEffect(v.id, letters) { got = deck.lyrics(v); done = true }
    val l = got
    val tint = rememberTint(v)
    val t = rememberClock(s.playing, 400)
    val both = remember(l) { deck.both(v) }
    if (l != null && !l.isSynced) { Rows(tint, false, v.title) { if (both) item { LettersKey(letters, deck) }; l.plain.lines().forEach { w -> item { Words(w, 15.sp, Modifier.fillMaxWidth(), lines = 6, align = TextAlign.Center) } } }; return }
    Column(Modifier.fillMaxSize().aura(tint).padding(horizontal = 20.dp), Arrangement.spacedBy(9.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        if (l == null) { Words(if (done) "No lyrics for this song" else "Looking for the lyrics", 15.sp, color = C.ink2, lines = 2, align = TextAlign.Center); return@Column }
        val n = l.lineAt(s.now(t) + 200)
        @Composable fun side(i: Int) { val w = l.synced.getOrNull(i)?.text.orEmpty(); if (w.isNotBlank()) Words(w, 15.sp, Modifier.padding(horizontal = 16.dp), color = Color(0x94FFFFFF), weight = FontWeight.Medium, lines = 2, align = TextAlign.Center) }
        if (n > 0) side(n - 1)
        Words(l.synced.getOrNull(n)?.text.orEmpty().ifBlank { "♪" }, 21.sp, weight = FontWeight.SemiBold, lines = 4, align = TextAlign.Center, line = 1.15f)
        side(n + 1)
        if (both) LettersKey(letters, deck)
    }
}

/** The letters the words are in; a tap shows the others. */
@Composable
private fun LettersKey(now: Int, deck: Deck) =
    Box(Modifier.press("Letters") { deck.letters() }.height(40.dp).widthIn(min = 92.dp), Alignment.Center) {
        Box(Modifier.clip(CircleShape).background(C.chip).padding(horizontal = 14.dp, vertical = 5.dp)) { Words(com.keval.music.core.Letters.of(now).word, 13.sp, weight = FontWeight.SemiBold) }
    }

// ---- What's in the way, and the wrist down ----

@Composable
private fun TroubleScreen(t: Trouble, deck: Deck, nav: Nav, host: Host) {
    val own = deck.kept.collectAsState().value.files.isNotEmpty()
    @Composable fun page(i: ImageVector, title: String, text: String = "", buttons: @Composable () -> Unit) =
        Column(Modifier.fillMaxSize().aura(C.plain).padding(horizontal = 26.dp), Arrangement.spacedBy(6.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            Icon(i, 28); Words(title, 17.sp, weight = FontWeight.SemiBold, lines = 2, align = TextAlign.Center)
            if (text.isNotBlank()) Words(text, 13.sp, color = C.ink2, lines = 3, align = TextAlign.Center, line = 1.25f)
            buttons()
        }
    val mine: () -> Unit = { deck.leaveTrouble(); nav.home(false); nav.go(Page.Songs(OWN, "On this watch")) }
    when (t) {
        Trouble.AWAY -> page(Icons.Rounded.Smartphone, "Your phone is away", "Go on from here?") { Pill("Play on watch") { deck.playHere() } }
        Trouble.NO_BUDS -> page(Icons.Rounded.Headphones, "No earbuds on your watch") {
            val near = deck.state.collectAsState().value.near
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Pill("Connect") { host.connectBuds() }
                if (near) Box(Modifier.press("Play on phone") { deck.phoneInstead(); nav.player() }.size(48.dp).clip(CircleShape).background(C.chip), Alignment.Center) { Icon(Icons.Rounded.Smartphone, 22) }
            }
            Pill("Use speaker", true) { deck.useSpeaker() } }
        Trouble.NO_NET -> page(Icons.Rounded.WifiOff, "No internet here", if (own) "Your own songs still play." else "") { if (own) Pill("My songs", onClick = mine) else Pill("Try again") { deck.goOn() }; Pill("Join Wi-Fi", true) { host.joinWifi() } }
        Trouble.REFUSED -> page(Icons.Rounded.Block, "YouTube refused this for now", "Too many requests." + if (own) " Your own songs still play." else " Try again later.") { if (own) Pill("My songs", onClick = mine) else Pill("OK") { deck.leaveTrouble() } }
        Trouble.FAILED -> page(Icons.Rounded.Block, "This didn't play", deck.why) { Pill("Try again") { deck.goOn() } }
        Trouble.ONLY_PHONE -> page(Icons.Rounded.Smartphone, "This song is only on your phone", "Copy it from Duet there.") { Pill("OK") { deck.leaveTrouble() } }
        Trouble.PHONE_CLOSED -> page(Icons.Rounded.Smartphone, "Open Duet on your phone once", "Android doesn't let it start by itself.") { Pill("Play on watch") { deck.playHere() } }
    }
}

@Composable
private fun Dim(s: Playing) = Column(Modifier.fillMaxSize().background(Color.Black).padding(horizontal = 24.dp).clearAndSetSemantics { }, Arrangement.spacedBy(3.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
    val c = androidx.compose.ui.platform.LocalContext.current
    var t by remember { mutableStateOf(LocalTime.now()) }
    // Android wakes a dimmed app about once a minute.
    DisposableEffect(Unit) {
        val r = object : android.content.BroadcastReceiver() { override fun onReceive(c: android.content.Context, i: android.content.Intent) { t = LocalTime.now() } }
        androidx.core.content.ContextCompat.registerReceiver(c, r, android.content.IntentFilter(android.content.Intent.ACTION_TIME_TICK), androidx.core.content.ContextCompat.RECEIVER_EXPORTED)
        onDispose { c.unregisterReceiver(r) }
    }
    Words(t.format(DateTimeFormatter.ofPattern(if (android.text.format.DateFormat.is24HourFormat(c)) "H:mm" else "h:mm")), 52.sp, color = Color(0xFFC9C5CC), line = 1f)
    s.video?.let { Words(it.title, 16.sp, Modifier.padding(top = 8.dp), color = Color(0xFFD9D5DC), weight = FontWeight.Medium, align = TextAlign.Center); Words(it.channel, 14.sp, color = Color(0xFFA29DA6), align = TextAlign.Center) }
}
