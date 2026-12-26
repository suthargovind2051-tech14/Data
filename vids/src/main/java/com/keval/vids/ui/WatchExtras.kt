package com.keval.vids.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.keval.music.core.vids.ChatLine
import com.keval.music.core.vids.Glances
import com.keval.music.core.vids.Post
import com.keval.music.core.vids.Replayed
import com.keval.music.core.vids.Said
import com.keval.music.core.vids.Transcript
import com.keval.music.core.vids.VidsText
import com.keval.vids.VidsApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ---- Private mode --------------------------------------------------------------------------------

/** The ghost: private mode. */
internal val Ghost: ImageVector by lazy {
    ImageVector.Builder("Ghost", 24.dp, 24.dp, 24f, 24f).apply {
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(5f, 20f); verticalLineTo(10.5f); arcTo(7f, 7f, 0f, false, true, 19f, 10.5f); verticalLineTo(20f)
            lineTo(16.65f, 18.3f); lineTo(14.3f, 20f); lineTo(12f, 18.3f); lineTo(9.7f, 20f); lineTo(7.35f, 18.3f); close()
        }
        listOf(9.5f, 14.5f).forEach { x -> path(fill = SolidColor(Color.Black)) { moveTo(x - 1.3f, 11f); arcTo(1.3f, 1.3f, 0f, true, true, x + 1.3f, 11f); arcTo(1.3f, 1.3f, 0f, true, true, x - 1.3f, 11f); close() } }
    }.build()
}

/** Beside the bell: private mode on (a white circle) or off. Only there when the settings say so. */
@Composable
internal fun GhostButton(size: androidx.compose.ui.unit.Dp = 44.dp) {
    val s = VidsApp.app.settings
    if (!s.privateButton.flow.collectAsState().value) return
    val on by s.private.flow.collectAsState()
    val ctx = LocalContext.current
    Box(
        Modifier.size(size).press(to = 0.85f) {
            s.private.value = !on
            android.widget.Toast.makeText(ctx, if (on) "Private mode is off" else "Private mode is on", android.widget.Toast.LENGTH_SHORT).show()
        }.semantics { contentDescription = if (on) "Turn private mode off" else "Turn private mode on"; selected = on },
        contentAlignment = Alignment.Center,
    ) {
        val lit by animateFloatAsState(if (on) 1f else 0f, tween(200), label = "ghost")
        Box(Modifier.size(minOf(size - 2.dp, 37.dp)).alpha(lit).clip(CircleShape).background(V.on))
        Icon(Ghost, null, tint = if (on) V.onInk else V.ink, modifier = Modifier.size(24.dp).hop(on))
    }
}

// ---- On the picture ------------------------------------------------------------------------------

/** While a finger rests on the video. */
@Composable
internal fun HurryPill(modifier: Modifier) {
    val on by VidsApp.app.player.hurried.collectAsState()
    AnimatedVisibility(on, enter = fadeIn(tween(90)), exit = fadeOut(tween(160)), modifier = modifier) {
        Row(Modifier.clip(RoundedCornerShape(50)).background(Color(0xB3000000)).padding(horizontal = 15.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("2x", color = Color.White, style = Type.button); Icon(Icons.Rounded.FastForward, null, tint = Color.White, modifier = Modifier.padding(start = 5.dp).size(19.dp))
        }
    }
}

/** Touches do nothing until you unlock it. */
@Composable
internal fun LockCover(onOpen: () -> Unit) {
    var shown by remember { mutableIntStateOf(1) }
    LaunchedEffect(shown) { if (shown > 0) { delay(2_600); shown = 0 } }
    BackHandler { shown++ }
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { shown++ } }.pointerInput(Unit) { detectDragGestures { c, _ -> c.consume() } }) {
        AnimatedVisibility(shown > 0, enter = fadeIn(tween(120)), exit = fadeOut(tween(220)), modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 46.dp)) {
            Row(Modifier.press(onClick = onOpen).clip(RoundedCornerShape(50)).background(Color.White).padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.LockOpen, null, tint = Color.Black, modifier = Modifier.size(20.dp)); Text("Tap here to unlock", color = Color.Black, style = Type.button, modifier = Modifier.padding(start = 9.dp))
            }
        }
    }
}

