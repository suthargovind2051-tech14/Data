package com.keval.vids.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import com.keval.music.core.YouTubeLinks
import com.keval.music.core.vids.ChannelPage
import com.keval.music.core.vids.ChannelTab
import com.keval.music.core.vids.Hit
import com.keval.music.core.vids.PlaylistItem
import com.keval.music.core.vids.SearchFilter
import com.keval.music.core.vids.Video
import com.keval.music.core.vids.VidsText
import com.keval.vids.VidsApp
import com.keval.vids.data.Feeds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** The TV layout (Android TV and Google TV): a left menu, rows of cards and a remote-driven player. */
object TvColors {
    val bg = Color(0xFF0F0F0F)
    val card = Color(0xFF272727)
    val ink = Color(0xFFF1F1F1)
    val ink2 = Color(0xFFAAAAAA)
}

private val RAIL = 72.dp

/**
 * Makes a TV control selectable with the remote whatever mode the device starts in (a plain
 * clickable only takes focus once the device is in remote mode), clicks it on OK, and still
 * works with a tap or a mouse.
 */
fun Modifier.tvClick(onClick: () -> Unit): Modifier = this
    .semantics(mergeDescendants = true) { role = Role.Button; this.onClick { onClick(); true } }
    .onKeyEvent { e ->
        val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
        if (ok && e.type == KeyEventType.KeyDown) {
            if (e.nativeKeyEvent.repeatCount == 0) onClick()
            true
        } else ok && e.type == KeyEventType.KeyUp
    }
    .focusable()
    .pointerInput(onClick) { detectTapGestures { onClick() } }

/** Requests focus once, a moment after it's laid out. */
@Composable
fun FocusOnce(fr: FocusRequester, key: Any? = Unit, enabled: Boolean = true) {
    LaunchedEffect(key, enabled) {
        if (!enabled) return@LaunchedEffect
        delay(80)
        runCatching { fr.requestFocus() }
    }
}

@Composable
fun TvRoot(nav: Nav, model: AppModel, host: Host) {
    val player = VidsApp.app.player
    val video by player.video.collectAsState()
    BackHandler(enabled = !nav.watchOpen && nav.stack.isNotEmpty()) { nav.pop() }
    BackHandler(enabled = !nav.watchOpen && nav.stack.isEmpty() && nav.tab != 0) { nav.tab = 0 }
    if (nav.watchOpen && video != null) {
        TvWatch(nav)
        return
    }
    Box(Modifier.fillMaxSize().background(TvColors.bg)) {
        Box(Modifier.fillMaxSize().padding(start = RAIL)) {
            when (val p = nav.stack.lastOrNull()) {
                Page.Search -> TvSearch(nav, host)
                is Page.ChannelOf -> TvChannel(p.url, p.name, nav)
                is Page.PlaylistOf -> TvPlaylist(p.item, nav)
                is Page.Saved -> TvSaved(p.kind, nav)
                Page.Settings, Page.Notifications -> TvSettings(nav)
                null -> when (nav.tab) {
                    1 -> TvShorts(model, nav)
                    2 -> TvSubs(model, nav)
                    3 -> TvYou(nav)
                    else -> TvHome(model, nav)
                }
            }
        }
        TvRail(nav)
    }
}

// ---- The left menu -------------------------------------------------------------------------------

