package com.keval.vids.ui

import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.border
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import com.keval.vids.data.local
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.keval.music.core.Lyrics
import com.keval.music.core.vids.MusicShelf
import com.keval.music.core.vids.Video
import com.keval.music.core.vids.VidsText
import com.keval.vids.VidsApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** The song with its cover, or its music video. */
@Composable
fun SongOrVideo(video: Boolean, nav: Nav) {
    val player = VidsApp.app.player
    val has by player.hasVideo.collectAsState()
    val ctx = LocalContext.current
    var to by remember { mutableStateOf(video) }
    LaunchedEffect(video) { to = video }
    val at = animateFloatAsState(if (to) 1f else 0f, tween(420, easing = Motion.ACROSS), label = "song or video")
    val halves = remember { arrayOfNulls<androidx.compose.ui.geometry.Offset>(2) }
    GlassSwitch(SONG_HALF, VIDEO_HALF, { at.value }, able = has || video, onPlaced = { i, o -> halves[i] = o }) { on ->
        if (on == video) return@GlassSwitch
        if (on && !has) { android.widget.Toast.makeText(ctx, "YouTube Music has no video for this song", android.widget.Toast.LENGTH_SHORT).show(); return@GlassSwitch }
        to = on
        // The cover grows into the video's place, and the other way round.
        val v = player.video.value
        if (v != null) nav.flight = PictureAt.now?.let { Flight(v.image, it, PictureAt.corner) }
        halves[if (on) 1 else 0]?.let { nav.swap = Swap(on, it) }
        player.showPicture(on)
    }
}

/** Where the song is, for what draws it. Reads the player a few times a second, and only while it's on the screen. */
class Place { var pos by mutableLongStateOf(0L); var dur by mutableLongStateOf(0L); var buffered by mutableLongStateOf(0L) }

@Composable
fun rememberPlace(everyMs: Long = 200): Place {
    val exo = VidsApp.app.player.exo
    val p = remember { Place() }
    LaunchedEffect(Unit) {
        while (true) {
            p.pos = exo.currentPosition.coerceAtLeast(0); p.dur = exo.duration.coerceAtLeast(0); p.buffered = exo.bufferedPosition.coerceAtLeast(0)
            delay(everyMs)
        }
    }
    return p
}

private val PARTS = listOf("Up next", "Lyrics", "Related")