/** How often each part is watched again, as a soft hill over the red line. */
@Composable
internal fun HeatHill(r: Replayed, frac: Float, modifier: Modifier) {
    val red = V.red
    val hill = remember(r) { r.heat.let { h -> List(h.size) { i -> (maxOf(0, i - 1)..minOf(h.lastIndex, i + 1)).map { h[it] }.average().toFloat() } } }
    Canvas(modifier.semantics { contentDescription = "Most replayed" }) {
        val w = size.width / (hill.size - 1).coerceAtLeast(1)
        val p = Path().apply {
            moveTo(0f, size.height)
            hill.forEachIndexed { i, v ->
                val x = i * w; val y = size.height * (1f - v * 0.94f)
                if (i == 0) lineTo(x, y) else { val y0 = size.height * (1f - hill[i - 1] * 0.94f); cubicTo(x - w / 2, y0, x - w / 2, y, x, y) }
            }
            lineTo(size.width, size.height); close()
        }
        drawPath(p, Color(0x73FFFFFF))
        drawContext.canvas.save(); drawContext.canvas.clipRect(0f, 0f, size.width * frac.coerceIn(0f, 1f), size.height)
        drawPath(p, red.copy(alpha = 0.62f)); drawContext.canvas.restore()
    }
}

/** After you skipped ahead: straight to the part people come back to. */
@Composable
internal fun JumpAhead(at: Long?, modifier: Modifier, onJump: () -> Unit) {
    AnimatedVisibility(at != null, enter = fadeIn(tween(160)), exit = fadeOut(tween(220)), modifier = modifier) {
        Row(Modifier.press(onClick = onJump).clip(RoundedCornerShape(50)).background(Color(0xE6FFFFFF)).padding(start = 17.dp, end = 13.dp).height(40.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Jump ahead", color = Color.Black, style = Type.button); Icon(Icons.Rounded.SkipNext, null, tint = Color.Black, modifier = Modifier.padding(start = 4.dp).size(22.dp))
        }
    }
}

/** The video's own colours, very soft, running down behind the page under it. They change every few seconds. */
@Composable
internal fun Ambient(glances: Glances?, modifier: Modifier) {
    val app = VidsApp.app
    if (glances == null || !V.dark || !app.settings.ambient.flow.collectAsState().value) return
    val ctx = LocalContext.current
    val exo = app.player.exo
    var now by remember(glances) { mutableStateOf<ImageBitmap?>(null) }
    var before by remember(glances) { mutableStateOf<ImageBitmap?>(null) }
    var turn by remember(glances) { mutableIntStateOf(0) }
    LaunchedEffect(glances) {
        val slow = (ctx.getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager).isLowRamDevice
        if (slow) return@LaunchedEffect
        var last: Glances.At? = null
        while (true) {
            val at = glances.at(exo.currentPosition.coerceAtLeast(0))
            if (at != null && at != last) smallAt(ctx, glances, at)?.let { last = at; before = now; now = it; turn++ }
            delay(2_500)
        }
    }
    val mix = remember(glances) { androidx.compose.animation.core.Animatable(1f) }
    LaunchedEffect(turn) { mix.snapTo(0f); mix.animateTo(1f, tween(1_600)) }
    if (now == null) return
    Canvas(modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
        fun put(b: ImageBitmap, a: Float) = drawImage(b, IntOffset.Zero, IntSize(b.width, b.height), IntOffset.Zero, IntSize(size.width.toInt(), size.height.toInt()), alpha = a, filterQuality = FilterQuality.High)
        before?.let { put(it, 0.5f) }
        now?.let { put(it, 0.5f * mix.value) }
        drawRect(Brush.verticalGradient(listOf(Color.Black, Color.Transparent)), blendMode = BlendMode.DstIn)
    }
}

/** One of YouTube's small pictures, made so small that it's only its colours. */
private suspend fun smallAt(ctx: android.content.Context, g: Glances, at: Glances.At): ImageBitmap? = withContext(Dispatchers.Default) {
    runCatching {
        val s = glanceSheet(ctx, at.sheet) ?: return@runCatching null
        if (at.x + g.width > s.width || at.y + g.height > s.height) return@runCatching null
        val one = android.graphics.Bitmap.createBitmap(s, at.x, at.y, g.width, g.height)
        val mid = android.graphics.Bitmap.createScaledBitmap(one, 24, 14, true)
        android.graphics.Bitmap.createScaledBitmap(mid, 6, 4, true).asImageBitmap()
    }.getOrNull()
}

// ---- Sleep timer ---------------------------------------------------------------------------------

internal val SLEEPS = listOf(10, 15, 20, 30, 45, 60, 90)
internal fun sleepLeft(ms: Long): String = ((ms + 59_999) / 60_000).let { if (it == 1L) "1 minute left" else "$it minutes left" }

/** "Off", "12 minutes left" or "When this video ends"; follows the clock. */
@Composable
internal fun sleepWords(song: Boolean): String {
    val s by VidsApp.app.player.sleep.collectAsState()
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(s) { while (s != null) { delay(10_000); tick++ } }
    return s.let { x -> tick.let { if (x == null) "Off" else if (x.ends) if (song) "When this song ends" else "When this video ends" else sleepLeft(x.leftMs) } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SleepSheet(song: Boolean, onDismiss: () -> Unit) {
    val player = VidsApp.app.player
    val on by player.sleep.collectAsState()
    val ctx = LocalContext.current
    fun set(m: Int?) {
        player.sleepIn(m); onDismiss()
        android.widget.Toast.makeText(ctx, when (m) { null -> "Sleep timer is off"; 0 -> if (song) "Stops when this song ends" else "Stops when this video ends"; else -> "Stops in $m minutes" }, android.widget.Toast.LENGTH_SHORT).show()
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = V.sheet) {
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            item { Text("Sleep timer", style = Type.header, color = V.ink, modifier = Modifier.padding(start = 20.dp, bottom = 2.dp)) }
            item { Text(on.let { if (it == null) "The sound goes quiet, and then it stops by itself." else sleepWords(song) }, style = Type.meta, color = V.ink2, modifier = Modifier.padding(start = 20.dp, bottom = 10.dp)) }
            if (on != null) item { SheetRow(Icons.Outlined.Bedtime, "Turn off") { set(null) } }
            item { SleepRow(if (song) "When this song ends" else "When this video ends", on?.ends == true) { set(0) } }
            items(SLEEPS) { m -> SleepRow("$m minutes", false) { set(m) } }
        }
    }
}

@Composable
private fun SleepRow(text: String, on: Boolean, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().height(50.dp).clickable(onClick = onClick).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(text, style = Type.body.copy(fontSize = 16.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal), color = V.ink)
}

// ---- Transcript ----------------------------------------------------------------------------------

/** What's said in the video, to read and to look in; a tap goes there. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TranscriptSheet(onDismiss: () -> Unit) {
    val app = VidsApp.app
    val player = app.player
    val watch by player.watch.collectAsState()
    val w = watch
    val list = w?.captions.orEmpty().filter { it.mime.contains("vtt") }
    val cap = list.firstOrNull { !it.auto && it.tag.startsWith("en") } ?: list.firstOrNull { !it.auto } ?: list.firstOrNull { it.tag.startsWith("en") } ?: list.firstOrNull()
    var said by remember(cap?.url) { mutableStateOf<List<Said>?>(null) }
    var failed by remember(cap?.url) { mutableStateOf(false) }
    LaunchedEffect(cap?.url) { cap?.let { c -> runCatching { withContext(Dispatchers.IO) { Transcript.lines(app.extras.transcript(c.url)) } }.onSuccess { said = it }.onFailure { failed = true } } }
    var find by remember { mutableStateOf("") }
    val shown = said.orEmpty().filter { find.isBlank() || it.text.contains(find.trim(), ignoreCase = true) }
    val p = rememberPlace(400)
    val here by remember(shown) { derivedStateOf { shown.indexOfLast { it.ms <= p.pos } } }
    val state = rememberLazyListState()
    LaunchedEffect(said) { if (here > 2) state.scrollToItem(here - 2) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = V.sheet) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.86f)) {
            Text("Transcript", style = Type.header, color = V.ink, modifier = Modifier.padding(start = 20.dp))
            if (cap != null) Text(cap.language.ifBlank { cap.tag } + if (cap.auto) " (made by a machine, so it may be wrong)" else "", style = Type.meta, color = V.ink2, modifier = Modifier.padding(start = 20.dp, top = 2.dp))
            Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp).fillMaxWidth().height(42.dp).clip(RoundedCornerShape(50)).background(V.chip).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Search, null, tint = V.ink2, modifier = Modifier.size(20.dp))
                Box(Modifier.weight(1f).padding(start = 10.dp)) {
                    if (find.isEmpty()) Text("Look for a word", style = Type.body, color = V.ink2)
                    BasicTextField(find, { find = it }, singleLine = true, textStyle = Type.body.copy(color = V.ink), cursorBrush = SolidColor(V.ink), modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Look for a word" })
                }
            }
            when {
                w != null && cap == null -> Note("This video has no captions, so there's nothing to read.")
                failed -> Note("YouTube didn't send the words. Try again in a while.")
                said == null -> Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = V.ink2, strokeWidth = 2.dp, modifier = Modifier.size(28.dp)) }
                shown.isEmpty() -> Note(if (find.isBlank()) "Nobody speaks in this video." else "Nobody says that here.")
                else -> LazyColumn(state = state, contentPadding = PaddingValues(bottom = 24.dp)) {
                    itemsIndexed(shown) { i, s ->
                        val on = i == here
                        Row(Modifier.fillMaxWidth().background(if (on) V.chip else Color.Transparent).clickable { player.exo.seekTo(s.ms); p.pos = s.ms }.padding(horizontal = 20.dp, vertical = 9.dp)) {
                            Text(VidsText.duration(s.ms / 1000).ifBlank { "0:00" }, style = Type.meta.copy(fontWeight = FontWeight.Bold), color = V.link, modifier = Modifier.width(56.dp).padding(top = 2.dp))
                            Text(s.text, style = Type.body.copy(fontSize = 15.sp, lineHeight = 21.sp), color = V.ink)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Note(text: String) = Text(text, style = Type.body, color = V.ink2, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(32.dp))

// ---- Live chat -----------------------------------------------------------------------------------

/** A live stream's chat, read from YouTube every few seconds while it shows. */
class ChatState { val lines = mutableStateListOf<ChatLine>(); var note by mutableStateOf(""); var none by mutableStateOf(false); var ready by mutableStateOf(false); internal var next: String? = null }

@Composable
internal fun rememberChat(id: String): ChatState {
    val c = remember(id) { ChatState() }
    val x = VidsApp.app.extras
    LaunchedEffect(id) {
        var wrong = 0
        while (true) {
            val r = runCatching {
                withContext(Dispatchers.IO) { (c.next ?: x.chat(id))?.let { t -> x.chatPage(t) } }
            }
            val p = r.getOrNull()
            when {
                r.isFailure -> { if (r.exceptionOrNull() is kotlinx.coroutines.CancellationException) throw r.exceptionOrNull()!!; wrong++; c.next = null; if (wrong > 5) { c.none = c.lines.isEmpty(); return@LaunchedEffect }; delay(3_000L * wrong); continue }
                p == null -> { c.none = c.lines.isEmpty(); c.ready = true; return@LaunchedEffect }
                else -> {
                    wrong = 0; c.ready = true; c.note = p.note; c.next = p.next
                    if (p.gone.isNotEmpty()) c.lines.removeAll { it.id in p.gone }
                    val have = c.lines.takeLast(250).mapTo(HashSet()) { it.id }
                    val new = p.lines.filter { it.id !in have }
                    // They come in one after the other, not all at once.
                    val first = c.lines.isEmpty()
                    if (first || new.size > 40) { c.lines.addAll(new); delay(p.waitMs) }
                    else { val gap = p.waitMs / (new.size + 1); new.forEach { c.lines += it; delay(gap) }; delay(gap) }
                    if (c.lines.size > 300) c.lines.removeRange(0, c.lines.size - 200)
                    if (p.next == null) return@LaunchedEffect
                }
            }
        }
    }
    return c
}

/** The messages, newest at the bottom; scrolling up holds them still. [over] draws them on a picture. */
@Composable
internal fun ChatList(c: ChatState, over: Boolean, modifier: Modifier) {
    val list = rememberLazyListState()
    val low by remember { derivedStateOf { list.layoutInfo.visibleItemsInfo.lastOrNull().let { it == null || it.index >= list.layoutInfo.totalItemsCount - 3 } } }
    LaunchedEffect(c.lines.size) { if (low && c.lines.isNotEmpty()) list.scrollToItem(c.lines.size - 1) }
    val ink = if (over) Color.White else V.ink
    val dim = if (over) Color(0xCCFFFFFF) else V.ink2
    Box(modifier) {
        when {
            c.none -> Text("There's no chat for this stream.", style = Type.body, color = dim, modifier = Modifier.align(if (over) Alignment.BottomStart else Alignment.Center).padding(12.dp))
            !c.ready -> CircularProgressIndicator(color = dim, strokeWidth = 2.dp, modifier = Modifier.align(if (over) Alignment.BottomStart else Alignment.Center).padding(14.dp).size(22.dp))
            else -> LazyColumn(state = list, modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(9.dp, Alignment.Bottom), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
                items(c.lines, key = { it.id }) { l ->
                    Row {
                        Avatar(l.avatar, l.by, 26.dp)
                        Text(
                            buildAnnotatedString {
                                val badge = when (l.sign) { "Owner" -> Color(0xFFFFD600); "Mod" -> Color(0xFF7DA5FF); "Member" -> Color(0xFF4CC38A); else -> dim }
                                withStyle(SpanStyle(color = badge, fontWeight = FontWeight.SemiBold)) { append(l.by); if (l.sign.isNotBlank()) append(" · ${l.sign}") }
                                append("  ")
                                if (l.paid.isNotBlank()) withStyle(SpanStyle(color = Color(0xFFFFC53D), fontWeight = FontWeight.Bold)) { append("${l.paid} ") }
                                append(l.text)
                            },
                            style = Type.body.copy(fontSize = 14.sp, lineHeight = 19.sp, shadow = if (over) androidx.compose.ui.graphics.Shadow(Color(0xB3000000), Offset(0f, 1f), 4f) else null), color = ink, modifier = Modifier.padding(start = 9.dp, top = 3.dp),
                        )
                    }
                }
            }
        }
        if (!low && c.lines.isNotEmpty()) {
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            Text("Newest", color = if (over) Color.Black else V.onInk, style = Type.button, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp).press { scope.launch { list.scrollToItem(c.lines.size - 1) } }.clip(RoundedCornerShape(50)).background(if (over) Color.White else V.on).padding(horizontal = 15.dp, vertical = 7.dp))
        }
    }
}

/** Under a wide live stream: its chat in a box of its own. */
@Composable
internal fun ChatCard(id: String) {
    val c = rememberChat(id)
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clip(RoundedCornerShape(16.dp)).background(V.chip)) {
        Row(Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(V.red)); Text("Live chat", style = Type.rowTitle, color = V.ink, modifier = Modifier.padding(start = 8.dp))
        }
        ChatList(c, over = false, Modifier.fillMaxWidth().height(if (c.none) 70.dp else 340.dp))
        Text(c.note.ifBlank { "Writing in the chat isn't in $APP_NAME yet." }, style = Type.meta, color = V.ink2, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp))
    }
}

