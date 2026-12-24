@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.keval.vids.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.Lyrics
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.OndemandVideo
import androidx.compose.material.icons.outlined.Radio
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import com.keval.music.core.vids.MusicItem
import com.keval.music.core.vids.MusicShelf
import com.keval.music.core.vids.Video
import com.keval.music.core.vids.VidsText
import com.keval.vids.VidsApp
import com.keval.vids.data.Feeds

/** Video or Music, at the top right of Home; up from the first row gets there. */
@Composable
fun TvSideSwitch(nav: Nav) {
    Row(Modifier.clip(RoundedCornerShape(50)).background(TvColors.card).padding(4.dp).focusGroup()) {
        listOf("Video" to Icons.Rounded.PlayArrow, "Music" to Icons.Outlined.MusicNote).forEachIndexed { i, (label, icon) ->
            var focused by remember { mutableStateOf(false) }
            val mine = if (i == 0) 1f - nav.side.value else nav.side.value
            val ink = if (focused) Color.Black else lerp(TvColors.ink2, Color.Black, mine.coerceIn(0f, 1f))
            Row(
                Modifier.height(38.dp).clip(RoundedCornerShape(50)).background(if (focused) Color.White else TvColors.ink.copy(alpha = mine.coerceIn(0f, 1f) * 0.92f))
                    .then(if (focused) Modifier.border(2.dp, V.red, RoundedCornerShape(50)) else Modifier)
                    .onFocusChanged { focused = it.isFocused }.tvClick({ nav.goSide(i == 1) }).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon, null, tint = ink, modifier = Modifier.size(20.dp))
                Text(label, color = ink, fontSize = 16.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 6.dp))
            }
        }
    }
}

// ---- Cards and rows ------------------------------------------------------------------------------

@Composable
fun TvMusicCard(i: MusicItem, size: Dp = 150.dp, spot: String? = null, fr: FocusRequester? = null, onFocus: (() -> Unit)? = null, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.07f else 1f, label = "music")
    val shape = if ((i as? MusicItem.Group)?.kind == MusicItem.Kind.ARTIST) CircleShape else RoundedCornerShape(12.dp)
    val self = remember { FocusRequester() }
    val menu = LocalTvMenu.current
    Column(
        Modifier.width(size).zIndex(if (focused) 1f else 0f).grow { scale }.focusRequester(self).then(if (fr != null) Modifier.focusRequester(fr) else Modifier)
            .tvSpot(spot).onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocus?.invoke() }
            .tvClick(onClick, (i as? MusicItem.Song)?.let { s -> { menu(TvMenuFor(s.video, self, false)) } }),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(shape).background(TvColors.card).then(if (focused) Modifier.border(3.dp, Color.White, shape) else Modifier), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.MusicNote, null, tint = TvColors.ink2, modifier = Modifier.size(36.dp))
            if (i.art.isNotBlank()) AsyncImage(i.art, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Text(i.title, color = if (focused) Color.White else Color(0xFFE2E2E2), fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 9.dp))
        Text(i.sub, color = TvColors.ink2, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A mood or a kind of music: words on a button. */
@Composable
private fun TvMood(g: MusicItem.Group, spot: String, fr: FocusRequester?, onFocus: () -> Unit, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Box(
        Modifier.height(52.dp).clip(RoundedCornerShape(12.dp)).background(if (focused) Color.White else TvColors.card).then(if (fr != null) Modifier.focusRequester(fr) else Modifier)
            .tvSpot(spot).onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocus() }.tvClick(onClick).padding(horizontal = 22.dp),
        contentAlignment = Alignment.Center,
    ) { Text(g.title, color = if (focused) Color.Black else TvColors.ink, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1) }
}

@Composable
fun TvMusicShelf(s: MusicShelf, nav: Nav, name: String = s.title, fr: FocusRequester? = null, onFocus: (MusicItem) -> Unit = {}) {
    if (s.items.isEmpty()) return
    val moods = s.items.all { (it as? MusicItem.Group)?.kind == MusicItem.Kind.PAGE }
    Column {
        if (s.title.isNotBlank()) TvRowTitle(s.title)
        TvRow(s.items, { it.key }, gap = if (moods) 12.dp else 18.dp) { i, m ->
            val spot = "$name/${m.key}"
            if (moods) TvMood(m as MusicItem.Group, spot, if (i == 0) fr else null, { onFocus(m) }) { nav.openMusic(m) }
            else TvMusicCard(m, spot = spot, fr = if (i == 0) fr else null, onFocus = { onFocus(m) }) { nav.openMusic(m) }
        }
    }
}

