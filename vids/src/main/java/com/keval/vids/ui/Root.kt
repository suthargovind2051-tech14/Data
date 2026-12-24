package com.keval.vids.ui

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.expandVertically
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.keval.music.core.vids.Hit
import com.keval.music.core.vids.PlaylistItem
import com.keval.music.core.vids.Video
import com.keval.vids.VidsApp
import com.keval.vids.data.Feeds
import com.keval.vids.data.LibraryData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay

/** These screens are on the parked car's own display, not on the phone. */
val LocalInCar = staticCompositionLocalOf { false }

/** What the activity does for the screens. */
interface Host {
    fun setFullscreen(on: Boolean)
    fun hideBars(hide: Boolean)
    fun enterPip()
    fun voiceSearch(onResult: (String) -> Unit)
    fun askNotifications()
    fun lightStatusBar(light: Boolean)
}

sealed interface Page {
    data object Search : Page
    data class ChannelOf(val url: String, val name: String) : Page
    data class PlaylistOf(val item: PlaylistItem) : Page
    /** "history", "later", "liked" or "subs". */
    data class Saved(val kind: String) : Page
    data object Settings : Page
    data object Notifications : Page
    data object Update : Page
}

class Nav {
    var tab by mutableIntStateOf(0)
    val stack = mutableStateListOf<Page>()
    var watchOpen by mutableStateOf(false)
    var fullscreen by mutableStateOf(false)
    /** Said or sent to the app to look for; the search page takes it from here. */
    var asked by mutableStateOf<String?>(null)
    /** Goes up when you tap the tab you're on: its list goes back to the top. */
    var again by mutableIntStateOf(0)

    /** [queue] is a playlist to play through; without one YouTube's own pick follows. */
    fun openVideo(v: Video, queue: List<Video>? = null, title: String = "") {
        VidsApp.app.player.open(v, queue = queue, title = title)
        watchOpen = true
    }

    /** A Mix plays at once, as on YouTube; a playlist opens its page. */
    fun openList(p: PlaylistItem) {
        if (!p.mix) { push(Page.PlaylistOf(p)); return }
        VidsApp.app.player.openMix(p)
        watchOpen = true
    }

    /** A Short from a row of them: in the Shorts player when it's there, else by itself. */
    fun openShort(model: AppModel, v: Video, row: List<Video>) {
        if (model.shorts.items.any { it.id == v.id }) { model.shortsStart = v.id; goTab(1) } else openVideo(v.copy(short = true), row, "Shorts")
    }

    /** Search results for [query], or just the search page. */
    fun look(query: String?) {
        asked = query?.trim()?.ifEmpty { null }
        if (stack.lastOrNull() == Page.Search) watchOpen = false else push(Page.Search)
    }

    fun openChannel(url: String, name: String) {
        if (url.isBlank()) return
        watchOpen = false
        stack.add(Page.ChannelOf(url, name))
    }

    fun push(p: Page) {
        watchOpen = false
        stack.add(p)
    }

    fun pop() {
        if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
    }

    fun goTab(i: Int) {
        if (i == tab && stack.isEmpty()) again++
        stack.clear()
        tab = i
    }
}

fun hitKey(h: Hit): String = when (h) {
    is Hit.V -> "v" + h.video.id
    is Hit.C -> "c" + h.channel.url
    is Hit.P -> "p" + h.playlist.id.ifBlank { h.playlist.url }
    is Hit.S -> "s" + h.shorts.firstOrNull()?.id
}

/** The pages' memories, by where they are in the back stack. */
class PageBook {
    private val pages = HashMap<String, TvPage>()
    fun page(key: String) = pages.getOrPut(key) { TvPage() }
    fun keepOnly(keys: Collection<String>): Set<String> = (pages.keys - keys.toSet()).also { pages -= it }
}

/** Loads for a page go on, and stay, while another page is on top of it. */
val LocalPageScope = staticCompositionLocalOf<CoroutineScope> { error("No page") }

/** The app's lists, kept while you move between tabs. */
class AppModel(val scope: CoroutineScope, private val tv: () -> Boolean = { false }) {
    private val app = VidsApp.app
    private val feeds get() = app.feeds