// ---- Posts ---------------------------------------------------------------------------------------

/** A post of a channel: words, pictures, a poll to read, or a video. */
@Composable
internal fun PostCard(p: Post, nav: Nav) {
    var open by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).clip(RoundedCornerShape(16.dp)).background(V.panel).padding(vertical = 13.dp)) {
        Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(p.avatar, p.by, 36.dp)
            Column(Modifier.padding(start = 10.dp)) { Text(p.by, style = Type.rowTitle, color = V.ink, maxLines = 1); Text(p.time, style = Type.meta, color = V.ink2) }
        }
        if (p.text.isNotBlank()) Text(p.text, style = Type.body.copy(fontSize = 15.sp, lineHeight = 21.sp), color = V.ink, maxLines = if (open) Int.MAX_VALUE else 6, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 14.dp, vertical = 10.dp))
        if (p.pictures.size == 1) AsyncImage(p.pictures[0], null, contentScale = ContentScale.FillWidth, modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp).clip(RoundedCornerShape(12.dp)).background(V.chip))
        else if (p.pictures.isNotEmpty()) LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(p.pictures) { u -> AsyncImage(u, null, contentScale = ContentScale.Crop, modifier = Modifier.size(250.dp).clip(RoundedCornerShape(12.dp)).background(V.chip)) } }
        if (p.poll.isNotEmpty()) Column(Modifier.padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            p.poll.forEach { (t, pic) -> Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).border(1.dp, V.line, RoundedCornerShape(12.dp)).padding(11.dp), verticalAlignment = Alignment.CenterVertically) { if (pic.isNotBlank()) AsyncImage(pic, null, contentScale = ContentScale.Crop, modifier = Modifier.padding(end = 10.dp).size(44.dp).clip(RoundedCornerShape(8.dp))); Text(t, style = Type.body, color = V.ink) } }
            Text(listOf(p.pollVotes, "vote in the YouTube app").filter { it.isNotBlank() }.joinToString(" · "), style = Type.meta, color = V.ink2)
        }
        p.video?.let { v -> VideoRow(v, onClick = { nav.openVideo(v) }) }
        if (p.likes.isNotBlank()) Text("${p.likes} likes", style = Type.meta, color = V.ink2, modifier = Modifier.padding(start = 14.dp, top = 10.dp))
    }
}