/** What the remote is on, in large letters at the top. */
@Composable
private fun TvMusicTop(on: MusicItem?, fallback: String) {
    AnimatedContent(on, contentKey = { it?.key }, label = "top", transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(120)) }, modifier = Modifier.padding(start = TV_START, top = TV_TOP + 4.dp).width(560.dp).height(84.dp)) { i ->
        Column {
            Text(i?.title ?: fallback, color = Color.White, fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(i?.sub.orEmpty(), color = TvColors.ink2, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

// ---- Pages ---------------------------------------------------------------------------------------

@Composable
private fun Shelves(first: List<MusicShelf>, pager: Pager<MusicShelf>, nav: Nav, title: String) {
    LaunchedEffect(pager) { pager.ensure() }
    val all = first + pager.items
    val fr = remember { FocusRequester() }
    TvFocus(fr, key = all.isNotEmpty(), enabled = all.isNotEmpty())
    var on by keep("on") { mutableStateOf<MusicItem?>(null) }
    if (all.isEmpty() && pager.error != null) { Column(Modifier.padding(start = TV_START, top = 200.dp)) { TvEmpty(pager.error ?: "", "Try again") { pager.load() } }; return }
    val list = rememberLazyListState()
    LoadMore(list, pager)
    Column(Modifier.fillMaxSize()) {
        TvMusicTop(on ?: all.firstOrNull()?.items?.firstOrNull(), title)
        TvPin(40.dp) {
            LazyColumn(Modifier.weight(1f), state = list, contentPadding = PaddingValues(top = 6.dp, bottom = 60.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                itemsIndexed(all, key = { i, s -> "$i/${s.title}" }) { i, s -> TvMusicShelf(s, nav, "$i/${s.title}", if (i == 0) fr else null) { on = it } }
                item { TvFooter(pager) }
            }
        }
    }
}

@Composable
fun TvMusicHome(model: AppModel, nav: Nav) {
    val data by VidsApp.app.library.data.collectAsState()
    val pager = model.music(Feeds.ALL)
    val own = pager.items.any { it.title.equals(AGAIN, ignoreCase = true) }
    val again = if (own || data.songs.isEmpty()) emptyList() else listOf(MusicShelf(AGAIN, data.songs.take(20).map { MusicItem.Song(it) }))
    // The moods are in Explore, where they have room.
    Shelves(again, pager, nav, "Music")
}

@Composable
fun TvMusicShelves(title: String, pager: Pager<MusicShelf>, nav: Nav) = Shelves(emptyList(), pager, nav, title)

@Composable
fun TvMusicLibrary(model: AppModel, nav: Nav) {
    val app = VidsApp.app
    val data by app.library.data.collectAsState()
    val signedIn = app.account.state.collectAsState().value.signedIn
    val pager = model.musicLibrary()
    val mine = listOfNotNull(
        if (data.songs.isNotEmpty()) MusicShelf("Played here", data.songs.map { MusicItem.Song(it) }) else null,
        if (signedIn) MusicShelf("Liked", listOf(com.keval.music.core.vids.MusicCatalog.LIKED)) else null,
    )
    if (mine.isEmpty() && pager.loaded && pager.items.isEmpty()) {
        val fr = remember { FocusRequester() }
        TvFocus(fr)
        Column(Modifier.padding(start = TV_START, top = 180.dp)) {
            Text("Sign in to see your YouTube Music playlists, albums and artists here.", color = TvColors.ink2, fontSize = 18.sp, modifier = Modifier.padding(bottom = 18.dp))
            TvButton("Sign in", fr = fr) { nav.goTab(13) }
        }
    } else Shelves(mine, pager, nav, "Library")
}

@Composable
fun TvMusicGroup(group: MusicItem.Group, model: AppModel, nav: Nav) {
    val s = keep("group") { GroupState(group, model.scope) }
    if (group.kind == MusicItem.Kind.PAGE) { Shelves(emptyList(), s.pager, nav, group.title); return }
    val songs = remember(s.pager.items) { s.songs }
    val whole = group.kind != MusicItem.Kind.ARTIST
    val rest = if (whole) s.pager.items.filter { !it.rows || it.songs.isEmpty() } else s.pager.items
    val fr = remember { FocusRequester() }
    TvFocus(fr, key = songs.isNotEmpty() || rest.isNotEmpty(), enabled = songs.isNotEmpty() || rest.isNotEmpty())
    val list = rememberLazyListState()
    LoadMore(list, s.pager)
    TvPin(190.dp) {
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(top = TV_TOP, bottom = 60.dp)) {
            item(key = "head") {
                Row(Modifier.padding(start = TV_START, end = TV_END, bottom = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(190.dp).clip(if (whole) RoundedCornerShape(12.dp) else CircleShape).background(TvColors.card)) {
                        AsyncImage(group.art.ifBlank { s.head?.art.orEmpty() }, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                    Column(Modifier.weight(1f).padding(start = 28.dp)) {
                        Text(s.title, color = Color.White, fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val sub = listOf(s.head?.sub?.ifBlank { null } ?: group.sub, s.head?.about.orEmpty()).filter { it.isNotBlank() }.joinToString("  ·  ")
                        Text(sub, color = TvColors.ink2, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp, bottom = 18.dp))
                        if (songs.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            TvButton("Play", Icons.Rounded.PlayArrow, fr = fr, spot = "play") { nav.openSong(songs.first(), songs, s.title) }
                            TvButton("Shuffle", Icons.Rounded.Shuffle, spot = "shuffle") { val m = songs.shuffled(); nav.openSong(m.first(), m, s.title) }
                        }
                    }
                }
            }
            if (whole) itemsIndexed(songs, key = { _, v -> v.id }) { i, v -> TvSongRow(i + 1, v, "song/${v.id}") { nav.openSong(v, songs, s.title) } }
            itemsIndexed(rest, key = { i, r -> "$i/${r.title}" }) { i, r -> Box(Modifier.padding(top = 14.dp)) { TvMusicShelf(r, nav, "$i/${r.title}", if (songs.isEmpty() && i == 0) fr else null) } }
            item { TvFooter(s.pager) }
        }
    }
}

@Composable
private fun TvSongRow(number: Int, v: Video, spot: String, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val ink = if (focused) Color.Black else TvColors.ink
    val sub = if (focused) Color(0xFF4A4A4A) else TvColors.ink2
    val self = remember { FocusRequester() }
    val menu = LocalTvMenu.current
    Row(
        Modifier.padding(start = TV_START - 12.dp, end = TV_END - 12.dp).fillMaxWidth().height(58.dp).clip(RoundedCornerShape(12.dp)).background(if (focused) Color.White else Color.Transparent)
            .focusRequester(self).tvSpot(spot).onFocusChanged { focused = it.isFocused }.tvClick(onClick) { menu(TvMenuFor(v, self, false)) }.padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("$number", color = sub, fontSize = 15.sp, modifier = Modifier.width(36.dp))
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(6.dp)).background(TvColors.card)) { AsyncImage(v.image, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
        Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            Text(v.title, color = ink, fontSize = 17.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(v.channel, color = sub, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(VidsText.duration(v.durationSec), color = sub, fontSize = 14.sp)
    }
}

/** What a search on the Music side found, a row for each kind. */
@Composable
fun TvMusicFound(pager: Pager<MusicItem>, query: String, nav: Nav) {
    when {
        pager.loading && pager.items.isEmpty() -> Box(Modifier.fillMaxWidth().padding(30.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = TvColors.ink2, modifier = Modifier.size(36.dp)) }
        pager.items.isEmpty() -> Text(pager.error ?: "No results for \"$query\". Try other words.", color = TvColors.ink2, fontSize = 17.sp, modifier = Modifier.padding(top = 26.dp))
        else -> Column(Modifier.padding(top = 20.dp).offset(x = -TV_START)) {
            fun of(k: MusicItem.Kind) = pager.items.filter { (it as? MusicItem.Group)?.kind == k }
            listOf(
                "Songs" to pager.items.filterIsInstance<MusicItem.Song>(), "Albums" to of(MusicItem.Kind.ALBUM), "Artists" to of(MusicItem.Kind.ARTIST), "Playlists" to of(MusicItem.Kind.PLAYLIST),
            ).forEach { (t, l) -> TvMusicShelf(MusicShelf(t, l), nav, "found/$t") }
        }
    }
}

// ---- The song playing ----------------------------------------------------------------------------

/** The song on the TV: cover and buttons, with what's next or the words below. Back leaves it playing. */
@Composable
fun TvSong(nav: Nav) {
    val app = VidsApp.app
    val player = app.player
    val video by player.video.collectAsState()
    val v = video ?: return
    val up by player.upNext.collectAsState()
    val playing by player.playing.collectAsState()
    val loading by player.loading.collectAsState()
    val error by player.error.collectAsState()
    val loop by player.loop.collectAsState()
    val data by app.library.data.collectAsState()
    val place = rememberPlace(250)
    var words by remember { mutableStateOf(false) }
    val play = remember { FocusRequester() }
    FocusOnce(play)
    BackHandler { nav.watchOpen = false }
    // Some boxes stop the app when their screen saver starts, and the music with it.
    val view = LocalView.current
    DisposableEffect(playing) { view.keepScreenOn = playing; onDispose { view.keepScreenOn = false } }
    Column(
        Modifier.fillMaxSize().background(TvColors.bg).onPreviewKeyEvent { e ->
            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (e.key) {
                Key.MediaPlayPause -> player.toggle()
                Key.MediaPlay -> player.exo.play()
                Key.MediaPause -> player.exo.pause()
                Key.MediaNext -> player.next()
                Key.MediaPrevious -> player.previous()
                Key.MediaFastForward -> player.seekBy(app.settings.skipSec.value * 1000L)
                Key.MediaRewind -> player.seekBy(-app.settings.skipSec.value * 1000L)
                else -> return@onPreviewKeyEvent false
            }
            true
        },
    ) {
        Row(Modifier.padding(start = 56.dp, end = 56.dp, top = 40.dp).height(262.dp)) {
            Crossfade(v, animationSpec = tween(360), label = "cover") { s ->
                Box(Modifier.size(250.dp).clip(RoundedCornerShape(12.dp)).background(TvColors.card)) { AsyncImage(s.image, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
            }
            Column(Modifier.weight(1f).fillMaxHeight().padding(start = 34.dp), verticalArrangement = Arrangement.Center) {
                Text(v.title.ifBlank { "Loading" }, color = Color.White, fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(error?.takeIf { it != "retry" } ?: v.channel, color = TvColors.ink2, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp, bottom = 14.dp))
                TvSeekBar(place.pos, place.dur, place.buffered, live = false, onSeek = { player.exo.seekTo(it); place.pos = it }, onToggle = { player.toggle() })
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (error != null && error != "retry") TvRound(Icons.Rounded.Repeat, "Try again", fr = play) { player.retry() }
                    else TvRound(if (playing || loading) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing || loading) "Pause" else "Play", fr = play) { player.toggle() }
                    TvRound(Icons.Rounded.SkipPrevious, "Previous") { player.previous() }
                    TvRound(Icons.Rounded.SkipNext, "Next") { player.next() }
                    TvRound(Icons.Rounded.Shuffle, "Shuffle") { player.shuffle() }
                    TvRound(if (loop) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, if (loop) "Repeat is on" else "Repeat") { player.setLoop(!loop) }
                    val liked = data.liked.any { it.id == v.id }
                    TvRound(if (liked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp, if (liked) "Liked" else "Like") { app.library.toggleLiked(v) }
                    TvRound(Icons.Outlined.Radio, "Radio") { player.openSong(v) }
                    TvRound(Icons.Outlined.Lyrics, if (words) "Up next" else "Lyrics") { words = !words }
                    TvRound(Icons.Outlined.OndemandVideo, "Video") { player.showPicture(true) }
                }
            }
        }
        Crossfade(words, Modifier.weight(1f).fillMaxWidth(), animationSpec = tween(260), label = "below") { w ->
            if (w) Box(Modifier.fillMaxSize().padding(horizontal = 32.dp)) { Words(size = 24, tv = true) }
            else Column(Modifier.padding(start = 56.dp - TV_START, top = 10.dp)) {
                TvRowTitle(if (up.title.isNotBlank() && up.left.isNotEmpty()) "Up next in ${up.title}" else "Up next")
                TvRow(up.left.take(40), { it.id }) { _, s -> TvMusicCard(MusicItem.Song(s), size = 124.dp) { player.open(s) } }
            }
        }
    }
}