/** The player of the Music side: the cover, the song and its buttons, with what's next, the words and songs like it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongScreen(nav: Nav) {
    val player = VidsApp.app.player
    val video by player.video.collectAsState()
    val v = video ?: return
    var part by remember { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf<Video?>(null) }
    var share by remember { mutableStateOf(false) }
    if (share) ShareWords(v) { share = false }
    DisposableEffect(Unit) { onDispose { nav.words = false } }
    val scope = rememberCoroutineScope()
    val drag = remember { Animatable(0f) }
    val closeAt = with(LocalDensity.current) { 150.dp.toPx() }
    val flick = with(LocalDensity.current) { 900.dp.toPx() }
    val tall = with(LocalDensity.current) { LocalConfiguration.current.screenHeightDp.dp.toPx() }
    DisposableEffect(Unit) { nav.pull = 0f; onDispose { nav.pull = 0f } }
    BackHandler { nav.watchOpen = false }

    Box(
        Modifier.fillMaxSize().graphicsLayer { translationY = drag.value }.aura(v.image, reach = 0.8f).pointerInput(Unit) {
            val speed = VelocityTracker()
            fun pulled() { nav.pull = (drag.value / tall).coerceIn(0f, 1f) }
            fun home(s: Float) = scope.launch { drag.animateTo(0f, spring(dampingRatio = 0.82f, stiffness = 380f), initialVelocity = s) { pulled() } }
            detectVerticalDragGestures(
                onDragStart = { speed.resetTracking() },
                onDragEnd = {
                    val s = speed.calculateVelocity().y
                    if (drag.value > closeAt && s > -flick || s > flick && drag.value > 0f) nav.watchOpen = false
                    else { home(s); if (s < -flick && drag.value <= 0f) part = part ?: PARTS[0] }
                },
                onDragCancel = { home(0f) },
            ) { c, dy ->
                c.consume()
                speed.addPosition(c.uptimeMillis, Offset(0f, drag.value + c.position.y))
                scope.launch { drag.snapTo((drag.value + dy).coerceAtLeast(0f)); pulled() }
            }
        }.statusBarsPadding().navigationBarsPadding(),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val low = maxHeight < 520.dp && maxWidth > maxHeight
            val side = maxWidth >= 840.dp
            when {
                // Low and wide (a phone on its side, a rear screen): the cover beside the buttons.
                low -> Row(Modifier.fillMaxSize()) {
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        SongTop(nav) { menu = v }
                        Row(Modifier.weight(1f).padding(start = 20.dp, end = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Cover(v, minOf(this@BoxWithConstraints.maxHeight - 72.dp, this@BoxWithConstraints.maxWidth * if (side) 0.26f else 0.36f))
                            Column(Modifier.weight(1f).padding(start = 20.dp)) { SongControls(v, nav, tight = true); if (!side) PartTabs(null) { part = it } }
                        }
                    }
                    if (side) SidePart(nav, Modifier.width(this@BoxWithConstraints.maxWidth * 0.36f)) { menu = it }
                }
                side -> Row(Modifier.fillMaxSize()) {
                    Column(Modifier.weight(0.54f).fillMaxHeight()) { Upright(v, nav, this@BoxWithConstraints.maxWidth * 0.54f, this@BoxWithConstraints.maxHeight, onMenu = { menu = v }) }
                    SidePart(nav, Modifier.weight(0.46f)) { menu = it }
                }
                else -> Column(Modifier.fillMaxSize()) {
                    val look by VidsApp.app.settings.songLook.flow.collectAsState()
                    // Nearly square screens have no room for a poster.
                    if (look == 0 && this@BoxWithConstraints.maxHeight >= 540.dp && this@BoxWithConstraints.maxHeight > this@BoxWithConstraints.maxWidth * 1.35f) Poster(v, nav, this@BoxWithConstraints.maxWidth, this@BoxWithConstraints.maxHeight - 57.dp, Modifier.weight(1f), onMenu = { menu = v })
                    else Upright(v, nav, this@BoxWithConstraints.maxWidth, this@BoxWithConstraints.maxHeight - 57.dp, Modifier.weight(1f), onMenu = { menu = v })
                    HorizontalDivider(color = V.line, thickness = 0.5.dp)
                    PartTabs(null) { part = it }
                }
            }
        }
    }
    part?.let { p ->
        ModalBottomSheet(onDismissRequest = { part = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = V.sheet, dragHandle = null) {
            Column(Modifier.fillMaxHeight(0.86f)) {
                PartTabs(p) { part = it }
                if (p == PARTS[1]) WordsBar { full -> if (full) { part = null; nav.words = true } else share = true }
                HorizontalDivider(color = V.line, thickness = 0.5.dp)
                Box(Modifier.weight(1f)) { Part(p, nav, onMenu = { menu = it }, onLeave = { part = null }) }
            }
        }
    }
    if (nav.words) BigWords(v) { nav.words = false }
    menu?.let { SongMenu(it, nav) { menu = null } }
}

@Composable
private fun Upright(v: Video, nav: Nav, width: Dp, height: Dp, modifier: Modifier = Modifier, onMenu: () -> Unit) {
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        SongTop(nav, onMenu)
        Spacer(Modifier.weight(0.5f))
        val words = height >= 740.dp
        val size = minOf(width - 48.dp, height - 56.dp - if (words) 400.dp else 332.dp).coerceIn(80.dp, 520.dp)
        Cover(v, size)
        Spacer(Modifier.weight(0.5f))
        // The words and buttons line up with the cover, but never get too narrow for them.
        Box(Modifier.width(size.coerceAtLeast(minOf(width - 48.dp, 400.dp)))) { Column { SongControls(v, nav, words = words) } }
        Spacer(Modifier.weight(1f))
    }
}

/**
 * The cover from edge to edge, melting into the ground, and the song's place as a ring round the
 * pause button (the owner chose it on 1 January 2027).
 */
