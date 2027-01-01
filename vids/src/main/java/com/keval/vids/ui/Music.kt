package com.keval.vids.ui

import androidx.compose.runtime.DisposableEffect
import com.keval.vids.data.local
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.foundation.border
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.automirrored.outlined.PlaylistPlay
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Radio
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.keval.music.core.vids.Feed
import com.keval.music.core.vids.MusicItem
import com.keval.music.core.vids.MusicPage
import com.keval.music.core.vids.MusicShelf
import com.keval.music.core.vids.Video
import com.keval.music.core.vids.VidsText
import com.keval.vids.VidsApp
import com.keval.vids.data.Feeds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ---- Pieces --------------------------------------------------------------------------------------

/** A square cover (or the wide picture of a music video, cut square). */
@Composable
fun SongCover(v: Video, modifier: Modifier, corner: Dp, flies: Boolean = false, large: Boolean = false) {
    Box((if (flies) modifier.flies(v.id, v.image, corner) else modifier).clip(RoundedCornerShape(corner)).background(V.chip)) {
        AsyncImage(v.image, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        if (large) LargePicture(v)
    }
}

/** The picture as large as there is, over the usual one that's there already; without one that stays. */
@Composable
fun LargePicture(v: Video) = AsyncImage(v.largeImage, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())

/** Three bars that move while the song plays. */
@Composable
fun PlayingBars(playing: Boolean, tint: Color, modifier: Modifier = Modifier) {
    val still = remember { listOf(0.45f, 0.8f, 0.6f) }
    val t = rememberInfiniteTransition(label = "bars")
    val moves = if (playing) listOf(520, 380, 610).mapIndexed { i, ms -> t.animateFloat(0.25f, 1f, infiniteRepeatable(tween(ms, easing = LinearEasing), RepeatMode.Reverse), label = "bar$i") } else null
    Box(modifier.semantics { contentDescription = if (playing) "Playing" else "Paused" }.drawBehind {
        val w = size.width / 5
        for (i in 0..2) { val h = size.height * (moves?.get(i)?.value ?: still[i]); drawRoundRect(tint, Offset(i * w * 2, size.height - h), Size(w, h), CornerRadius(w / 2)) }
    })
}

/** A song in a list: its cover (or its number), name and singer. The one playing shows it. */
@Composable
fun SongRow(v: Video, onClick: () -> Unit, onMore: (() -> Unit)?, modifier: Modifier = Modifier, number: Int = 0, note: String = "") {
    val player = VidsApp.app.player
    val now by player.video.collectAsState()
    val playing by player.playing.collectAsState()
    val here = now?.id == v.id
    Row(modifier.fillMaxWidth().height(66.dp).press(to = 0.98f, onClick = onClick).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
            if (number > 0) { if (!here) Text("$number", style = Type.body, color = V.ink2) }
            else {
                SongCover(v, Modifier.fillMaxSize(), 14.dp, flies = true)
                if (here) Box(Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp)).background(Color(0x99000000)))
            }
            if (here) PlayingBars(playing, if (number > 0) V.red else Color.White, Modifier.size(18.dp))
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(v.title, style = Type.rowTitle, color = V.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOf(v.channel, note.ifBlank { VidsText.duration(v.durationSec) }).filter { it.isNotBlank() }.joinToString(" · "), style = Type.meta, color = V.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (onMore != null) Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onMore), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.MoreVert, "More", tint = V.ink, modifier = Modifier.size(20.dp)) }
        else Spacer(Modifier.width(12.dp))
    }
}