    /** The topics above Home (YouTube's own for you when signed in). */
    var homeChips by mutableStateOf(feeds.topics.value)
        private set
    var homeChip by mutableStateOf(Feeds.ALL)
    /** Goes up when you sign in or out, so every list loads again. */
    private var account by mutableIntStateOf(0)
    private val homePagers = HashMap<String, Pager<Hit>>()
    val homeLists = HashMap<String, LazyListState>()

    fun home(chip: String): Pager<Hit> {
        account
        return homePagers.getOrPut(chip) {
            if (chip != Feeds.ALL) Pager(scope, ::hitKey) { feeds.home(chip) }
            // The list from last time shows at once, while YouTube makes a new one. The new one takes its
            // place only when nothing moves under your finger or the remote; else it goes on below.
            else Pager(
                scope, ::hitKey, seed = { feeds.lastHome(if (tv()) TV_FRESH_MS else FRESH_MS) },
                held = { tv() || homeLists[chip]?.let { it.firstVisibleItemIndex > 0 || it.firstVisibleItemScrollOffset > 0 } == true },
            ) { feeds.home(chip) }
        }
    }

    val shorts = Pager(scope, { it.id }) { feeds.shorts() }
    val subs = Pager(scope, { it.id }) { feeds.subscriptions() }
    var subsLoadedFor = -1
    var shortsStart by mutableStateOf<String?>(null)

    private companion object {
        const val FRESH_MS = 48 * 3_600_000L
        const val TV_FRESH_MS = 3 * 3_600_000L
    }

    init {
        scope.launch {
            feeds.topics.collect { t ->
                homeChips = t
                if (homeChip !in t) homeChip = Feeds.ALL
            }
        }
        scope.launch {
            app.account.state.map { it.signedIn to it.signIns }.distinctUntilChanged().drop(1).collect {
                feeds.reset()
                homePagers.clear()
                homeLists.clear()
                account++
                if (shorts.loaded) shorts.load()
                if (subs.loaded) subs.load()
            }
        }
    }
}

/** Loads the next page when the list nears its end. */
@Composable
fun LoadMore(state: LazyListState, pager: Pager<*>) {
    val near by remember(state) {
        derivedStateOf {
            val info = state.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 5
        }
    }
    LaunchedEffect(near, pager.items.size) { if (near) pager.more() }
}

@Composable
fun TopBar(title: String, onBack: (() -> Unit)?, actions: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().statusBarsPadding().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = V.ink) } else Spacer(Modifier.width(12.dp))
        Text(title, style = Type.header, color = V.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 4.dp))
        actions()
    }
}