// ---- Time watched --------------------------------------------------------------------------------

internal fun spent(ms: Long): String = (ms / 60_000).let { m -> if (m < 1) "0 min" else if (m < 60) "$m min" else "${m / 60} h" + if (m % 60 > 0) " ${m % 60} min" else "" }

/** How long you watched, and when it should ask for a break. */
@Composable
fun TimeScreen(nav: Nav) {
    val app = VidsApp.app
    val days by app.clock.days.collectAsState()
    val week = remember(days) { app.clock.week() }
    val rest by app.settings.breakMin.flow.collectAsState()
    var pick by remember { mutableStateOf(false) }
    val today = week.last()
    val red = V.red
    Column(Modifier.fillMaxSize()) {
        TopBar("Time watched", onBack = { nav.pop() })
        LazyColumn(Modifier.weight(1f)) {
            item {
                Column(Modifier.widthIn(max = 640.dp).padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(V.panel).padding(18.dp)) {
                    Text("Today", style = Type.meta, color = V.ink2)
                    Text(spent(today.videoMs), style = Type.header.copy(fontSize = 32.sp, lineHeight = 38.sp), color = V.ink)
                    val whole = week.sumOf { it.videoMs }
                    Text("${spent(whole)} in the last 7 days · ${spent(whole / 7)} a day", style = Type.meta, color = V.ink2, modifier = Modifier.padding(top = 2.dp))
                    val most = week.maxOf { it.videoMs }.coerceAtLeast(60_000)
                    Row(Modifier.fillMaxWidth().padding(top = 22.dp).height(150.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
                        week.forEach { d ->
                            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(if (d.videoMs >= 60_000) spent(d.videoMs).replace(" min", "m").replace(" h", "h") else "", style = Type.meta.copy(fontSize = 10.5.sp), color = V.ink2, maxLines = 1)
                                Box(Modifier.padding(top = 4.dp, bottom = 6.dp).fillMaxWidth().height(106.dp * (d.videoMs.toFloat() / most).coerceIn(0.04f, 1f)).clip(RoundedCornerShape(8.dp)).background(if (d === today) red else V.chip))
                                Text(d.date.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.ENGLISH), style = Type.meta, color = if (d === today) V.ink else V.ink2)
                            }
                        }
                    }
                }
            }
            item { Text("Songs: ${spent(today.songMs)} today, ${spent(week.sumOf { it.songMs })} in the last 7 days", style = Type.body, color = V.ink, modifier = Modifier.padding(horizontal = 18.dp, vertical = 18.dp)) }
            item { ValueRow("Remind me to take a break", if (rest == 0) "Off" else "After $rest minutes of videos") { pick = true } }
            item { Text("Counted on this device, and only what plays in $APP_NAME.", style = Type.meta, color = V.ink2, modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) }
            item { DockRoom() }
        }
    }
    if (pick) Picker("Remind me to take a break", BREAKS, rest, onDismiss = { pick = false }) { app.settings.breakMin.value = it; app.clock.rested() }
}