/** An album, playlist, artist, or a song on a card. */
@Composable
fun MusicCard(i: MusicItem, width: Dp, onClick: () -> Unit) {
    val artist = (i as? MusicItem.Group)?.kind == MusicItem.Kind.ARTIST
    Column(Modifier.width(width).press(to = 0.96f, onClick = onClick), horizontalAlignment = if (artist) Alignment.CenterHorizontally else Alignment.Start) {
        if (i is MusicItem.Song) SongCover(i.video, Modifier.fillMaxWidth().aspectRatio(1f), ROUND, flies = true)
        else Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(if (artist) CircleShape else RoundedCornerShape(ROUND)).background(V.chip), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.MusicNote, null, tint = V.ink3, modifier = Modifier.size(36.dp))
            if (i.art.isNotBlank()) AsyncImage(i.art, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Text(i.title, style = Type.rowTitle, color = V.ink, maxLines = if (artist) 1 else 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
        if (i.sub.isNotBlank()) Text(i.sub, style = Type.meta, color = V.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
private fun MusicHeader(title: String, onMore: (() -> Unit)? = null) {
    if (title.isBlank() && onMore == null) return
    Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 16.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = Type.header, color = V.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 12.dp))
        if (onMore != null) OutlinePill("More", onMore)
    }
}

/** One titled row of the Music side: songs in short lists, moods as buttons, everything else as cards. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Shelf(s: MusicShelf, nav: Nav, onMenu: (Video) -> Unit) {
    val width = LocalConfiguration.current.screenWidthDp.dp - if (sideTabs) 88.dp else 0.dp
    val wide = wideScreen
    Column(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 20.dp)) {
        MusicHeader(s.title, s.more?.let { m -> { nav.openMusic(m) } })
        val pages = s.items.all { (it as? MusicItem.Group)?.kind == MusicItem.Kind.PAGE }
        when {
            pages -> {
                val across = if (width >= 900.dp) 5 else if (wide) 4 else 2
                FlowRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), maxItemsInEachRow = across) {
                    s.items.forEach { i ->
                        Box(Modifier.weight(1f).height(54.dp).press(to = 0.96f) { nav.openMusic(i) }.clip(RoundedCornerShape(18.dp)).background(V.chip).padding(horizontal = 14.dp), contentAlignment = Alignment.CenterStart) {
                            Text(i.title, style = Type.chip, color = V.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    repeat((across - s.items.size % across) % across) { Spacer(Modifier.weight(1f)) }
                }
            }
            s.rows && s.songs.isNotEmpty() -> {
                val songs = s.songs
                val rows = minOf(if (wide) 2 else 4, songs.size)
                val across = if (width >= 840.dp) 3 else if (wide) 2 else 1
                val inside = width - 28.dp - 8.dp
                val each = if (songs.size <= rows * across) inside / across else (inside - 26.dp) / across
                LazyHorizontalGrid(GridCells.Fixed(rows), Modifier.padding(horizontal = 14.dp).glass(28.dp).fillMaxWidth().height(66.dp * rows + 14.dp), contentPadding = PaddingValues(horizontal = 4.dp, vertical = 7.dp)) {
                    items(songs, key = { it.id }) { v -> SongRow(v, onClick = { nav.openSong(v) }, onMore = { onMenu(v) }, modifier = Modifier.width(each)) }
                }
            }
            else -> {
                val card = if (wide) 164.dp else 148.dp
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(s.items, key = { it.key }) { i -> MusicCard(i, card) { nav.openMusic(i) } }
                }
            }
        }
    }
}

private fun LazyListScope.shelves(all: List<MusicShelf>, nav: Nav, onMenu: (Video) -> Unit) =
    itemsIndexed(all, key = { i, s -> "$i/${s.title}" }, contentType = { _, s -> s.rows }) { _, s -> Shelf(s, nav, onMenu) }

/** Grey covers while a page loads. */
@Composable
fun MusicSkeleton() {
    val light = rememberShimmer(V.chip, V.line).block
    Column(Modifier.fillMaxWidth().padding(start = 12.dp, top = 8.dp)) {
        repeat(3) {
            Box(Modifier.width(150.dp).height(20.dp).clip(RoundedCornerShape(6.dp)).then(light))
            Row(Modifier.padding(top = 14.dp, bottom = 30.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                repeat(if (wideScreen) 7 else 3) {
                    Column {
                        Box(Modifier.size(148.dp).clip(RoundedCornerShape(ROUND)).then(light))
                        Box(Modifier.padding(top = 10.dp).width(100.dp).height(12.dp).clip(RoundedCornerShape(4.dp)).then(light))
                    }
                }
            }
        }
    }
}

@Composable
private fun MusicFooter(pager: Pager<*>) {
    when {
        pager.loading && pager.items.isEmpty() -> MusicSkeleton()
        else -> ListFooter(pager)
    }
}

// ---- Pages ---------------------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicHome(model: AppModel, nav: Nav) {
    val mood = model.mood
    val pager = model.music(mood)
    val list = model.musicLists.getOrPut(mood) { LazyListState() }
    val data by VidsApp.app.library.data.collectAsState()
    LaunchedEffect(pager) { pager.ensure() }
    val again = remember { nav.again }
    LaunchedEffect(nav.again) { if (nav.again != again) { if (list.firstVisibleItemIndex > 6) list.scrollToItem(6); list.animateScrollToItem(0) } }
    LoadMore(list, pager)
    var menu by remember { mutableStateOf<Video?>(null) }
    val all = remember(pager.items, data.songs, mood) {
        val own = pager.items.any { it.title.equals(AGAIN, ignoreCase = true) }
        if (mood == Feeds.ALL && !own && data.songs.isNotEmpty()) listOf(MusicShelf(AGAIN, data.songs.take(20).map { MusicItem.Song(it) })) + pager.items else pager.items
    }
    // The first row of covers gives the big cards; what doesn't fit there stays in its row.
    val top = remember(all) { all.firstOrNull { s -> !s.rows && s.items.size >= 2 && s.items.none { (it as? MusicItem.Group)?.kind == MusicItem.Kind.PAGE } } ?: all.firstOrNull { it.rows && it.items.size >= 8 } }
    val hero = remember(top) { top?.items?.take(HEROES).orEmpty().map { i -> HeroItem((i as? MusicItem.Song)?.video?.id ?: i.key, i.title, i.sub, i.art, wide = false, label = top?.title.orEmpty()) { nav.openMusic(i) } } }
    val rest = remember(all, top) { all.mapNotNull { s -> if (s !== top || s.rows) s else s.copy(items = s.items.drop(HEROES)).takeIf { it.items.size > 1 } } }
    val cards = rememberHero(hero.size)
    val pictures = hero.map { it.image }
    val shine = remember(pictures, cards) { if (pictures.isEmpty()) null else HeroLight(pictures, cards) }
    DisposableEffect(shine) { nav.heroLight = shine; onDispose { if (nav.heroLight === shine) nav.heroLight = null } }
    Column(Modifier.fillMaxSize()) {
        HomeBar(nav)
        PullToRefreshBox(isRefreshing = pager.refreshing, onRefresh = { pager.load(refresh = true) }, modifier = Modifier.weight(1f)) {
            LazyColumn(state = list, modifier = Modifier.fillMaxSize()) {
                item(key = "hero", contentType = "hero") { if (hero.isNotEmpty()) Hero(hero, cards) { nav.seen = it } else if (pager.loading) HeroSkeleton(cover = true) }
                item(key = "chips") { ChipRow(listOf(Feeds.ALL) + model.moods.map { it.title }, mood, onSelect = { model.mood = it }, modifier = Modifier.padding(top = 16.dp, bottom = 12.dp)) }
                shelves(rest, nav) { menu = it }
                item { MusicFooter(pager) }
            }
        }
    }
    menu?.let { SongMenu(it, nav) { menu = null } }
}

const val AGAIN = "Listen again"
private const val HEROES = 6

@Composable
fun MusicExplore(model: AppModel, nav: Nav) {
    val pager = model.musicExplore()
    val list = model.musicLists.getOrPut("explore") { LazyListState() }
    LaunchedEffect(pager) { pager.ensure() }
    var menu by remember { mutableStateOf<Video?>(null) }
    Column(Modifier.fillMaxSize()) {
        TopBar("Explore", onBack = null) { SearchAction(nav) }
        LazyColumn(state = list, modifier = Modifier.weight(1f)) {
            shelves(pager.items, nav) { menu = it }
            item { MusicFooter(pager) }
        }
    }
    menu?.let { SongMenu(it, nav) { menu = null } }
}

/** Your playlists, albums and artists from YouTube Music, and what you liked and played here. */
@Composable
fun MusicLibrary(model: AppModel, nav: Nav) {
    val app = VidsApp.app
    val pager = model.musicLibrary()
    val data by app.library.data.collectAsState()
    val signedIn = app.account.state.collectAsState().value.signedIn
    LaunchedEffect(pager) { pager.ensure() }
    var menu by remember { mutableStateOf<Video?>(null) }
    Column(Modifier.fillMaxSize()) {
        TopBar("Library", onBack = null) { SearchAction(nav) }
        LazyColumn(Modifier.weight(1f)) {
            if (signedIn || data.likedSongs.isNotEmpty()) item(key = "liked") { SheetRow(Icons.Outlined.ThumbUp, "Liked songs") { nav.push(Page.MusicOf(com.keval.music.core.vids.MusicCatalog.LIKED)) } }
            if (data.songs.isNotEmpty()) item(key = "history") { SheetRow(Icons.Outlined.History, "History") { nav.push(Page.Played) } }
            if (data.songs.isNotEmpty()) item(key = "played") { Shelf(MusicShelf("Played here", data.songs.take(100).map { MusicItem.Song(it) }, rows = true), nav) { menu = it } }
            shelves(pager.items, nav) { menu = it }
            if (pager.loaded && pager.items.isEmpty() && (!signedIn || data.songs.isEmpty())) item(key = "empty") {
                if (signedIn) EmptyBox("Your music lives here", "Playlists, albums and artists you save on YouTube Music show up here.")
                else Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    EmptyBox("Bring your music", "Sign in with Google to see your YouTube Music playlists, albums and artists here.")
                    OutlinePill("Sign in") { nav.goTab(13) }
                }
            }
            item { MusicFooter(pager) }
        }
    }
    menu?.let { SongMenu(it, nav) { menu = null } }
}

