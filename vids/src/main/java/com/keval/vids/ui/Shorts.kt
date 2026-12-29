package com.keval.vids.ui

import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Reply
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.Comment
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.Player
import coil3.compose.AsyncImage
import com.keval.music.core.vids.Channel
import com.keval.music.core.vids.Quality
import com.keval.music.core.vids.Video
import com.keval.music.core.vids.VidsText
import com.keval.music.core.vids.Watch
import com.keval.vids.VidsApp
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.rounded.MoreHoriz
import com.keval.vids.player.Codecs
import com.keval.vids.player.Sources
import com.keval.vids.player.WatchTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val shadowText = TextStyle(shadow = androidx.compose.ui.graphics.Shadow(Color(0x99000000), blurRadius = 6f))

@Composable
fun ShortsScreen(model: AppModel, nav: Nav) {
    val app = VidsApp.app
    val pager = model.shorts
    LaunchedEffect(Unit) { pager.ensure() }
    val ctx = LocalContext.current
    val exo = remember { Sources.newPlayer(ctx, app.player.dataSources, focus = true).apply { repeatMode = Player.REPEAT_MODE_ONE } }
    val time = remember { WatchTime(exo, app.account) }
    var playing by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    val cache = remember { mutableStateMapOf<String, Watch>() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var comments by remember { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf<Video?>(null) }
    /** The Short you're on. */
    var on by remember { mutableIntStateOf(0) }

    DisposableEffect(Unit) {
        val l = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onRenderedFirstFrame() { ready = true }
        }
        exo.addListener(l)
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_STOP) exo.pause() }
        lifecycle.addObserver(obs)
        onDispose {
            lifecycle.removeObserver(obs)
            exo.removeListener(l)
            time.end()
            exo.release()
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            val d = exo.duration
            progress = if (d > 0) (exo.currentPosition.toFloat() / d).coerceIn(0f, 1f) else 0f
            time.tick()
            delay(100)
        }
    }

    // On a wide screen the Short stands upright in the middle.
    val wide = wideScreen
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        val items = pager.items
        if (items.isEmpty()) {
            when {
                pager.error != null -> ErrorBox(pager.error ?: "", onRetry = { pager.load() }, modifier = Modifier.align(Alignment.Center))
                else -> CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp, modifier = Modifier.align(Alignment.Center).size(42.dp))
            }
        } else {
            val start = remember { model.shortsStart?.let { id -> items.indexOfFirst { it.id == id }.coerceAtLeast(0) } ?: 0 }
            LaunchedEffect(Unit) { model.shortsStart = null }
            val state = rememberPagerState(initialPage = start) { pager.items.size }
            LaunchedEffect(state.currentPage, items.size) {
                if (state.currentPage >= items.size - 4) pager.more()
            }
            LaunchedEffect(state.currentPage) {
                val page = state.currentPage
                on = page
                val v = pager.items.getOrNull(page) ?: return@LaunchedEffect
                ready = false
                time.end()
                exo.stop()
                exo.clearMediaItems()
                val w = cache[v.id] ?: runCatching { app.player.details.get(v.id) }.getOrNull()?.also { cache[v.id] = it }
                if (w != null && state.currentPage == page) withContext(Dispatchers.Main) {
                    val picture = Quality.pick(w.sources, 1080, upright = true, rank = Codecs::rank) { Codecs.canPlay(it, upright = true) }
                    exo.setMediaSource(Sources.build(app.player.dataSources, w, picture, null))
                    time.begin(w.video.copy(short = true), 0)
                    exo.prepare()
                    if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                        app.player.exo.pause()
                        exo.play()
                    }
                    app.library.watched(w.video.copy(short = true))
                }
                // The next one is made ready halfway through this one, not for every Short swiped past.
                while (exo.duration <= 0 || exo.currentPosition < exo.duration / 2) delay(200)
                if (!app.player.details.resting) listOfNotNull(pager.items.getOrNull(page + 1)).forEach { n ->
                    if (cache[n.id] == null) launch { runCatching { app.player.details.get(n.id) }.getOrNull()?.let { cache[n.id] = it } }
                }
            }
            VerticalPager(state = state, key = { pager.items[it].id }, modifier = Modifier.fillMaxSize()) { page ->
                val v = pager.items[page].filled(cache[pager.items[page].id])
                val current = page == state.currentPage
                var tapKey by remember { mutableIntStateOf(0) }
                Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures(onTap = { if (exo.isPlaying) exo.pause() else exo.play(); tapKey++ }) }) {
                    AsyncImage(v.image, null, contentScale = if (wide) ContentScale.Fit else ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    if (current) PlayerSurface(exo, Modifier.fillMaxSize())
                    if (current && !ready) CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp, modifier = Modifier.align(Alignment.Center).size(40.dp))
                    PlayPauseFlash(tapKey, playing, Modifier.align(Alignment.Center))
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0x40000000), 0.15f to Color.Transparent, 0.65f to Color.Transparent, 1f to Color(0x8C000000))))
                    ShortInfo(
                        v, likes = cache[v.id]?.likes ?: -1,
                        onChannel = { nav.openChannel(v.channelUrl, v.channel) },
                        onComments = { comments = v.id },
                        modifier = Modifier.align(Alignment.BottomStart),
                    )
                    if (current) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(2.dp).background(Color(0x4DFFFFFF))) {
                        Box(Modifier.fillMaxWidth(progress).height(2.dp).background(V.red))
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().statusBarsPadding().height(52.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f))
            IconButton(onClick = { nav.push(Page.Search) }) { Icon(Icons.Outlined.Search, "Search", tint = Color.White, modifier = Modifier.size(26.dp)) }
            IconButton(onClick = { menu = pager.items.getOrNull(on) }) { Icon(Icons.Rounded.MoreHoriz, "More", tint = Color.White, modifier = Modifier.size(26.dp)) }
        }
    }
    comments?.let { id -> CommentsSheet(id, onDismiss = { comments = null }) }
    menu?.let { v -> VideoMenu(v, onDismiss = { menu = null }, onChannel = { nav.openChannel(v.channelUrl, v.channel) }) }
}