@Composable
private fun TvRail(nav: Nav) {
    var open by remember { mutableStateOf(false) }
    val width by animateDpAsState(if (open) 230.dp else RAIL, label = "rail")
    val page = nav.stack.lastOrNull()
    Column(
        Modifier.fillMaxHeight().width(width).zIndex(2f)
            .background(if (open) Brush.horizontalGradient(0f to Color(0xF5121212), 1f to Color(0xE6121212)) else SolidColor(Color.Transparent))
            .onFocusChanged { open = it.hasFocus }.focusGroup()
            .padding(vertical = 22.dp, horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.padding(start = 6.dp, bottom = 18.dp)) { VidsMark(34.dp) }
        RailItem(Icons.Outlined.Search, Icons.Outlined.Search, "Search", page == Page.Search, open) { nav.push(Page.Search) }
        RailItem(Icons.Outlined.Home, Icons.Filled.Home, "Home", page == null && nav.tab == 0, open) { nav.goTab(0) }
        RailItem(VIcons.shorts, VIcons.shortsOn, "Shorts", page == null && nav.tab == 1, open) { nav.goTab(1) }
        RailItem(Icons.Outlined.Subscriptions, Icons.Filled.Subscriptions, "Subscriptions", page == null && nav.tab == 2, open) { nav.goTab(2) }
        RailItem(Icons.Outlined.AccountCircle, Icons.Outlined.AccountCircle, "You", page == null && nav.tab == 3, open) { nav.goTab(3) }
        Spacer(Modifier.weight(1f))
        RailItem(Icons.Outlined.Settings, Icons.Outlined.Settings, "Settings", page == Page.Settings, open) { nav.push(Page.Settings) }
    }
}

@Composable
private fun RailItem(icon: ImageVector, iconOn: ImageVector, label: String, selected: Boolean, open: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(23.dp))
            .background(if (focused) Color.White else if (selected && !open) Color(0x26FFFFFF) else Color.Transparent)
            .onFocusChanged { focused = it.isFocused }
            .tvClick(onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (selected) iconOn else icon, label, tint = if (focused) Color.Black else TvColors.ink, modifier = Modifier.size(24.dp))
        if (open) Text(label, color = if (focused) Color.Black else TvColors.ink, fontSize = 16.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, modifier = Modifier.padding(start = 18.dp), maxLines = 1)
    }
}

// ---- Cards, rows and buttons ---------------------------------------------------------------------

/** A video card that grows and gets a white outline when the remote is on it. */
@Composable
fun TvVideoCard(v: Video, onClick: () -> Unit, width: Dp = 236.dp, progress: Float? = null, fr: FocusRequester? = null, onFocus: (() -> Unit)? = null) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.08f else 1f, label = "card")
    Column(
        Modifier.width(width).zIndex(if (focused) 1f else 0f).graphicsLayer { scaleX = scale; scaleY = scale }
            .then(if (fr != null) Modifier.focusRequester(fr) else Modifier)
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocus?.invoke() }
            .tvClick(onClick),
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)).background(TvColors.card)
                .then(if (focused) Modifier.border(3.dp, Color.White, RoundedCornerShape(10.dp)) else Modifier),
        ) {
            AsyncImage(v.image, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            when {
                v.live -> TimeBadge("LIVE", Modifier.align(Alignment.BottomEnd).padding(8.dp), live = true)
                v.durationSec > 0 -> TimeBadge(VidsText.duration(v.durationSec), Modifier.align(Alignment.BottomEnd).padding(8.dp))
            }
            if (progress != null && progress > 0.01f) {
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Color(0x99717171)))
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(progress.coerceIn(0f, 1f)).height(4.dp).background(V.red))
            }
        }
        Text(v.title, color = if (focused) Color.White else Color(0xFFE6E6E6), fontSize = 14.sp, fontWeight = FontWeight.Medium, lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp))
        Text(VidsText.meta(v), color = TvColors.ink2, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
    }
}

@Composable
fun TvShortCard(v: Video, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.08f else 1f, label = "short")
    Box(
        Modifier.width(140.dp).aspectRatio(9f / 16f).zIndex(if (focused) 1f else 0f).graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(10.dp)).background(TvColors.card)
            .then(if (focused) Modifier.border(3.dp, Color.White, RoundedCornerShape(10.dp)) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .tvClick(onClick),
    ) {
        AsyncImage(v.image, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color(0xB3000000))))
        Column(Modifier.align(Alignment.BottomStart).padding(8.dp)) {
            Text(v.title, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (v.views >= 0) Text(VidsText.views(v.views), color = Color(0xFFDDDDDD), fontSize = 11.sp)
        }
    }
}