@Composable
private fun Poster(v: Video, nav: Nav, width: Dp, height: Dp, modifier: Modifier, onMenu: () -> Unit) = Box(modifier.fillMaxWidth()) {
    val words = height >= 690.dp
    val need = if (words) 352.dp else 284.dp
    val tall = minOf(width, height - need + 26.dp).coerceAtLeast(190.dp)
    Cover(v, width, poster = tall)
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        SongTop(nav, onMenu)
        Spacer(Modifier.height(tall - 56.dp - 30.dp))
        Spacer(Modifier.weight(0.4f))
        Column(Modifier.width(minOf(width - 40.dp, 440.dp))) { SongControls(v, nav, words = words, ring = true) }
        Spacer(Modifier.weight(0.6f))
    }
}

/** What's at the top and the bottom fades into the ground. */
private fun Modifier.melts(): Modifier = graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(0f to androidx.compose.ui.graphics.Color.Transparent, 0.15f to androidx.compose.ui.graphics.Color.Black, 0.6f to androidx.compose.ui.graphics.Color.Black, 1f to androidx.compose.ui.graphics.Color.Transparent), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
}

@Composable
private fun SongTop(nav: Nav, onMenu: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp)) {
        IconButton(onClick = { nav.watchOpen = false }, modifier = Modifier.align(Alignment.CenterStart)) { Icon(Icons.Rounded.KeyboardArrowDown, "Minimise", tint = V.ink, modifier = Modifier.size(30.dp)) }
        Box(Modifier.align(Alignment.Center)) { SongOrVideo(false, nav) }
        IconButton(onClick = { nav.tvOpen = true }, modifier = Modifier.align(Alignment.CenterEnd).padding(end = 42.dp)) { Icon(Icons.Outlined.Tv, "Play on TV", tint = V.ink, modifier = Modifier.size(22.dp)) }
        IconButton(onClick = onMenu, modifier = Modifier.align(Alignment.CenterEnd)) { Icon(Icons.Rounded.MoreVert, "More", tint = V.ink) }
    }
}

/** The cover: it settles back while paused, a swipe goes to the song before or after, and a new song slides in from its side. */
@Composable
private fun Cover(v: Video, size: Dp, poster: Dp? = null) {
    val player = VidsApp.app.player
    val up by player.upNext.collectAsState()
    val on by player.playing.collectAsState()
    val loading by player.loading.collectAsState()
    val rest = animateFloatAsState(if (on || loading) 1f else 0.94f, spring(dampingRatio = 0.65f, stiffness = 260f), label = "rest")
    val scope = rememberCoroutineScope()
    val aside = remember { Animatable(0f) }
    val place = up.place
    val round = if (poster != null) 0.dp else if (size < 180.dp) 22.dp else 32.dp
    AnimatedContent(
        v to place, contentKey = { it.first.id }, label = "cover",
        transitionSpec = {
            val way = if (targetState.second >= initialState.second) 1 else -1
            (slideInHorizontally(tween(340, easing = Motion.IN)) { way * it / 2 } + fadeIn(tween(200))) togetherWith (slideOutHorizontally(tween(260, easing = Motion.IN)) { -way * it / 2 } + fadeOut(tween(160)))
        },
        modifier = Modifier.pointerInput(Unit) {
            detectHorizontalDragGestures(
                onDragEnd = {
                    val far = abs(aside.value) > this.size.width * 0.22f
                    if (far) { if (aside.value < 0) player.next() else player.back() }
                    scope.launch { aside.animateTo(0f, spring(dampingRatio = 0.78f, stiffness = 420f)) }
                },
                onDragCancel = { scope.launch { aside.animateTo(0f) } },
            ) { c, dx -> c.consume(); scope.launch { aside.snapTo(aside.value + dx * 0.8f) } }
        },
    ) { (song, _) ->
        SongCover(
            song,
            (if (poster != null) Modifier.size(size, poster) else Modifier.size(size)).onPlaced { if (song.id == v.id) PictureAt.set(it.boundsInWindow(), round) }
                .graphicsLayer { translationX = aside.value; if (poster == null) { rotationZ = aside.value / this.size.width.coerceAtLeast(1f) * 5f; scaleX = rest.value; scaleY = rest.value } }.then(if (poster != null) Modifier.melts() else Modifier),
            round, large = true,
        )
    }
}