/** YouTube's own Shorts list gives little more than the video: the rest comes with its details. */
fun Video.filled(w: Watch?): Video = if (w == null || (title.isNotBlank() && channel.isNotBlank())) this
    else w.video.copy(short = true, title = title.ifBlank { w.video.title }, thumb = thumb.ifBlank { w.video.thumb })

@Composable
private fun PlayPauseFlash(key: Int, playing: Boolean, modifier: Modifier) {
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(key) { if (key > 0) { show = true; delay(550); show = false } }
    AnimatedVisibility(show, enter = fadeIn() + scaleIn(initialScale = 0.6f), exit = fadeOut(), modifier = modifier) {
        Box(Modifier.size(76.dp).clip(CircleShape).background(Color(0x66000000)), contentAlignment = Alignment.Center) {
            Icon(if (playing) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, null, tint = Color.White, modifier = Modifier.size(46.dp))
        }
    }
}

@Composable
private fun ShortInfo(v: Video, likes: Long, onChannel: () -> Unit, onComments: () -> Unit, modifier: Modifier) {
    val lib = VidsApp.app.library
    val data by lib.data.collectAsState()
    val ctx = LocalContext.current
    val liked = data.likes(v.id)
    val dislikedSet by VidsApp.app.account.disliked.collectAsState()
    val disliked = v.id in dislikedSet
    val subscribed = data.subs.any { it.url.trimEnd('/') == v.channelUrl.trimEnd('/') }
    Row(modifier.fillMaxWidth().padding(start = 12.dp, end = 6.dp, bottom = 16.dp), verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f).padding(bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(v.channelAvatar, v.channel, 32.dp, Modifier.clickable(onClick = onChannel))
                Text(
                    "@" + v.channel.replace(" ", "").lowercase(), color = Color.White, style = Type.button.merge(shadowText), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp).weight(1f, fill = false).clickable(onClick = onChannel),
                )
                if (v.channelUrl.isNotBlank()) Box(
                    Modifier.height(32.dp).clip(RoundedCornerShape(50)).background(if (subscribed) Color(0x33FFFFFF) else Color.White)
                        .clickable { lib.toggleSub(Channel(v.channelUrl, v.channel, v.channelAvatar)) }.padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(if (subscribed) "Subscribed" else "Subscribe", color = if (subscribed) Color.White else Color(0xFF0F0F0F), style = Type.button.copy(fontSize = 13.sp)) }
            }
            Text(v.title, color = Color.White, style = Type.body.merge(shadowText), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Column(Modifier.padding(start = 6.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Rail(if (liked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder, if (likes > 0) VidsText.count(likes + if (liked) 1 else 0) else "Like", on = liked) { lib.toggleLiked(v) }
            Rail(if (disliked) Icons.Filled.ThumbDown else Icons.Outlined.ThumbDown, "Dislike", on = disliked) { VidsApp.app.account.dislike(v, !disliked) }
            Rail(Icons.Outlined.Comment, "Comments") { onComments() }
            val saved = data.later.any { it.id == v.id }
            Rail(if (saved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder, if (saved) "Saved" else "Save", on = saved) { lib.toggleLater(v) }
            Rail(Icons.AutoMirrored.Outlined.Reply, "Share", mirror = true) { share(ctx, v.title, "https://www.youtube.com/shorts/${v.id}") }
        }
    }
}

@Composable
private fun Rail(icon: ImageVector, label: String, mirror: Boolean = false, on: Boolean = false, onClick: () -> Unit) {
    Column(Modifier.clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(width = 52.dp, height = 40.dp), contentAlignment = Alignment.Center) {
            // A soft dark edge keeps it readable on a bright picture.
            Icon(icon, null, tint = Color(0x59000000), modifier = Modifier.size(33.dp).graphicsLayer { scaleX = if (mirror) -1f else 1f })
            Icon(icon, label, tint = Color.White, modifier = Modifier.size(30.dp).hop(on).graphicsLayer { scaleX = if (mirror) -1f else 1f })
        }
        Text(label, color = Color.White, style = Type.meta.copy(fontWeight = FontWeight.Medium).merge(shadowText), modifier = Modifier.padding(top = 1.dp))
    }
}