/** What an album, playlist, artist or mood opens. */
class GroupState(val group: MusicItem.Group, scope: kotlinx.coroutines.CoroutineScope) {
    var head by mutableStateOf<MusicPage?>(null)
    val pager = Pager(scope, { s: MusicShelf -> s.title + "/" + s.items.firstOrNull()?.key }) {
        val p = VidsApp.app.songs.open(group)
        withContext(Dispatchers.Main) { head = p }
        Feed(p.shelves, p.next?.let { n -> { VidsApp.app.songs.rest(n) } })
    }.also { it.load() }
    /** The songs of the list itself, not those of rows below it. */
    val songs: List<Video> get() = pager.items.filter { it.rows && (it.title.isBlank() || group.kind != MusicItem.Kind.ARTIST) }.flatMap { it.songs }.distinctBy { it.id }
        .ifEmpty { pager.items.firstOrNull { it.rows }?.songs.orEmpty() }
    val title get() = head?.title?.ifBlank { null } ?: group.title
    /** One list of songs, albums or playlists, without rows of its own. */
    val plain: Boolean get() = pager.items.let { l -> l.isNotEmpty() && l.all { it.title.isBlank() || it.title == title } && l[0].items.none { (it as? MusicItem.Group)?.kind == MusicItem.Kind.PAGE } }
}