/** A pill button: white with dark text when the remote is on it. */
@Composable
fun TvButton(text: String, icon: ImageVector? = null, fr: FocusRequester? = null, on: Boolean = false, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Row(
        Modifier.height(42.dp).clip(RoundedCornerShape(21.dp))
            .background(if (focused) Color.White else if (on) Color(0x40FFFFFF) else TvColors.card)
            .then(if (fr != null) Modifier.focusRequester(fr) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .tvClick(onClick)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, tint = if (focused) Color.Black else Color.White, modifier = Modifier.size(20.dp).padding(end = 2.dp))
        Text(text, color = if (focused) Color.Black else Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = if (icon != null) 6.dp else 0.dp))
    }
}

@Composable
private fun TvTitle(text: String, sub: String = "") {
    Column(Modifier.padding(start = 28.dp, top = 26.dp, bottom = 14.dp)) {
        Text(text, color = TvColors.ink, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        if (sub.isNotBlank()) Text(sub, color = TvColors.ink2, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
    }
}

/** A titled row of cards that loads more as you move right. */
@Composable
private fun TvShelf(title: String, videos: List<Video>, nav: Nav, progressOf: Map<String, Float> = emptyMap(), fr: FocusRequester? = null, more: (() -> Unit)? = null) {
    if (videos.isEmpty()) return
    val state = rememberLazyListState()
    val near by remember { derivedStateOf { (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= state.layoutInfo.totalItemsCount - 4 } }
    LaunchedEffect(near, videos.size) { if (near) more?.invoke() }
    Column {
        Text(title, color = TvColors.ink, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 28.dp, bottom = 4.dp))
        LazyRow(state = state, contentPadding = PaddingValues(horizontal = 28.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            itemsIndexed(videos, key = { _, v -> v.id }) { i, v ->
                TvVideoCard(v, onClick = { nav.openVideo(v, videos) }, progress = progressOf[v.id], fr = if (i == 0) fr else null)
            }
        }
    }
}

@Composable
private fun PagerShelf(title: String, pager: Pager<Video>, nav: Nav, fr: FocusRequester? = null) {
    LaunchedEffect(pager) { pager.ensure() }
    if (pager.loading && pager.items.isEmpty()) {
        Column(Modifier.padding(start = 28.dp)) {
            Text(title, color = TvColors.ink, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
            Row(Modifier.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                repeat(4) { Box(Modifier.width(236.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)).background(TvColors.card)) }
            }
        }
        return
    }
    TvShelf(title, pager.items, nav, fr = fr, more = { pager.more() })
}

/** A grid of videos that loads more as you move down. */
@Composable
private fun TvVideoGrid(videos: List<Video>, nav: Nav, header: (@Composable () -> Unit)? = null, fr: FocusRequester? = null, footer: (@Composable () -> Unit)? = null, moreKey: Int = 0, more: (() -> Unit)? = null) {
    val state = rememberLazyGridState()
    val near by remember { derivedStateOf { (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= state.layoutInfo.totalItemsCount - 6 } }
    LaunchedEffect(near, videos.size, moreKey) { if (near) more?.invoke() }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(236.dp), state = state,
        contentPadding = PaddingValues(start = 28.dp, end = 28.dp, bottom = 40.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(24.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        if (header != null) item(span = { GridItemSpan(maxLineSpan) }) { header() }
        items(videos, key = { it.id }) { v ->
            val i = videos.indexOf(v)
            Box(Modifier.padding(top = 8.dp)) { TvVideoCard(v, onClick = { nav.openVideo(v, videos) }, fr = if (i == 0) fr else null) }
        }
        if (footer != null) item(span = { GridItemSpan(maxLineSpan) }) { footer() }
    }
}

@Composable
private fun TvFooter(pager: Pager<*>) {
    when {
        pager.loading || pager.loadingMore -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = TvColors.ink2, strokeWidth = 3.dp, modifier = Modifier.size(34.dp))
        }
        pager.error != null && pager.items.isEmpty() -> Column(Modifier.padding(24.dp)) {
            Text(pager.error ?: "", color = TvColors.ink2, fontSize = 15.sp)
            Spacer(Modifier.height(12.dp))
            TvButton("Retry") { pager.load() }
        }
        else -> Spacer(Modifier.height(16.dp))
    }
}

// ---- Screens -------------------------------------------------------------------------------------

@Composable
private fun TvHome(model: AppModel, nav: Nav) {
    val data by VidsApp.app.library.data.collectAsState()
    val first = remember { FocusRequester() }
    val recommended = model.home("All")
    val keepGoing = data.history.filter { w -> !w.video.short && w.video.durationSec > 0 && w.positionMs > 10_000 && w.positionMs < w.video.durationSec * 950 }.take(20)
    val progressOf = keepGoing.associate { it.video.id to it.positionMs / (it.video.durationSec * 1000f) }
    FocusOnce(first, key = recommended.items.isNotEmpty() || keepGoing.isNotEmpty(), enabled = recommended.items.isNotEmpty() || keepGoing.isNotEmpty())
    LaunchedEffect(Unit) { model.shorts.ensure() }
    // Signed in, the rows are the topics YouTube picks for you.
    val mine = model.homeChips.takeIf { it != Feeds.TOPICS }?.drop(1)?.take(8)?.map { it to it }
    val rows = mine ?: listOf("Music" to "Trending in music", "Gaming" to "Gaming", "Live" to "Live now", "Movies" to "Movies and trailers", "News" to "News", "Cricket" to "Cricket", "Comedy" to "Comedy", "Podcasts" to "Podcasts")
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 24.dp, bottom = 48.dp), verticalArrangement = Arrangement.spacedBy(22.dp)) {
        if (keepGoing.isNotEmpty()) item(key = "continue") { TvShelf("Continue watching", keepGoing.map { it.video }, nav, progressOf, fr = first) }
        item(key = "recommended") { PagerShelf("Recommended", recommended, nav, fr = if (keepGoing.isEmpty()) first else null) }
        if (model.shorts.items.isNotEmpty()) item(key = "shorts") {
            Column {
                Row(Modifier.padding(start = 28.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(VIcons.shortsOn, null, tint = V.red, modifier = Modifier.size(22.dp))
                    Text("Shorts", color = TvColors.ink, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 6.dp))
                }
                LazyRow(contentPadding = PaddingValues(horizontal = 28.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    items(model.shorts.items.take(20), key = { it.id }) { s -> TvShortCard(s) { model.shortsStart = s.id; nav.goTab(1) } }
                }
            }
        }
        items(rows, key = { it.first }) { (chip, title) -> PagerShelf(title, model.home(chip), nav) }
    }
}

@Composable
private fun TvSearch(nav: Nav, host: Host) {
    val app = VidsApp.app
    val lib = app.library
    val data by lib.data.collectAsState()
    var text by remember { mutableStateOf("") }
    var query by remember { mutableStateOf<String?>(null) }
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    val scope = rememberCoroutineScope()
    val field = remember { FocusRequester() }
    var fieldFocused by remember { mutableStateOf(false) }
    FocusOnce(field)
    LaunchedEffect(text) {
        delay(200)
        suggestions = withContext(Dispatchers.IO) { app.account.searchSuggestions(text) ?: if (text.isBlank()) emptyList() else app.catalog.suggestions(text) }
    }
    val pager = remember(query) { query?.let { q -> Pager(scope, ::hitKey) { app.catalog.search(q, SearchFilter.ALL) }.also { it.load() } } }
    fun submit(raw: String) {
        val q = raw.trim()
        if (q.isEmpty()) return
        YouTubeLinks.videoId(q)?.takeIf { q.contains("youtu") }?.let { nav.openVideo(Video(it, "")); return }
        text = q
        query = q
        lib.addSearch(q)
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(start = 28.dp, end = 28.dp, top = 28.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(26.dp)).background(TvColors.card)
                    .then(if (fieldFocused) Modifier.border(2.dp, Color.White, RoundedCornerShape(26.dp)) else Modifier)
                    .padding(horizontal = 22.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (text.isEmpty()) Text("Search", color = TvColors.ink2, fontSize = 18.sp)
                BasicTextField(
                    value = text, onValueChange = { text = it }, singleLine = true,
                    textStyle = Type.body.copy(color = TvColors.ink, fontSize = 18.sp),
                    cursorBrush = SolidColor(Color.White),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { submit(text) }),
                    modifier = Modifier.fillMaxWidth().focusRequester(field).onFocusChanged { fieldFocused = it.isFocused },
                )
            }
            Spacer(Modifier.width(14.dp))
            TvButton("Voice", Icons.Rounded.Mic) { host.voiceSearch { submit(it) } }
        }
        val chips = (if (text.isBlank()) data.searches.take(10) + suggestions else suggestions).distinct().take(20)
        if (chips.isNotEmpty()) LazyRow(contentPadding = PaddingValues(horizontal = 28.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(chips, key = { it }) { s -> TvButton(s) { submit(s) } }
        }
        if (pager != null) {
            val videos = pager.items.mapNotNull { (it as? Hit.V)?.video }
            val channels = pager.items.mapNotNull { (it as? Hit.C)?.channel }
            TvVideoGrid(
                videos, nav,
                header = if (channels.isEmpty()) null else ({
                    LazyRow(contentPadding = PaddingValues(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        items(channels, key = { it.url }) { c -> TvButton(c.name) { nav.openChannel(c.url, c.name) } }
                    }
                }),
                footer = { if (pager.loaded && pager.items.isEmpty()) Text("No results found", color = TvColors.ink2, fontSize = 16.sp, modifier = Modifier.padding(8.dp)) else TvFooter(pager) },
                more = { pager.more() },
            )
        }
    }
}

@Composable
private fun TvSubs(model: AppModel, nav: Nav) {
    val data by VidsApp.app.library.data.collectAsState()
    val pager = model.subs
    LaunchedEffect(data.subs.size) {
        if (data.subs.isNotEmpty() && model.subsLoadedFor != data.subs.size) { model.subsLoadedFor = data.subs.size; pager.load(refresh = pager.items.isNotEmpty()) }
    }
    val first = remember { FocusRequester() }
    FocusOnce(first, key = data.subs.isNotEmpty(), enabled = data.subs.isNotEmpty())
    if (data.subs.isEmpty()) {
        Column { TvTitle("Subscriptions", "Subscribe to channels and their newest videos show up here.") }
        return
    }
    TvVideoGrid(
        pager.items, nav,
        header = {
            Column {
                TvTitle("Subscriptions")
                LazyRow(contentPadding = PaddingValues(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    itemsIndexed(data.subs, key = { _, c -> c.url }) { i, c -> TvButton(c.name, fr = if (i == 0) first else null) { nav.openChannel(c.url, c.name) } }
                }
            }
        },
        footer = { TvFooter(pager) },
        more = { pager.more() },
    )
}

@Composable
private fun TvYou(nav: Nav) {
    val data by VidsApp.app.library.data.collectAsState()
    val first = remember { FocusRequester() }
    FocusOnce(first)
    val history = data.history.filter { !it.video.short }.take(30)
    val progressOf = history.associate { w -> w.video.id to (if (w.video.durationSec > 0) w.positionMs / (w.video.durationSec * 1000f) else 0f) }
    val account = VidsApp.app.account
    val st by account.state.collectAsState()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        item {
            Column {
                Row(Modifier.padding(start = 28.dp, top = 26.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (st.signedIn) Avatar(st.avatar, st.name.ifBlank { "Y" }, 64.dp)
                    Column(Modifier.padding(start = if (st.signedIn) 18.dp else 0.dp)) {
                        Text(if (st.signedIn) st.name.ifBlank { "Your channel" } else "You", color = TvColors.ink, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                        Text(
                            when {
                                !st.signedIn -> "Sign in to bring your YouTube likes, playlists and subscriptions"
                                st.syncing -> "${st.handle} · Syncing with YouTube"
                                else -> "${st.handle} · Synced ${ago(st.lastSync)}"
                            },
                            color = TvColors.ink2, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp),
                        )
                        st.error?.let { Text(it, color = V.red, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp)) }
                    }
                }
                Row(Modifier.padding(start = 28.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (!st.signedIn) TvButton(if (st.signingIn) "Signing in..." else "Sign in with Google") { account.requestSignIn() }
                    TvButton("History", fr = first) { nav.push(Page.Saved("history")) }
                    TvButton("Watch later") { nav.push(Page.Saved("later")) }
                    TvButton("Liked videos") { nav.push(Page.Saved("liked")) }
                    TvButton("Subscriptions") { nav.push(Page.Saved("subs")) }
                }
            }
        }
        item { TvShelf("History", history.map { it.video }, nav, progressOf) }
        item { TvShelf("Liked videos", data.liked, nav) }
        if (data.ytPlaylists.isNotEmpty()) item {
            Column {
                Text("Your playlists", color = TvColors.ink, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 28.dp, bottom = 4.dp))
                LazyRow(contentPadding = PaddingValues(horizontal = 28.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(data.ytPlaylists, key = { it.url }) { p -> TvButton(p.name + if (p.count >= 0) " · ${p.count}" else "") { nav.push(Page.PlaylistOf(p)) } }
                }
            }
        }
        item { TvShelf("Watch later", data.later, nav) }
        if (st.signedIn) item {
            Row(Modifier.padding(start = 28.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                TvButton(if (st.syncing) "Syncing..." else "Sync now") { account.syncNow() }
                TvButton("Sign out") { account.signOut() }
            }
        }
    }
}

@Composable
private fun TvSaved(kind: String, nav: Nav) {
    val data by VidsApp.app.library.data.collectAsState()
    val first = remember { FocusRequester() }
    val title = when (kind) { "history" -> "History"; "later" -> "Watch later"; "liked" -> "Liked videos"; else -> "Subscriptions" }
    FocusOnce(first)
    if (kind == "subs") {
        LazyColumn {
            item { TvTitle(title) }
            if (data.subs.isEmpty()) item { Text("No subscriptions yet.", color = TvColors.ink2, fontSize = 16.sp, modifier = Modifier.padding(start = 28.dp)) }
            itemsIndexed(data.subs, key = { _, c -> c.url }) { i, c ->
                Row(Modifier.padding(horizontal = 28.dp, vertical = 6.dp)) { TvButton(c.name, fr = if (i == 0) first else null) { nav.openChannel(c.url, c.name) } }
            }
        }
        return
    }
    val account = VidsApp.app.account
    val signedIn = account.state.collectAsState().value.signedIn
    val scope = rememberCoroutineScope()
    val rest = remember(kind, signedIn) { if (signedIn) Pager(scope, { it.id }) { account.savedFeed(kind) } else null }
    val videos = savedVideos(data, kind, rest)
    TvVideoGrid(
        videos, nav, fr = first,
        footer = rest?.let { r -> { TvFooter(r) } },
        more = rest?.let { r -> { if (r.loaded) r.more() else if (r.error == null) r.ensure() } },
        moreKey = rest?.items?.size ?: 0,
        header = {
            Column {
                TvTitle(title, "${videos.size}${if (rest != null && rest.hasMore) "+" else ""} videos")
                if (kind == "history" && videos.isNotEmpty()) TvClearHistory()
                // Nothing to land on in an empty list, so the remote gets a way on.
                if (videos.isEmpty() && rest?.loading != true) {
                    val home = remember { FocusRequester() }
                    FocusOnce(home)
                    Text("No videos here yet.", color = TvColors.ink2, fontSize = 16.sp, modifier = Modifier.padding(bottom = 12.dp))
                    Row { TvButton("Go to Home", fr = home) { nav.goTab(0) } }
                }
            }
        },
    )
}

/** Clear history with the remote: the button opens into what gets cleared where. */
@Composable
private fun TvClearHistory() {
    val account = VidsApp.app.account
    val signedIn = account.state.collectAsState().value.signedIn
    var asking by remember { mutableStateOf(false) }
    val firstChoice = remember { FocusRequester() }
    FocusOnce(firstChoice, key = asking, enabled = asking)
    if (!asking) {
        Row(Modifier.padding(bottom = 8.dp)) { TvButton("Clear all watch history") { asking = true } }
        return
    }
    Column(Modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            if (signedIn) "Clearing on YouTube removes your whole YouTube watch history on every device. It can't be undone." else "This removes every video from History and where you stopped.",
            color = TvColors.ink2, fontSize = 15.sp,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TvButton("Cancel", fr = firstChoice) { asking = false }
            TvButton(if (signedIn) "Clear only in $APP_NAME" else "Clear") { asking = false; account.clearHistory(onYouTube = false) }
            if (signedIn) TvButton("Clear here and on YouTube") { asking = false; account.clearHistory(onYouTube = true) }
        }
    }
}

@Composable
private fun TvPlaylist(item: PlaylistItem, nav: Nav) {
    val scope = rememberCoroutineScope()
    val pager = remember(item.url) { Pager(scope, { it.id }) { VidsApp.app.account.playlistFeed(item) ?: VidsApp.app.catalog.playlist(item.url) }.also { it.load() } }
    val play = remember { FocusRequester() }
    FocusOnce(play, key = pager.items.isNotEmpty(), enabled = pager.items.isNotEmpty())
    TvVideoGrid(
        pager.items, nav,
        header = {
            Column {
                TvTitle(item.name, listOfNotNull(item.by.ifBlank { null }, "Playlist", item.count.takeIf { it >= 0 }?.let { "$it videos" }).joinToString(" · "))
                if (pager.items.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                    TvButton("Play all", Icons.Rounded.PlayArrow, fr = play) { nav.openVideo(pager.items.first(), pager.items) }
                    TvButton("Shuffle") { val m = pager.items.shuffled(); nav.openVideo(m.first(), m) }
                }
            }
        },
        footer = { TvFooter(pager) },
        more = { pager.more() },
    )
}

@Composable
private fun TvChannel(url: String, name: String, nav: Nav) {
    val app = VidsApp.app
    val lib = app.library
    val data by lib.data.collectAsState()
    val scope = rememberCoroutineScope()
    var page by remember(url) { mutableStateOf<ChannelPage?>(null) }
    var error by remember(url) { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var tab by remember(url) { mutableStateOf(ChannelTab.VIDEOS) }
    val pagers = remember(url) { HashMap<String, Pager<Hit>>() }
    val sub = remember { FocusRequester() }
    LaunchedEffect(url, attempt) {
        runCatching { withContext(Dispatchers.IO) { app.catalog.channel(url) } }
            .onSuccess { p -> page = p; if (tab !in p.tabs) tab = p.tabs.firstOrNull() ?: ChannelTab.VIDEOS }
            .onFailure { error = it.message ?: "Couldn't open this channel." }
    }
    val p = page
    FocusOnce(sub, key = p != null, enabled = p != null)
    if (p == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (error != null) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(error ?: "", color = TvColors.ink2, fontSize = 16.sp)
                Spacer(Modifier.height(12.dp))
                TvButton("Retry") { error = null; attempt++ }
            } else CircularProgressIndicator(color = TvColors.ink2)
        }
        return
    }
    val pager = pagers.getOrPut(tab) { Pager(scope, ::hitKey) { app.catalog.channelTab(p, tab) } }
    LaunchedEffect(pager) { pager.ensure() }
    val subscribed = data.subs.any { it.url.trimEnd('/') == p.channel.url.trimEnd('/') }
    TvVideoGrid(
        pager.items.mapNotNull { (it as? Hit.V)?.video?.let { v -> if (tab == ChannelTab.SHORTS) v.copy(short = true) else v } }, nav,
        header = {
            Column {
                if (p.banner.isNotBlank()) AsyncImage(p.banner, null, contentScale = ContentScale.Crop, modifier = Modifier.padding(top = 20.dp).fillMaxWidth().aspectRatio(8f).clip(RoundedCornerShape(12.dp)).background(TvColors.card))
                Row(Modifier.padding(vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(p.channel.avatar, p.channel.name, 80.dp)
                    Column(Modifier.padding(start = 20.dp).weight(1f)) {
                        Text(p.channel.name, color = TvColors.ink, fontSize = 28.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(VidsText.subscribers(p.channel.subscribers), color = TvColors.ink2, fontSize = 14.sp)
                    }
                    TvButton(if (subscribed) "Subscribed" else "Subscribe", fr = sub, on = subscribed) { lib.toggleSub(p.channel) }
                }
                if (p.tabs.size > 1) Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(bottom = 6.dp)) {
                    p.tabs.forEach { t -> TvButton(t, on = t == tab) { tab = t } }
                }
                val lists = pager.items.mapNotNull { (it as? Hit.P)?.playlist }
                if (lists.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                    items(lists, key = { it.url }) { pl -> TvButton(pl.name) { nav.push(Page.PlaylistOf(pl)) } }
                }
            }
        },
        footer = { TvFooter(pager) },
        more = { pager.more() },
    )
}

@Composable
private fun TvSettings(nav: Nav) {
    val app = VidsApp.app
    val s = app.settings
    val wifi by s.wifiMode.flow.collectAsState()
    val mobile by s.mobileMode.flow.collectAsState()
    val autoplay by s.autoplay.flow.collectAsState()
    val data by app.library.data.collectAsState()
    val first = remember { FocusRequester() }
    FocusOnce(first)
    val modes = listOf("Auto (recommended)", "Higher picture quality", "Data saver")
    LazyColumn(contentPadding = PaddingValues(start = 28.dp, end = 28.dp, bottom = 48.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Column { TvTitle("Settings") } }
        item {
            val account = app.account
            val st by account.state.collectAsState()
            if (st.signedIn) TvSettingRow("YouTube account", "${st.name} · Sign out") { account.signOut() }
            else TvSettingRow("YouTube account", "Sign in to YouTube") { account.requestSignIn() }
            if (!st.signedIn) Text(
                "You sign in on Google's own page. Your sign-in stays locked on this device and is only ever sent to YouTube.",
                color = TvColors.ink2, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp).fillMaxWidth(0.7f),
            )
            st.error?.let { Text(it, color = V.red, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp).fillMaxWidth(0.7f)) }
        }
        item { TvSettingRow("Video quality", modes[wifi.coerceIn(0, 2)], fr = first) { s.wifiMode.value = (wifi + 1) % 3 } }
        item { TvSettingRow("Video quality on mobile networks", modes[mobile.coerceIn(0, 2)]) { s.mobileMode.value = (mobile + 1) % 3 } }
        item { TvSettingRow("Autoplay next video", if (autoplay) "On" else "Off") { s.autoplay.value = !autoplay } }
        item { TvSettingRow("Clear watch history", "${data.history.size} videos") { nav.push(Page.Saved("history")) } }
        item { TvSettingRow("Clear search history", "${data.searches.size} searches") { app.library.clearSearches() } }
        item {
            Text(
                "$APP_NAME plays videos from YouTube without ads. It isn't made by YouTube or Google. If you sign in, your sign-in stays on this device and is only sent to YouTube.",
                color = TvColors.ink2, fontSize = 14.sp, modifier = Modifier.padding(top = 18.dp),
            )
        }
    }
}

@Composable
private fun TvSettingRow(title: String, value: String, fr: FocusRequester? = null, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth(0.7f).clip(RoundedCornerShape(12.dp)).background(if (focused) Color.White else TvColors.card)
            .then(if (fr != null) Modifier.focusRequester(fr) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .tvClick(onClick)
            .padding(horizontal = 22.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, color = if (focused) Color.Black else TvColors.ink, fontSize = 17.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        Text(value, color = if (focused) Color(0xFF404040) else TvColors.ink2, fontSize = 15.sp)
    }
}

@Suppress("unused")
private val unusedCircle = CircleShape