internal val BREAKS = listOf(Triple(0, "Off", "")) + listOf(15, 30, 60, 90, 120).map { Triple(it, "After $it minutes", "") }

/** Asks for a break once you've watched as long as you said. */
@Composable
internal fun BreakAsk() {
    val app = VidsApp.app
    val after by app.settings.breakMin.flow.collectAsState()
    val days by app.clock.days.collectAsState()
    var ask by remember { mutableStateOf(false) }
    LaunchedEffect(days, after) { if (!ask && app.playerNow?.inCar != true && app.clock.tired(after)) { ask = true; app.playerNow?.exo?.pause() } }
    if (!ask) return
    fun go(on: Boolean) { ask = false; app.clock.rested(); if (on) app.playerNow?.exo?.play() }
    androidx.compose.ui.window.Dialog(onDismissRequest = { go(false) }) {
        Column(Modifier.clip(RoundedCornerShape(26.dp)).background(V.sheet).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Outlined.Bedtime, null, tint = V.ink, modifier = Modifier.size(34.dp))
            Text("Time for a break?", style = Type.header, color = V.ink, modifier = Modifier.padding(top = 12.dp))
            Text("You've watched for $after minutes. Your video waits where it is.", style = Type.body, color = V.ink2, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp, bottom = 20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinePill("Keep watching") { go(true) }
                Box(Modifier.press { go(false) }.height(36.dp).clip(RoundedCornerShape(50)).background(V.on).padding(horizontal = 18.dp), contentAlignment = Alignment.Center) { Text("Take a break", style = Type.button, color = V.onInk) }
            }
        }
    }
}