private fun LazyListScope.videosAndLists(all: List<MusicItem>, columns: Int, nav: Nav, onMenu: (Video) -> Unit) {
    itemsIndexed(all.chunked(columns.coerceAtLeast(1)), key = { _, r -> r.first().key }) { _, r ->
        Row(Modifier.fillMaxWidth()) {
            r.forEach { i -> Box(Modifier.weight(1f)) { MusicLine(i, nav, onMenu) } }
            repeat(columns - r.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun MusicLine(i: MusicItem, nav: Nav, onMenu: (Video) -> Unit) = when (i) {
    is MusicItem.Song -> if (i.made == MusicItem.Made.EPISODE) EpisodeRow(i, nav) else SongRow(i.video, onClick = { nav.openSong(i.video) }, onMore = { onMenu(i.video) })
    is MusicItem.Group -> GroupRow(i) { nav.openMusic(i) }
}

/** The songs you played here. */
@Composable
fun PlayedScreen(nav: Nav) {
    val app = VidsApp.app
    val data by app.library.data.collectAsState()
    var menu by remember { mutableStateOf<Video?>(null) }
    var clearing by remember { mutableStateOf(false) }
    val columns = rowColumns
    Column(Modifier.fillMaxSize()) {
        TopBar("History", onBack = { nav.pop() }) {
            if (data.songs.isNotEmpty()) IconButton(onClick = { clearing = true }) { Icon(Icons.Outlined.Delete, "Clear played songs", tint = V.ink) }
            SearchAction(nav)
        }
        LazyColumn(Modifier.weight(1f)) {
            if (data.songs.isEmpty()) item { EmptyBox("Nothing played yet", "Songs you play show up here.") }
            videoGrid(data.songs, columns) { v -> SongRow(v, onClick = { nav.openSong(v) }, onMore = { menu = v }) }
            item { DockRoom() }
        }
    }
    if (clearing) ClearSongsSheet { clearing = false }
    menu?.let { SongMenu(it, nav) { menu = null } }
}

@Composable
fun MusicGroupScreen(group: MusicItem.Group, nav: Nav) {
    val scope = LocalPageScope.current
    val s = keep("group") { GroupState(group, scope) }
    val list = rememberLazyListState()
    LoadMore(list, s.pager)
    var menu by remember { mutableStateOf<Video?>(null) }
    val songs = remember(s.pager.items) { s.songs }
    val columns = rowColumns
    val page = group.kind == MusicItem.Kind.PAGE
    Column(Modifier.fillMaxSize()) {
        TopBar(if (page) s.title else "", onBack = { nav.pop() }) { SearchAction(nav) }
        LazyColumn(state = list, modifier = Modifier.weight(1f)) {
            if (!page) item(key = "head") { GroupHead(s, songs, nav) }
            val whole = group.kind != MusicItem.Kind.ARTIST
            // The list itself is long and scrolls down; everything else is rows of cards.
            val flat = if (whole) songs else emptyList()
            videoGrid(flat, columns) { v -> SongRow(v, onClick = { nav.openSong(v, songs, s.title) }, onMore = { menu = v }, number = if (group.kind == MusicItem.Kind.ALBUM) songs.indexOf(v) + 1 else 0) }
            val rest = if (page || !whole) s.pager.items else s.pager.items.filter { !it.rows || it.songs.isEmpty() }
            // "More" of something: all of it goes down the page, instead of one long row to the side.
            if (page && s.plain) videosAndLists(s.pager.items.flatMap { it.items }.distinctBy { it.key }, columns, nav) { menu = it }
            else shelves(rest, nav) { menu = it }
            item { ListFooter(s.pager) }
        }
    }
    menu?.let { SongMenu(it, nav) { menu = null } }
}

@Composable
private fun GroupHead(s: GroupState, songs: List<Video>, nav: Nav) {
    val g = s.group
    val h = s.head
    val artist = g.kind == MusicItem.Kind.ARTIST
    val wide = wideScreen
    val art: @Composable () -> Unit = {
        Box(Modifier.size(if (wide) 180.dp else 220.dp).clip(if (artist) CircleShape else RoundedCornerShape(30.dp)).background(V.chip)) {
            AsyncImage(g.art.ifBlank { h?.art.orEmpty() }, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
    val words: @Composable () -> Unit = {
        val a = if (wide) TextAlign.Start else TextAlign.Center
        Text(s.title, style = Type.header.copy(fontSize = 24.sp, lineHeight = 30.sp), color = V.ink, textAlign = a)
        val sub = h?.sub?.ifBlank { null } ?: g.sub
        if (sub.isNotBlank()) Text(sub, style = Type.body, color = V.ink2, textAlign = a, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
        if (h?.about?.isNotBlank() == true) Text(h.about, style = Type.meta, color = V.ink2, textAlign = a, modifier = Modifier.padding(top = 4.dp))
        if (songs.isNotEmpty()) Row(Modifier.widthIn(max = 420.dp).padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigPill(Icons.Rounded.PlayArrow, "Play", true, Modifier.weight(1f)) { nav.openSong(songs.first(), songs, s.title) }
            BigPill(Icons.Rounded.Shuffle, "Shuffle", false, Modifier.weight(1f)) { val mixed = songs.shuffled(); nav.openSong(mixed.first(), mixed, s.title) }
        }
    }
    if (wide) Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 18.dp), verticalAlignment = Alignment.CenterVertically) { art(); Column(Modifier.weight(1f).padding(start = 22.dp)) { words() } }
    else Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) { art(); Spacer(Modifier.height(16.dp)); words() }
}

@Composable
private fun BigPill(icon: ImageVector, text: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val ink = if (on) V.onInk else V.ink
    Row(modifier.press(onClick = onClick).height(48.dp).clip(RoundedCornerShape(50)).background(if (on) V.on else V.chip), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        Icon(icon, null, tint = ink, modifier = Modifier.size(21.dp))
        Text(text, style = Type.button, color = ink, modifier = Modifier.padding(start = 6.dp))
    }
}

/** What a search found on the Music side. */
@Composable
fun MusicResults(pager: Pager<MusicItem>, list: LazyListState, nav: Nav, modifier: Modifier, meant: String = "", onMeant: () -> Unit = {}) {
    var menu by remember { mutableStateOf<Video?>(null) }
    val card = pager.items.firstOrNull()?.let { it as? MusicItem.Song }?.takeIf { it.place == MusicItem.Place.CARD }
    val more = if (card == null) emptyList() else pager.items.filterIsInstance<MusicItem.Song>().filter { it.place == MusicItem.Place.MORE }
    LazyColumn(state = list, modifier = modifier) {
        if (meant.isNotBlank()) item(key = "meant") {
            Row(Modifier.fillMaxWidth().clickable(onClick = onMeant).padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 14.dp)) {
                Text("Did you mean: ", style = Type.body.copy(fontSize = 16.sp), color = V.ink2); Text(meant, style = Type.cardTitle.copy(fontSize = 16.sp), color = V.link, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (card != null) item(key = "card") { TopCard(card, more, nav) { menu = it } }
        items(pager.items.filter { it !== card && it !in more }, key = { it.key }) { i ->
            if (i is MusicItem.Song) FoundRow(i, nav) { menu = i.video } else MusicLine(i, nav) { menu = it }
        }
        item { if (pager.loaded && pager.items.isEmpty()) EmptyBox("No results found", "Try different keywords or remove search filters.") else ListFooter(pager) }
    }
    menu?.let { SongMenu(it, nav) { menu = null } }
}

/** The best match, with what YouTube has beside it: other versions, as remixes, live and covers. */
@Composable
private fun TopCard(top: MusicItem.Song, more: List<MusicItem.Song>, nav: Nav, onMenu: (Video) -> Unit) {
    val app = VidsApp.app
    val v = top.video
    var saving by remember { mutableStateOf(false) }
    val signedIn = app.account.state.collectAsState().value.signedIn
    val saved = app.library.data.collectAsState().value.later.any { it.id == v.id }
    Column(Modifier.widthIn(max = 760.dp).fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 14.dp).clip(RoundedCornerShape(24.dp)).background(V.chip)) {
        FoundRow(top, nav, big = true) { onMenu(v) }
        Row(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigPill(Icons.Rounded.PlayArrow, "Play", true, Modifier.weight(1f)) { nav.openSong(v) }
            BigPill(Icons.AutoMirrored.Outlined.PlaylistAdd, if (saved && !signedIn) "Saved" else "Save", false, Modifier.weight(1f)) { if (signedIn) saving = true else app.library.toggleLater(v) }
        }
        if (more.isNotEmpty()) Column(Modifier.fillMaxWidth().background(V.chip).padding(vertical = 8.dp)) {
            Text("More from YouTube", style = Type.meta, color = V.ink2, modifier = Modifier.padding(start = 16.dp, top = 6.dp, bottom = 2.dp))
            more.forEach { m -> FoundRow(m, nav) { onMenu(m.video) } }
        }
    }
    if (saving) SaveSheet(v, onDismiss = { saving = false })
}

/** A song or video a search found: what it is, and by whom. Videos have a wide picture. */
@Composable
private fun FoundRow(i: MusicItem.Song, nav: Nav, big: Boolean = false, onMore: () -> Unit) {
    val player = VidsApp.app.player
    val v = i.video
    val here = player.video.collectAsState().value?.id == v.id
    val playing by player.playing.collectAsState()
    val wide = i.made != MusicItem.Made.SONG
    Row(Modifier.fillMaxWidth().height(if (big) 88.dp else 66.dp).press(to = 0.98f) { nav.openSong(v) }.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(if (wide) 72.dp else if (big) 60.dp else 52.dp), contentAlignment = Alignment.Center) {
            val shape = RoundedCornerShape(if (wide) 8.dp else 12.dp)
            val size = if (wide) Modifier.fillMaxWidth().aspectRatio(16f / 9f) else Modifier.fillMaxWidth().aspectRatio(1f)
            SongCover(v, size, if (wide) 8.dp else 12.dp, flies = true)
            if (here) Box(size.clip(shape).background(Color(0x99000000)))
            if (here) PlayingBars(playing, Color.White, Modifier.size(18.dp))
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(v.title, style = Type.rowTitle, color = V.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (i.label.isNotBlank()) Text(i.label.uppercase(), style = Type.meta.copy(fontSize = 10.5.sp, fontWeight = Type.button.fontWeight), color = V.bg, maxLines = 1, modifier = Modifier.padding(end = 7.dp).clip(RoundedCornerShape(3.dp)).background(V.ink2).padding(horizontal = 5.dp, vertical = 1.dp))
                val kind = if (i.place == MusicItem.Place.MORE) "" else if (i.made == MusicItem.Made.EPISODE) "Episode" else if (wide) "Video" else "Song"
                val beside = if (big) listOf(VidsText.duration(v.durationSec), i.plays) else if (i.place == MusicItem.Place.MORE) listOf(VidsText.duration(v.durationSec)) else emptyList()
                Text((listOf(kind, v.channel) + beside).filter { it.isNotBlank() }.joinToString(" • "), style = Type.meta, color = V.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onMore), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.MoreVert, "More", tint = V.ink, modifier = Modifier.size(20.dp)) }
    }
}

@Composable
private fun GroupRow(g: MusicItem.Group, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(66.dp).press(to = 0.98f, onClick = onClick).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(48.dp).clip(if (g.kind == MusicItem.Kind.ARTIST) CircleShape else RoundedCornerShape(6.dp)).background(V.chip)) { AsyncImage(g.art, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(g.title, style = Type.rowTitle, color = V.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(g.sub, style = Type.meta, color = V.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** The ⋮ menu of a song. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongMenu(v: Video, nav: Nav, onDismiss: () -> Unit) {
    val app = VidsApp.app
    val ctx = LocalContext.current
    val data by app.library.data.collectAsState()
    val now by app.player.video.collectAsState()
    var saving by remember { mutableStateOf(false) }
    if (saving) { SaveSheet(v, onDismiss = onDismiss); return }
    var sleeping by remember { mutableStateOf(false) }
    if (sleeping) { SleepSheet(song = true, onDismiss = onDismiss); return }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = V.sheet) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 10.dp)) {
            Row(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                SongCover(v, Modifier.size(48.dp), 6.dp)
                Column(Modifier.padding(start = 14.dp)) {
                    Text(v.title, style = Type.cardTitle, color = V.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(v.channel, style = Type.meta, color = V.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (now?.id == v.id) SheetRow(Icons.Outlined.Bedtime, sleepWords(true).let { if (it == "Off") "Sleep timer" else "Sleep timer: $it" }) { sleeping = true }
            if (now?.id == v.id) SheetRow(Icons.Outlined.DirectionsCar, "Drive mode") { onDismiss(); nav.watchOpen = false; nav.drive = true }
            if (now?.id == v.id) SheetRow(Icons.Outlined.GraphicEq, "Equaliser") { onDismiss(); nav.watchOpen = false; nav.push(Page.Sound) }
            if (!v.local) SheetRow(Icons.Outlined.Radio, "Play similar songs") { onDismiss(); VidsApp.app.player.similar(v) }
            if (now != null && now?.id != v.id) {
                SheetRow(Icons.AutoMirrored.Outlined.PlaylistPlay, "Play next") { app.player.playNext(v); onDismiss() }
                SheetRow(Icons.AutoMirrored.Outlined.QueueMusic, "Add to queue") { app.player.enqueue(listOf(v)); onDismiss() }
            }
            val liked = data.likes(v.id)
            if (!v.local) SheetRow(if (liked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp, if (liked) "Remove from liked" else "Like") { app.library.toggleLiked(v, song = true); onDismiss() }
            if (!v.local) SheetRow(Icons.AutoMirrored.Outlined.PlaylistAdd, "Save to playlist") { saving = true }
            if (v.local) CopyToWatch(v)
            if (!v.local) SheetRow(Icons.Outlined.Share, "Share") { share(ctx, v.title, "https://music.youtube.com/watch?v=${v.id}"); onDismiss() }
            SheetRow(Icons.Outlined.Settings, "Music settings") { onDismiss(); nav.push(Page.MusicSettings) }
        }
    }
}

/** For a music file on this device, when your watch with Duet is near. */
@Composable
private fun CopyToWatch(v: Video) {
    val side = VidsApp.app.watchSide
    val near by side.near.collectAsState()
    val copies by side.copies.collectAsState()
    LaunchedEffect(Unit) { side.look() }
    if (!near && v.id !in copies) return
    val words = if (v.id !in copies) "Copy to watch" else when (copies[v.id]) { null -> "Copying to watch"; true -> "On your watch"; false -> "Didn't reach the watch. Try again" }
    SheetRow(Icons.Outlined.Watch, words) { side.copy(listOf(v)) }
}