/** Home's and Subscriptions' top bar: the logo, notifications and search. */
@Composable
fun HomeBar(nav: Nav) {
    Row(Modifier.fillMaxWidth().statusBarsPadding().height(56.dp).padding(start = 12.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        VidsLogo()
        Spacer(Modifier.weight(1f))
        IconButton(onClick = { nav.push(Page.Notifications) }) { Icon(Icons.Outlined.Notifications, "Notifications", tint = V.ink) }
        SearchAction(nav)
    }
}

@Composable
fun SearchAction(nav: Nav) {
    IconButton(onClick = { nav.push(Page.Search) }) { Icon(Icons.Outlined.Search, "Search", tint = V.ink) }
}

@Composable
fun Root(nav: Nav, model: AppModel, host: Host, inPip: Boolean) {
    val player = VidsApp.app.player
    val video by player.video.collectAsState()

    if (inPip) {
        Box(Modifier.fillMaxSize().background(Color.Black)) { SharedPicture(Modifier.fillMaxSize(), words = false) }
        return
    }

    val dark = V.dark
    LaunchedEffect(dark, nav.watchOpen, nav.tab, nav.stack.size) {
        host.lightStatusBar(!dark && !nav.watchOpen && !(nav.tab == 1 && nav.stack.isEmpty()))
    }
    LaunchedEffect(video?.id) { if (video != null) host.askNotifications() }

    BackHandler(enabled = !nav.watchOpen && nav.stack.isNotEmpty()) { nav.pop() }
    BackHandler(enabled = !nav.watchOpen && nav.stack.isEmpty() && nav.tab != 0) { nav.tab = 0 }

    val wide = sideTabs
    val onShorts = nav.tab == 1 && nav.stack.isEmpty()
    Box(Modifier.fillMaxSize().background(V.bg)) {
        Row(Modifier.fillMaxSize()) {
        if (wide) SideBar(nav, dark = onShorts)
        Column(Modifier.weight(1f).fillMaxHeight()) {
            Box(Modifier.weight(1f)) {
                val chain = listOf("tab${nav.tab}") + nav.stack.mapIndexed { i, p -> "$i:$p" }
                val target = PageAt(chain.last(), chain.size, nav.stack.lastOrNull(), nav.tab)
                // Every page keeps what it loaded and where it was until you leave it for good.
                val holder = rememberSaveableStateHolder()
                val book = remember { PageBook() }
                LaunchedEffect(chain) { book.keepOnly(chain + TABS.indices.map { "tab$it" }).forEach { holder.removeState(it) } }
                AnimatedContent(targetState = target, transitionSpec = { Motion.page(this) }, contentKey = { it.key }, label = "page") { at ->
                    val t: Any = at.page ?: at.tab
                    val shown: @Composable () -> Unit = { when (t) {
                        Page.Search -> SearchScreen(model, nav, host)
                        is Page.ChannelOf -> ChannelScreen(t.url, t.name, nav)
                        is Page.PlaylistOf -> PlaylistScreen(t.item, nav)
                        is Page.Saved -> SavedScreen(t.kind, nav)
                        Page.Settings -> SettingsScreen(nav)
                        Page.Update -> UpdateScreen(nav)
                        Page.Notifications -> NotificationsScreen(model, nav)
                        1 -> ShortsScreen(model, nav)
                        2 -> SubsScreen(model, nav)
                        3 -> YouScreen(nav)
                        else -> HomeScreen(model, nav)
                    } }
                    val page = remember(at.key) { book.page(at.key) }
                    CompositionLocalProvider(LocalTvPage provides page, LocalPageScope provides model.scope) {
                        // Shorts choose their own place each time they open.
                        if (t == 1) shown() else holder.SaveableStateProvider(at.key) { shown() }
                    }
                }
            }
            AnimatedVisibility(
                // Typing in the car needs the height for its keys.
                video != null && !nav.watchOpen && !onShorts && !(LocalInCar.current && nav.stack.lastOrNull() == Page.Search),
                enter = expandVertically(tween(220, easing = Motion.IN), Alignment.Top), exit = shrinkVertically(tween(180), Alignment.Top),
            ) {
                MiniPlayer(onOpen = { nav.watchOpen = true }, onClose = { player.close() })
            }
            if (!wide) BottomBar(nav, dark = onShorts)
        }
        }
        AnimatedVisibility(
            nav.watchOpen && video != null,
            enter = Motion.playerIn, exit = Motion.playerOut,
        ) {
            WatchScreen(nav, host)
        }
    }
    // Never over a video, and not on top of the update page itself.
    val offer by VidsApp.app.updater.offer.collectAsState()
    val playing by player.playing.collectAsState()
    if (offer && !LocalInCar.current && !playing && !nav.watchOpen && !onShorts && nav.stack.lastOrNull() != Page.Update) UpdateSheet(nav)
}

private class Tab(val label: String, val icon: ImageVector, val on: ImageVector)

private val TABS = listOf(
    Tab("Home", Icons.Outlined.Home, Icons.Filled.Home),
    Tab("Shorts", VIcons.shorts, VIcons.shortsOn),
    Tab("Subscriptions", Icons.Outlined.Subscriptions, Icons.Filled.Subscriptions),
    Tab("You", Icons.Outlined.AccountCircle, Icons.Filled.AccountCircle),
)

/** The tabs along the left edge on a wide screen, big enough to hit in a moving car. */
@Composable
private fun SideBar(nav: Nav, dark: Boolean) {
    val bg = if (dark) Color(0xFF0F0F0F) else V.bg
    val ink = if (dark) Color.White else V.ink
    val pick = if (dark) Color(0xFF272727) else V.chip
    Column(
        Modifier.width(88.dp).fillMaxHeight().background(bg).statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        TABS.forEachIndexed { i, tab ->
            val on = nav.tab == i
            Column(
                Modifier.fillMaxWidth().height(68.dp).clip(RoundedCornerShape(12.dp)).background(if (on) pick else Color.Transparent)
                    .clickable { nav.watchOpen = false; nav.goTab(i) },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
            ) {
                Icon(if (on) tab.on else tab.icon, tab.label, tint = ink, modifier = Modifier.size(26.dp).hop(on))
                Text(tab.label, style = Type.tab.copy(fontSize = 11.sp), color = ink, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

@Composable
private fun BottomBar(nav: Nav, dark: Boolean) {
    val tabs = TABS
    val bg = if (dark) Color(0xFF0F0F0F) else V.bg
    val ink = if (dark) Color.White else V.ink
    Column(Modifier.fillMaxWidth().background(bg)) {
        HorizontalDivider(color = if (dark) Color(0xFF272727) else V.line, thickness = 0.5.dp)
        Row(Modifier.fillMaxWidth().navigationBarsPadding().height(52.dp)) {
            tabs.forEachIndexed { i, tab ->
                val on = nav.tab == i
                Column(
                    Modifier.weight(1f).fillMaxSize().clickable { nav.watchOpen = false; nav.goTab(i) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(if (on) tab.on else tab.icon, tab.label, tint = ink, modifier = Modifier.size(24.dp).hop(on))
                    Text(tab.label, style = Type.tab, color = ink, modifier = Modifier.padding(top = 3.dp))
                }
            }
        }
    }
}

/** The small player above the tabs: the video keeps playing in it. */
@Composable
private fun MiniPlayer(onOpen: () -> Unit, onClose: () -> Unit) {
    val player = VidsApp.app.player
    val video by player.video.collectAsState()
    val playing by player.playing.collectAsState()
    val watch by player.watch.collectAsState()
    val v = video ?: return
    var progress by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(v.id) {
        while (true) {
            val d = player.exo.duration
            progress = if (d > 0) (player.exo.currentPosition.toFloat() / d).coerceIn(0f, 1f) else 0f
            delay(500)
        }
    }
    Column(Modifier.fillMaxWidth().background(V.bg).clickable(onClick = onOpen)) {
        HorizontalDivider(color = V.line, thickness = 0.5.dp)
        Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(100.dp).height(56.dp).background(Color.Black)) {
                if (watch != null) SharedPicture(Modifier.fillMaxSize(), words = false)
                else coil3.compose.AsyncImage(v.image, null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(v.title.ifBlank { "Loading" }, style = Type.rowTitle, color = V.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(v.channel, style = Type.meta, color = V.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = { player.toggle() }) { Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Pause" else "Play", tint = V.ink, modifier = Modifier.size(28.dp)) }
            IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Close", tint = V.ink, modifier = Modifier.size(26.dp)) }
        }
        Box(Modifier.fillMaxWidth().height(2.dp).background(V.line)) {
            Box(Modifier.fillMaxWidth(progress).height(2.dp).background(V.red))
        }
    }
}

// ---- Smaller pages -------------------------------------------------------------------------------

@Composable
fun PlaylistScreen(item: PlaylistItem, nav: Nav) {
    val scope = LocalPageScope.current
    val pager = keep("list") { Pager(scope, { it: Video -> it.id }) { VidsApp.app.feeds.playlist(item) }.also { it.load() } }
    val state = rememberLazyListState()
    LoadMore(state, pager)
    var menu by remember { mutableStateOf<Video?>(null) }
    val wide = wideScreen
    val columns = rowColumns
    Column(Modifier.fillMaxSize()) {
        TopBar("", onBack = { nav.pop() }) { SearchAction(nav) }
        LazyColumn(state = state, modifier = Modifier.weight(1f)) {
            item {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!wide) pager.items.firstOrNull()?.let { Thumb(it, Modifier.fillMaxWidth(), radius = 12.dp) }
                    Text(item.name, style = Type.header.copy(fontSize = 24.sp, lineHeight = 30.sp), color = V.ink)
                    Text(listOfNotNull(item.by.ifBlank { null }, "Playlist", item.count.takeIf { it >= 0 }?.let { "$it videos" }).joinToString(" · "), style = Type.meta, color = V.ink2)
                    if (pager.items.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                        Row(
                            Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(50)).background(V.on).clickable { nav.openVideo(pager.items.first(), pager.items, item.name) },
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(Icons.Rounded.PlayArrow, null, tint = V.onInk, modifier = Modifier.size(22.dp))
                            Text("Play all", style = Type.button, color = V.onInk, modifier = Modifier.padding(start = 6.dp))
                        }
                        Row(
                            Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(50)).background(V.chip).clickable {
                                val mixed = pager.items.shuffled()
                                nav.openVideo(mixed.first(), mixed, item.name)
                            },
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(Icons.Rounded.Shuffle, null, tint = V.ink, modifier = Modifier.size(20.dp))
                            Text("Shuffle", style = Type.button, color = V.ink, modifier = Modifier.padding(start = 6.dp))
                        }
                    }
                }
            }
            videoGrid(pager.items, columns) { v -> VideoRow(v, onClick = { nav.openVideo(v, pager.items, item.name) }, onMore = { menu = v }) }
            item { ListFooter(pager) }
        }
    }
    menu?.let { v -> VideoMenu(v, onDismiss = { menu = null }, onChannel = { nav.openChannel(v.channelUrl, v.channel) }) }
}

@Composable
fun ListFooter(pager: Pager<*>) {
    when {
        pager.loading -> SkeletonCards(4, rows = true)
        pager.error != null && pager.items.isEmpty() -> ErrorBox(pager.error ?: "", onRetry = { pager.load() })
        pager.loadingMore -> Box(Modifier.fillMaxWidth().padding(18.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = V.ink2, strokeWidth = 2.dp, modifier = Modifier.size(26.dp))
        }
        else -> Spacer(Modifier.height(24.dp))
    }
}

@Composable
fun SavedScreen(kind: String, nav: Nav) {
    val lib = VidsApp.app.library
    val data by lib.data.collectAsState()
    val title = when (kind) { "history" -> "History"; "later" -> "Watch later"; "liked" -> "Liked videos"; else -> "All subscriptions" }
    var menu by remember { mutableStateOf<Video?>(null) }
    var clearing by remember { mutableStateOf(false) }
    val account = VidsApp.app.account
    val signedIn = account.state.collectAsState().value.signedIn
    // Signed in: the rest of the list comes from YouTube as you scroll past what's on the device.
    val scope = LocalPageScope.current
    val rest = keep("rest$signedIn") { java.util.Optional.ofNullable(if (signedIn && kind != "subs") Pager(scope, { it: Video -> it.id }) { account.savedFeed(kind) } else null) }.orElse(null)
    val list = rememberLazyListState()
    if (rest != null) LoadRest(list, rest)
    val columns = rowColumns
    Column(Modifier.fillMaxSize()) {
        TopBar(title, onBack = { nav.pop() }) {
            if (kind == "history" && data.history.isNotEmpty()) IconButton(onClick = { clearing = true }) { Icon(Icons.Outlined.Delete, "Clear all watch history", tint = V.ink) }
            SearchAction(nav)
        }
        LazyColumn(state = list, modifier = Modifier.weight(1f)) {
            when (kind) {
                "subs" -> {
                    if (data.subs.isEmpty()) item { EmptyBox("No subscriptions yet", "Subscribe to channels and they show up here.") }
                    items(data.subs, key = { it.url }) { c ->
                        Row(Modifier.fillMaxWidth().clickable { nav.openChannel(c.url, c.name) }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Avatar(c.avatar, c.name, 40.dp)
                            Text(c.name, style = Type.body.copy(fontSize = 15.sp), color = V.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 16.dp))
                        }
                    }
                }
                else -> {
                    val progress = data.history.associate { w -> w.video.id to (if (w.video.durationSec > 0) w.positionMs / (w.video.durationSec * 1000f) else null) }
                    val videos = savedVideos(data, kind, rest)
                    if (kind != "history" && videos.isNotEmpty()) item {
                        Text("${videos.size}${if (rest != null && rest.hasMore) "+" else ""} videos", style = Type.meta, color = V.ink2, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                    }
                    if (videos.isEmpty() && rest?.loading != true) item {
                        EmptyBox(
                            when (kind) { "history" -> "Keep track of what you watch"; "later" -> "No videos in this playlist yet"; else -> "No liked videos yet" },
                            when (kind) {
                                "history" -> "Watch history isn't viewable when it's empty. Videos you watch show up here."
                                "later" -> "Save videos from their menu to watch them later."
                                else -> "Videos you like show up here."
                            },
                        )
                    }
                    videoGrid(videos, columns) { v -> VideoRow(v, onClick = { if (kind == "history") nav.openVideo(v) else nav.openVideo(v, videos, title) }, onMore = { menu = v }, progress = if (kind == "history") progress[v.id] else null) }
                    if (rest != null) item { ListFooter(rest) }
                }
            }
        }
    }
    menu?.let { v ->
        VideoMenu(v, onDismiss = { menu = null }, onChannel = { nav.openChannel(v.channelUrl, v.channel) }) {
            if (kind == "liked") SheetRow(Icons.Outlined.Delete, "Remove from Liked videos") { lib.toggleLiked(v); menu = null }
            if (kind == "history") {
                if (signedIn) SheetRow(Icons.Outlined.Delete, "Remove from history here and on YouTube") { account.removeFromHistory(v, onYouTube = true); menu = null }
                SheetRow(Icons.Outlined.Delete, if (signedIn) "Remove only in $APP_NAME" else "Remove from watch history") { account.removeFromHistory(v, onYouTube = false); menu = null }
            }
        }
    }
    if (clearing) ClearHistorySheet(onDismiss = { clearing = false })
}

/** A saved list as it shows: what's on the device, then the rest from YouTube. */
fun savedVideos(data: LibraryData, kind: String, rest: Pager<Video>?): List<Video> {
    val here = when (kind) { "history" -> data.history.map { it.video }; "later" -> data.later; else -> data.liked }
    val more = rest?.items.orEmpty()
    if (more.isEmpty()) return here
    val seen = here.mapTo(HashSet()) { it.id }
    return here + more.filter { it.id !in seen && (kind != "history" || it.id !in data.hidden.removed) }
}

/** Loads [rest] once the end of what's on the device is near, and then more as you scroll. */
@Composable
fun LoadRest(state: LazyListState, rest: Pager<*>) {
    val near by remember(state) {
        derivedStateOf {
            val info = state.layoutInfo
            info.totalItemsCount > 0 && (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - 5
        }
    }
    LaunchedEffect(near, rest, rest.items.size, rest.loaded) { if (near) { if (rest.loaded) rest.more() else if (rest.error == null) rest.ensure() } }
}

/** New uploads from your subscriptions. */
@Composable
fun NotificationsScreen(model: AppModel, nav: Nav) {
    val lib = VidsApp.app.library
    val data by lib.data.collectAsState()
    val pager = model.subs
    LaunchedEffect(Unit) { if (data.subs.isNotEmpty()) pager.ensure() }
    Column(Modifier.fillMaxSize()) {
        TopBar("Notifications", onBack = { nav.pop() })
        LazyColumn(Modifier.weight(1f)) {
            if (data.subs.isEmpty()) item { EmptyBox("Your notifications live here", "Subscribe to your favourite channels to see their newest videos here.") }
            else {
                items(pager.items.take(40), key = { it.id }) { v ->
                    Row(Modifier.fillMaxWidth().clickable { nav.openVideo(v) }.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Avatar(v.channelAvatar, v.channel, 48.dp)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("${v.channel} uploaded: ${v.title}", style = Type.body, color = V.ink, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            Text(v.uploaded, style = Type.meta, color = V.ink2)
                        }
                        Thumb(v, Modifier.width(112.dp), radius = 6.dp)
                    }
                }
                item { ListFooter(pager) }
            }
        }
    }
}