@Composable
private fun ColumnScope.SongControls(v: Video, nav: Nav, tight: Boolean = false, words: Boolean = false, ring: Boolean = false) {
    val app = VidsApp.app
    val player = app.player
    val data by app.library.data.collectAsState()
    val error by player.error.collectAsState()
    val signedIn = app.account.state.collectAsState().value.signedIn
    var saving by remember { mutableStateOf(false) }
    val gap = if (tight) 8.dp else 16.dp
    AnimatedContent(v, contentKey = { it.id }, label = "names", transitionSpec = { fadeIn(tween(240, 60)) togetherWith fadeOut(tween(120)) }) { s ->
        Column(Modifier.fillMaxWidth(), horizontalAlignment = if (ring) Alignment.CenterHorizontally else Alignment.Start) {
            Text(s.title.ifBlank { "Loading" }, style = Type.header.copy(fontSize = if (tight) 21.sp else 26.sp, lineHeight = 32.sp), color = V.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(s.channel, style = Type.cardTitle.copy(fontWeight = FontWeight.Normal), color = V.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
        }
    }
    val problem = error?.takeIf { it != "retry" }
    if (Official.fits(problem)) Column(Modifier.fillMaxWidth().padding(top = gap)) {
        val c = androidx.compose.ui.platform.LocalContext.current
        var there by remember(v.id) { mutableStateOf(false) }
        Text("YouTube is refusing this connection for now. It usually passes by itself.", style = Type.body, color = V.ink, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(bottom = 8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinePill("Try again") { player.retry() }
            OutlinePill("YouTube's player") { there = true }
            OutlinePill("Open in YouTube Music") { Official.open(c, v.id, song = true) }
        }
        if (there) OfficialSong(v) { there = false }
    } else if (problem != null) Row(Modifier.fillMaxWidth().padding(top = gap).clickable { player.retry() }, verticalAlignment = Alignment.CenterVertically) {
        Text(problem, style = Type.body, color = V.ink, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 10.dp))
        OutlinePill("Try again") { player.retry() }
    } else if (v.local) Row(Modifier.padding(top = gap)) { Pill(Icons.Outlined.PhoneAndroid, "On this device") { nav.watchOpen = false; nav.push(Page.OnPhone) } }
    else Row(Modifier.fillMaxWidth().padding(top = if (ring) 13.dp else gap), horizontalArrangement = Arrangement.spacedBy(8.dp, if (ring) Alignment.CenterHorizontally else Alignment.Start)) {
        val liked = data.likes(v.id)
        val later = data.later.any { it.id == v.id }
        Pill(if (liked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp, if (liked) "Liked" else "Like") { app.library.toggleLiked(v, song = true) }
        Pill(Icons.AutoMirrored.Outlined.PlaylistAdd, if (later) "Saved" else "Save") { if (signedIn) saving = true else app.library.toggleLater(v) }
        Pill(Icons.Outlined.MusicNote, "Similar songs") { player.similar(v) }
    }
    val sung by app.settings.songWords.flow.collectAsState()
    val exo = player.exo
    val pull = remember(v.id) { pullOf(exo) }
    val held = rememberPulled(pull)
    if (words && sung) LiveWords(v, Modifier.graphicsLayer { if (ring) alpha = 1f - held().coerceIn(0f, 1f) }.padding(top = 16.dp).clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, onClickLabel = "Full screen lyrics") { nav.words = true }, centre = ring)
    if (ring) RingKeys(v, pull, held) else SongBar(v, tight, Modifier.padding(top = if (tight) 4.dp else 10.dp))
    if (!ring) Row(Modifier.fillMaxWidth().padding(top = if (tight) 0.dp else 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        val loop by player.loop.collectAsState()
        val playing by player.playing.collectAsState()
        val loading by player.loading.collectAsState()
        val buffering by player.buffering.collectAsState()
        var mixed by remember { mutableIntStateOf(0) }
        val turn = animateFloatAsState(mixed * 180f, spring(dampingRatio = 0.6f, stiffness = 300f), label = "shuffle")
        RoundKey(Icons.Rounded.Shuffle, "Shuffle what's next", 24.dp, Modifier.graphicsLayer { rotationX = turn.value }) { player.shuffle(); mixed++ }
        RoundKey(Icons.Rounded.SkipPrevious, "Previous", 38.dp) { player.previous() }
        Box(Modifier.size(if (tight) 58.dp else 74.dp).press(to = 0.9f) { player.toggle() }.clip(CircleShape).background(V.on), contentAlignment = Alignment.Center) {
            if (loading || buffering && !playing) CircularProgressIndicator(color = V.onInk, strokeWidth = 3.dp, modifier = Modifier.size(28.dp))
            else PlayPauseIcon(playing, V.onInk, Modifier.size(36.dp))
        }
        RoundKey(Icons.Rounded.SkipNext, "Next", 38.dp) { player.next() }
        RoundKey(if (loop) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, if (loop) "Repeat is on" else "Repeat this song", 24.dp, Modifier.hop(loop), if (loop) V.red else V.ink) { player.setLoop(!loop) }
    }
    if (saving) SaveSheet(v, onDismiss = { saving = false })
}

/** Pause in the middle of the song's ring, the other buttons beside it, and the time below. */
@Composable
private fun RingKeys(v: Video, pull: DockPull, held: () -> Float) {
    val player = VidsApp.app.player
    val p = rememberPlace()
    val loop by player.loop.collectAsState()
    val playing by player.playing.collectAsState()
    val loading by player.loading.collectAsState()
    val buffering by player.buffering.collectAsState()
    val deep = rememberSteadyTint(v.image)?.deep
    val light = if (deep == null) V.red else if (V.dark) androidx.compose.ui.graphics.lerp(deep, androidx.compose.ui.graphics.Color.White, 0.58f) else deep
    val at = { pull.to ?: if (p.dur > 0) (p.pos.toFloat() / p.dur).coerceIn(0f, 1f) else 0f }
    val ink = V.ink
    Box(Modifier.fillMaxWidth().padding(top = 10.dp).height(152.dp)) {
        Row(Modifier.align(Alignment.Center).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            var mixed by remember { mutableIntStateOf(0) }
            val turn = animateFloatAsState(mixed * 180f, spring(dampingRatio = 0.6f, stiffness = 300f), label = "shuffle")
            Row(Modifier.weight(1f), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
                RoundKey(Icons.Rounded.Shuffle, "Shuffle what's next", 24.dp, Modifier.graphicsLayer { rotationX = turn.value }) { player.shuffle(); mixed++ }
                RoundKey(Icons.Rounded.SkipPrevious, "Previous", 36.dp) { player.previous() }
            }
            Spacer(Modifier.width(138.dp))
            Row(Modifier.weight(1f), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
                RoundKey(Icons.Rounded.SkipNext, "Next", 36.dp) { player.next() }
                RoundKey(if (loop) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, if (loop) "Repeat is on" else "Repeat this song", 24.dp, Modifier.hop(loop), if (loop) V.red else V.ink) { player.setLoop(!loop) }
            }
        }
        Box(
            Modifier.align(Alignment.Center).size(152.dp).semantics {
                contentDescription = "Seek"
                progressBarRangeInfo = androidx.compose.ui.semantics.ProgressBarRangeInfo(at(), 0f..1f)
                setProgress { f -> if (p.dur > 0) player.exo.seekTo((f * p.dur).toLong()); p.dur > 0 }
            }.ringTo(pull).songRing(light, ink, at, held),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(74.dp).press(to = 0.9f) { player.toggle() }.clip(CircleShape).background(V.on), contentAlignment = Alignment.Center) {
                if (loading || buffering && !playing) CircularProgressIndicator(color = V.onInk, strokeWidth = 3.dp, modifier = Modifier.size(28.dp))
                else PlayPauseIcon(playing, V.onInk, Modifier.size(36.dp))
            }
        }
        val now = ((pull.to?.let { it * p.dur }?.toLong() ?: p.pos) + if (pull.to != null) 500 else 0) / 1000
        Text(VidsText.duration(now).ifBlank { "0:00" }, style = Type.meta, color = V.ink2, modifier = Modifier.align(Alignment.BottomStart).padding(start = 6.dp))
        Text(VidsText.duration(p.dur / 1000).ifBlank { "0:00" }, style = Type.meta, color = V.ink2, modifier = Modifier.align(Alignment.BottomEnd).padding(end = 6.dp))
        // Where you'd go, over the words while you turn.
        var said by remember { mutableStateOf("" to "") }
        if (pull.to != null) said = pull.words()
        if (held() > 0.02f) Row(
            Modifier.align(Alignment.TopCenter).offset(y = (-54).dp).graphicsLayer { val k = held(); alpha = k.coerceIn(0f, 1f); scaleX = 0.8f + 0.2f * k; scaleY = scaleX }
                .clip(CircleShape).background(V.sheet).border(1.dp, V.rim, CircleShape).padding(horizontal = 17.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Text(said.first, style = Type.header.copy(fontSize = 23.sp, fontWeight = FontWeight.Bold), color = ink, maxLines = 1)
            Text(said.second, style = Type.button, color = light, maxLines = 1)
        }
    }
}

@Composable
private fun RoundKey(icon: ImageVector, label: String, size: Dp, modifier: Modifier = Modifier, tint: androidx.compose.ui.graphics.Color = V.ink, onClick: () -> Unit) {
    Box(Modifier.press(to = 0.85f, onClick = onClick).size(48.dp).clip(CircleShape), contentAlignment = Alignment.Center) { Icon(icon, label, tint = tint, modifier = modifier.size(size)) }
}

/** The line being sung and the one after it, under the name; empty when the times aren't known. */
@Composable
internal fun LiveWords(v: Video, modifier: Modifier, size: Float = 16.5f, centre: Boolean = false) {
    val app = VidsApp.app
    val watch by app.player.watch.collectAsState()
    var found by remember(v.id) { mutableStateOf<Lyrics?>(null) }
    var looked by remember(v.id) { mutableStateOf(false) }
    val letters by app.settings.letters.flow.collectAsState()
    LaunchedEffect(v.id, watch != null, letters) { if (watch != null) { found = withContext(Dispatchers.IO) { app.songs.words(v) }; looked = true } }
    Box(modifier.fillMaxWidth().animateContentSize(tween(260, easing = Motion.IN)).height(if (looked && found?.isSynced != true) 0.dp else (size * 3).dp)) {
        val w = found?.takeIf { it.isSynced } ?: return@Box
        val p = rememberPlace(150)
        val at by remember(w) { derivedStateOf { w.lineAt(p.pos + 150) } }
        AnimatedContent(at, label = "live words", transitionSpec = {
            (slideInVertically(tween(320, easing = Motion.IN)) { it / 2 } + fadeIn(tween(240))) togetherWith (slideOutVertically(tween(260, easing = Motion.IN)) { -it / 2 } + fadeOut(tween(140)))
        }) { i ->
            Column(Modifier.fillMaxWidth(), horizontalAlignment = if (centre) Alignment.CenterHorizontally else Alignment.Start) {
                listOf(i, i + 1).forEachIndexed { n, line ->
                    Text(w.synced.getOrNull(line)?.text.orEmpty(), style = Type.cardTitle.copy(fontSize = size.sp, lineHeight = (size * 1.45f).sp), color = if (n == 0) V.ink else V.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun SongBar(v: Video, tight: Boolean, modifier: Modifier) {
    val player = VidsApp.app.player
    val p = rememberPlace()
    // Letting go stays where the finger was until the player is there.
    Column(modifier.fillMaxWidth()) {
        WaveBar(v.id, p, onSeek = { player.exo.seekTo(it); p.pos = it }, height = if (tight) 32.dp else 48.dp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(VidsText.duration(p.pos / 1000).ifBlank { "0:00" }, style = Type.meta, color = V.ink2)
            Text(VidsText.duration(p.dur / 1000).ifBlank { "0:00" }, style = Type.meta, color = V.ink2)
        }
    }
}

// ---- Up next, Lyrics, Related --------------------------------------------------------------------

@Composable
private fun PartTabs(on: String?, onPick: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().height(56.dp)) {
        PARTS.forEach { t ->
            val here = t == on
            Box(Modifier.weight(1f).fillMaxHeight().clickable { onPick(t) }, contentAlignment = Alignment.Center) {
                Text(t, style = Type.button, color = animateColorAsState(if (on == null || here) V.ink else V.ink2, tween(160), label = "part").value, maxLines = 1)
                val bar = animateFloatAsState(if (here) 1f else 0f, spring(dampingRatio = 0.75f, stiffness = 500f), label = "line")
                Box(Modifier.align(Alignment.BottomCenter).width(44.dp).height(3.dp).graphicsLayer { scaleX = bar.value; alpha = bar.value }.clip(RoundedCornerShape(50)).background(V.ink))
            }
        }
    }
}

/** Over the words: make them fill the screen, or send a few lines as a picture. */
@Composable
private fun WordsBar(onPick: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
    LettersSwitch()
    Pill(Icons.Rounded.Fullscreen, "Full screen") { onPick(true) }
    Pill(Icons.Outlined.Share, "Share") { onPick(false) }
}

/** Hindi or English letters, for songs whose words can be shown in both; the choice is kept for the next ones. */
@Composable
internal fun LettersSwitch(modifier: Modifier = Modifier) {
    val app = VidsApp.app
    val v = app.player.video.collectAsState().value ?: return
    val now by app.settings.letters.flow.collectAsState()
    var both by remember(v.id) { mutableStateOf(app.songs.both(v)) }
    // The words are looked up by the page beside this.
    LaunchedEffect(v.id) { while (!both) { delay(400); both = app.songs.both(v) } }
    if (!both) return
    Row(modifier.height(36.dp).clip(CircleShape).background(V.chip).padding(3.dp), verticalAlignment = Alignment.CenterVertically) {
        com.keval.music.core.Letters.entries.forEach { l ->
            val on = l.ordinal == now
            Box(
                Modifier.fillMaxHeight().clip(CircleShape).background(animateColorAsState(if (on) V.on else V.on.copy(alpha = 0f), tween(180), label = "letters").value)
                    .semantics { selected = on }.clickable(onClickLabel = if (l.ordinal == 0) "Hindi letters" else "English letters") { app.settings.letters.value = l.ordinal }.padding(horizontal = 13.dp),
                contentAlignment = Alignment.Center,
            ) { Text(l.word, style = Type.button, color = if (on) V.onInk else V.ink2) }
        }
    }
}

@Composable
private fun SidePart(nav: Nav, modifier: Modifier, onMenu: (Video) -> Unit) {
    var on by remember { mutableStateOf(PARTS[0]) }
    Column(modifier.fillMaxHeight().padding(end = 8.dp)) {
        PartTabs(on) { on = it }
        HorizontalDivider(color = V.line, thickness = 0.5.dp)
        var share by remember { mutableStateOf(false) }
        if (on == PARTS[1]) WordsBar { full -> if (full) nav.words = true else share = true }
        if (share) VidsApp.app.player.video.collectAsState().value?.let { ShareWords(it) { share = false } }
        Box(Modifier.weight(1f)) { Part(on, nav, onMenu, onLeave = {}) }
    }
}

@Composable
private fun Part(on: String, nav: Nav, onMenu: (Video) -> Unit, onLeave: () -> Unit) {
    AnimatedContent(on, label = "part", transitionSpec = {
        val way = PARTS.indexOf(targetState).compareTo(PARTS.indexOf(initialState))
        (slideInHorizontally(tween(300, easing = Motion.IN)) { way * it / 10 } + fadeIn(tween(200, 40))) togetherWith fadeOut(tween(100))
    }) { p ->
        when (p) {
            PARTS[1] -> Words()
            PARTS[2] -> Related(nav, onMenu, onLeave)
            else -> Queue(onMenu)
        }
    }
}

@Composable
private fun Queue(onMenu: (Video) -> Unit) {
    val player = VidsApp.app.player
    val up by player.upNext.collectAsState()
    val list = rememberLazyListState((up.place - 1).coerceAtLeast(0))
    val settings = VidsApp.app.settings
    val goesOn by settings.musicAutoplay.flow.collectAsState()
    LazyColumn(state = list, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
        items(up.queue, key = { it.id }) { v -> SongRow(v, onClick = { player.open(v) }, onMore = { onMenu(v) }, modifier = Modifier.animateItem()) }
        if (up.left.isEmpty()) item { Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) { Text(if (goesOn) "Songs like this one play next." else "Nothing plays after this song.", style = Type.body, color = V.ink2, textAlign = androidx.compose.ui.text.style.TextAlign.Center) } }
        item(key = "autoplay") {
            Row(Modifier.fillMaxWidth().clickable { settings.musicAutoplay.value = !goesOn }.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("Autoplay", style = Type.rowTitle, color = V.ink)
                    Text("Songs like these go on when your list ends", style = Type.meta, color = V.ink2)
                }
                androidx.compose.material3.Switch(goesOn, { settings.musicAutoplay.value = it }, colors = androidx.compose.material3.SwitchDefaults.colors(checkedTrackColor = V.link))
            }
        }
    }
}

/** The words, moving with the song where their times are known; a tap on a line goes there. */
@Composable
fun Words(size: Int = 21, tv: Boolean = false) {
    val app = VidsApp.app
    val video by app.player.video.collectAsState()
    val watch by app.player.watch.collectAsState()
    val v = video ?: return
    var found by remember(v.id) { mutableStateOf<Lyrics?>(null) }
    var looked by remember(v.id) { mutableStateOf(false) }
    // The song's length tells its versions apart, so it's waited for.
    val letters by app.settings.letters.flow.collectAsState()
    LaunchedEffect(v.id, watch != null, letters) { if (watch != null) { found = withContext(Dispatchers.IO) { app.songs.words(v) }; looked = true } }
    val w = found
    val ink = if (tv) TvColors.ink else V.ink
    val dim = if (tv) TvColors.ink2 else V.ink3
    val style = Type.header.copy(fontSize = size.sp, lineHeight = (size * 1.4f).sp)
    when {
        w == null || w.isEmpty -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            if (!looked) CircularProgressIndicator(color = dim, strokeWidth = 2.dp, modifier = Modifier.size(28.dp)) else Text("No words found for this song.", style = Type.body, color = dim)
        }
        w.instrumental && w.synced.isEmpty() && w.plain.isBlank() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Instrumental", style = style, color = dim) }
        w.isSynced -> {
            val p = rememberPlace(120)
            val at by remember(w) { derivedStateOf { w.lineAt(p.pos + 150) } }
            val list = rememberLazyListState()
            var scrolledAt by remember { mutableLongStateOf(0L) }
            LaunchedEffect(list) { androidx.compose.runtime.snapshotFlow { list.isScrollInProgress }.collect { if (it && !moving) scrolledAt = android.os.SystemClock.uptimeMillis() } }
            LaunchedEffect(at) {
                // Your own scrolling isn't pulled away from you.
                if (at >= 0 && android.os.SystemClock.uptimeMillis() - scrolledAt > 3_000) { moving = true; try { list.animateScrollToItem(at, -list.layoutInfo.viewportSize.height / 3) } finally { moving = false } }
            }
            LazyColumn(state = list, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 24.dp, vertical = 28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                itemsIndexed(w.synced) { i, l ->
                    val c by animateColorAsState(if (i == at) ink else dim, tween(260), label = "line")
                    Text(l.text.ifBlank { "♪" }, style = style, color = c, modifier = if (tv) Modifier else Modifier.fillMaxWidth().clickable { app.player.exo.seekTo(l.timeMs); p.pos = l.timeMs })
                }
            }
        }
        else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(24.dp)) { items(w.plain.lines()) { Text(it, style = Type.body.copy(fontSize = 17.sp, lineHeight = 28.sp), color = ink) } }
    }
}

/** The words are scrolling by themselves. */
private var moving = false

@Composable
private fun Related(nav: Nav, onMenu: (Video) -> Unit, onLeave: () -> Unit) {
    val video by VidsApp.app.player.video.collectAsState()
    val v = video ?: return
    val scope = rememberCoroutineScope()
    val pager = remember(v.id) { Pager(scope, { s: MusicShelf -> s.title }) { VidsApp.app.songs.related(v.id) }.also { it.load() } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 12.dp)) {
        items(pager.items, key = { it.title }) { s ->
            if (s.rows) Column(Modifier.padding(bottom = 18.dp)) {
                Text(s.title, style = Type.header, color = V.ink, modifier = Modifier.padding(start = 12.dp, bottom = 8.dp))
                s.songs.take(6).forEach { r -> SongRow(r, onClick = { onLeave(); nav.openSong(r) }, onMore = { onMenu(r) }) }
            } else Column(Modifier.padding(bottom = 20.dp)) {
                Text(s.title, style = Type.header, color = V.ink, modifier = Modifier.padding(start = 12.dp, bottom = 10.dp))
                LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) { items(s.items, key = { it.key }) { i -> MusicCard(i, 128.dp) { onLeave(); nav.openMusic(i) } } }
            }
        }
        item {
            if (pager.loading) MusicSkeleton()
            else if (pager.items.isEmpty()) EmptyBox("Nothing here yet", pager.error ?: "YouTube Music has nothing beside this song.")
        }
    }
}
