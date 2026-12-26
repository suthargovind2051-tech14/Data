package com.keval.vids.ui

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.composed
import androidx.compose.runtime.DisposableEffect
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.border
import androidx.compose.animation.animateColorAsState
import kotlin.math.abs
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Animatable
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
import com.keval.music.core.vids.Feed
import com.keval.music.core.vids.Hit
import com.keval.music.core.vids.MusicItem
import com.keval.music.core.vids.MusicShelf
import androidx.compose.animation.Crossfade
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.rounded.SkipNext
import com.keval.music.core.vids.PlaylistItem
import com.keval.music.core.vids.Video
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.shape.CircleShape
import com.keval.vids.VidsApp
import com.keval.vids.data.Feeds
import com.keval.vids.data.LibraryData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay

/** What the activity does for the screens. */
interface Host {
    fun setFullscreen(on: Boolean)
    /** [upright]: the video is taller than wide, so the screen stays as it is held. */
    fun setFullscreen(on: Boolean, upright: Boolean) = setFullscreen(on)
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
    /** The Video side's settings; Music has its own, as the YouTube Music app does. */
    data object Settings : Page
    data object MusicSettings : Page
    /** The songs you played here. */
    data object Played : Page
    /** The equaliser, and what you heard this month. */
    data object Sound : Page
    data object MonthOf : Page
    /** A whole year of songs, like "2026". */
    data class YearOf(val year: String) : Page
    /** How long you watched. */
    data object Time : Page
    /** The music files on this device. */
    data object OnPhone : Page
    data object Podcasts : Page
    data object Notifications : Page
    data object Update : Page
    /** An album, playlist, artist or mood on the Music side. */
    data class MusicOf(val group: MusicItem.Group) : Page
}

class Nav(start: Int = 0) {
    /** 0 to 3 are the tabs of the Video side, 10 to 13 those of the Music side. */
    var tab by mutableIntStateOf(start)
    val music: Boolean get() = tab >= MUSIC
    /** The first tab of the side you're on: where Back leads. */
    val home: Int get() = if (music) MUSIC else 0
    /** The switch between the sides, on its way from 0 (Video) to 1 (Music); every page draws the same one. */
    val side = Animatable(if (start >= MUSIC) 1f else 0f)

    /** The page to play on a TV. */
    var tvOpen by mutableStateOf(false)
    /** The song's words fill the screen. */
    var words by mutableStateOf(false)
    /** Big buttons over everything, for on the road. */
    var drive by mutableStateOf(false)

    /** Where the switch's two halves are in the window. */
    val halves = arrayOfNulls<androidx.compose.ui.geometry.Offset>(2)
    /** The side that opens over the other: Music or not. Going back halfway it's still the same one, closing. */
    var opens = !music
    /** Where a side opens from: its half of the switch. */
    fun sideAt(music: Boolean, width: Float) = halves[if (music) 1 else 0] ?: androidx.compose.ui.geometry.Offset(width / 2f, 0f)
    /** The song in the player turning into its video, or back. */
    var swap by mutableStateOf<Swap?>(null)
    val bars = Bars()
    /** The Music side's tabs, when they fold away. */
    val folding = Folding()
    /** The page under the Music side's glass bar. */
    val behind = Behind()

    /** The settings of the side you're on. */
    fun openSettings() = push(if (music) Page.MusicSettings else Page.Settings)

    fun goSide(music: Boolean) { if (music != this.music) goTab(if (music) MUSIC else 0) }

    companion object { const val MUSIC = 10 }

    val stack = mutableStateListOf<Page>()
    var watchOpen by mutableStateOf(false)
    var fullscreen by mutableStateOf(false)
    /** Said or sent to the app to look for; the search page takes it from here. */
    var asked by mutableStateOf<String?>(null)
    /** Goes up when you tap the tab you're on: its list goes back to the top. */
    var again by mutableIntStateOf(0)

    /** The tapped card's picture, growing into the player. */
    var flight by mutableStateOf<Flight?>(null)
    /** The player came out of a card this time, so it doesn't rise from below as well. */
    var flew by mutableStateOf(false)
    /** The picture of the big card you're on, which lights the Home pages. */
    var seen by mutableStateOf<String?>(null)
    /** Music Home's cards while they're there: the page's light goes along with them. */
    var heroLight by mutableStateOf<HeroLight?>(null)
    /** How far the player is pulled down by a finger, 0 to 1. */
    var pull by mutableFloatStateOf(0f)

    /** [queue] is a playlist to play through; without one YouTube's own pick follows. */
    fun openVideo(v: Video, queue: List<Video>? = null, title: String = "", startMs: Long? = null) {
        flight = if (watchOpen) null else Flights.of(v.id)
        if (!watchOpen) flew = flight != null
        // A preview in the list goes on from where it was.
        VidsApp.app.player.open(v, startMs ?: SilentStage.placeOf(v.id), queue = queue, title = title)
        watchOpen = true
    }

    /** A song from the Music side. [queue] is the album or playlist it's in; the radio follows. */
    fun openSong(v: Video, queue: List<Video>? = null, title: String = "", radio: Boolean = false) {
        flight = if (watchOpen) null else Flights.of(v.id)
        if (!watchOpen) flew = flight != null
        VidsApp.app.player.openSong(v, queue, title, radio)
        watchOpen = true
    }

    fun openMusic(i: MusicItem) = when (i) {
        is MusicItem.Song -> openSong(i.video)
        is MusicItem.Group -> push(Page.MusicOf(i))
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
        val was = music
        tab = i
        if (music != was) VidsApp.app.settings.music.value = music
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

    // ---- The Music side ----
    private val songs get() = app.songs
    /** The moods above Music's Home; "All" is the home itself. */
    var moods by mutableStateOf<List<MusicItem.Group>>(emptyList())
        private set
    var mood by mutableStateOf(Feeds.ALL)
    private val musicPagers = HashMap<String, Pager<MusicShelf>>()
    val musicLists = HashMap<String, LazyListState>()

    private fun shelves(name: String, load: suspend () -> Feed<MusicShelf>): Pager<MusicShelf> {
        account
        return musicPagers.getOrPut(name) { Pager(scope, { it.title + "/" + it.items.firstOrNull()?.key }) { load() } }
    }
    fun music(mood: String): Pager<MusicShelf> = shelves("home/$mood") { songs.home(moods.firstOrNull { it.title == mood }) }
    fun musicExplore() = shelves("explore") { songs.explore() }
    fun musicLibrary() = shelves("library") { songs.library() }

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
        scope.launch { songs.moods.collect { m -> if (m.isNotEmpty()) moods = m; if (mood != Feeds.ALL && m.none { it.title == mood }) mood = Feeds.ALL } }
        scope.launch {
            app.account.state.map { it.signedIn to it.signIns }.distinctUntilChanged().drop(1).collect {
                feeds.reset()
                homePagers.clear()
                homeLists.clear()
                songs.reset()
                musicPagers.clear()
                musicLists.clear()
                account++
                if (shorts.loaded) shorts.load()
                if (subs.loaded) subs.load()
            }
        }
        scope.launch { app.homeAgain.drop(1).collect { homePagers.clear(); homeLists.clear(); account++ } }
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
    Row(Modifier.fillMaxWidth().statusBarsPadding().height(62.dp).padding(start = 16.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        VidsMark(34.dp)
        Spacer(Modifier.width(10.dp))
        SideSwitch(nav)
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
        Box(Modifier.fillMaxSize().background(Color.Black)) { PlayerSurface(player.exo, Modifier.fillMaxSize()) }
        return
    }

    val dark = V.dark
    val upNext by player.upNext.collectAsState()
    val asVideo by player.picture.collectAsState()
    val cover = upNext.song && !asVideo
    LaunchedEffect(dark, nav.watchOpen, nav.tab, nav.stack.size, cover) {
        host.lightStatusBar(!dark && (!nav.watchOpen || cover) && !(nav.tab == 1 && nav.stack.isEmpty()))
    }
    LaunchedEffect(video?.id) { if (video != null) host.askNotifications() }

    BackHandler(enabled = !nav.watchOpen && nav.stack.isNotEmpty()) { nav.pop() }
    BackHandler(enabled = !nav.watchOpen && nav.stack.isEmpty() && nav.tab != nav.home) { nav.tab = nav.home }
    val feel = LocalHapticFeedback.current
    LaunchedEffect(nav.music) {
        val to = if (nav.music) 1f else 0f
        if (nav.side.value == to) return@LaunchedEffect
        if (nav.side.value == 0f || nav.side.value == 1f) nav.opens = nav.music
        nav.side.animateTo(to, tween(SIDE_MS, easing = SIDE_EASE))
        feel.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
    nav.bars.travel = with(androidx.compose.ui.platform.LocalDensity.current) { 102.dp.toPx() }
    // Another page or topic starts with its bars.
    LaunchedEffect(nav.tab, nav.stack.size, model.homeChip, nav.again, nav.watchOpen) { nav.bars.show() }

    val wide = sideTabs
    val onShorts = nav.tab == 1 && nav.stack.isEmpty()
    val open = nav.watchOpen && video != null
    val over = animateFloatAsState(if (open) 1f else 0f, tween(if (open) Motion.PLAYER_MS else 300, easing = Motion.ACROSS), label = "over")
    // The page steps back while the player is in front of it, and isn't drawn at all once it's covered.
    fun covered() = over.value * (1f - nav.pull)
    // Closing a song sends its cover back into the small player.
    var wasOpen by remember { mutableStateOf(false) }
    val tall = with(androidx.compose.ui.platform.LocalDensity.current) { androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp.toPx() }
    LaunchedEffect(nav.watchOpen) {
        val v = video
        if (wasOpen && !nav.watchOpen && cover && v != null) PictureAt.now?.let { nav.flight = Flight(v.image, it.translate(0f, nav.pull * tall), PictureAt.corner, home = true) }
        wasOpen = nav.watchOpen
    }
    val atHome = nav.stack.isEmpty() && nav.tab == nav.home
    val light = if (atHome) nav.seen ?: video?.image else video?.image ?: nav.seen
    // Music's dock floats over the pages, Video's bar lies along the bottom; lists end with this much room.
    val docked = video != null && !onShorts
    val low = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val look = DockLook.of(VidsApp.app.settings.musicDock.flow.collectAsState().value)
    LaunchedEffect(nav.tab, nav.stack.size, look) { nav.folding.open = true }
    fun room(music: Boolean) = if (music) low + dockRoom(look, docked, !wide)
        else low + (if (docked) BAR_MINI else 0.dp) + (if (!wide) BAR else 0.dp) + 8.dp
    Box(Modifier.fillMaxSize()) {
        Box(if (nav.music && look == DockLook.GLASS && Behind.can) Modifier.fillMaxSize().keptFor(nav.behind) else Modifier.fillMaxSize()) {
        BothSides(nav) { music -> Box(Modifier.fillMaxSize().ofSide(nav, music, still = true).aura(light, along = if (music && atHome) nav.heroLight else null)) }
        Row(
            Modifier.fillMaxSize().drawWithContent { if (covered() < 1f) { drawContent(); drawRect(Color.Black, alpha = covered() * 0.55f) } }
                .graphicsLayer {
                    val c = covered()
                    scaleX = 1f - 0.06f * c; scaleY = scaleX
                    if (c > 0f) { shape = RoundedCornerShape(22.dp * c); clip = true }
                },
        ) {
        if (wide) Box { BothSides(nav) { music -> SideBar(nav, music, dark = onShorts, Modifier.ofSide(nav, music)) } }
        Column(Modifier.weight(1f).fillMaxHeight()) {
            Box(Modifier.weight(1f).padding(bottom = if (onShorts && !wide) low + BAR else 0.dp).then(if (onShorts) Modifier else Modifier.nestedScroll(if (nav.music) nav.folding else nav.bars))) {
                val chain = listOf("tab${nav.tab}") + nav.stack.mapIndexed { i, p -> "$i:$p" }
                val target = PageAt(chain.last(), chain.size, nav.stack.lastOrNull(), nav.tab)
                // Every page keeps what it loaded and where it was until you leave it for good.
                val holder = rememberSaveableStateHolder()
                val book = remember { PageBook() }
                LaunchedEffect(chain) { book.keepOnly(chain + (VIDEO_TABS + MUSIC_TABS).map { "tab${it.id}" }).forEach { holder.removeState(it) } }
                AnimatedContent(targetState = target, transitionSpec = { Motion.page(this) }, contentKey = { it.key }, label = "page") { at ->
                    val t: Any = at.page ?: at.tab
                    val shown: @Composable () -> Unit = { when (t) {
                        Page.Search -> SearchScreen(model, nav, host)
                        is Page.ChannelOf -> ChannelScreen(t.url, t.name, nav)
                        is Page.PlaylistOf -> PlaylistScreen(t.item, nav)
                        is Page.Saved -> SavedScreen(t.kind, nav)
                        Page.Settings -> SettingsScreen(nav)
                        Page.MusicSettings -> SettingsScreen(nav, music = true)
                        Page.Played -> PlayedScreen(nav)
                        Page.Sound -> SoundScreen(nav)
                        Page.MonthOf -> MonthScreen(nav)
                        is Page.YearOf -> YearScreen(t.year, nav)
                        Page.Time -> TimeScreen(nav)
                        Page.OnPhone -> OnPhoneScreen(nav)
                        Page.Podcasts -> PodcastsScreen(nav)
                        Page.Update -> UpdateScreen(nav)
                        Page.Notifications -> NotificationsScreen(model, nav)
                        is Page.MusicOf -> MusicGroupScreen(t.group, nav)
                        10 -> MusicHome(model, nav)
                        11 -> MusicExplore(model, nav)
                        12 -> MusicLibrary(model, nav)
                        1 -> ShortsScreen(model, nav)
                        2 -> SubsScreen(model, nav)
                        3 -> YouScreen(nav)
                        13 -> MusicYouScreen(model, nav)
                        else -> HomeScreen(model, nav)
                    } }
                    val page = remember(at.key) { book.page(at.key) }
                    CompositionLocalProvider(LocalTvPage provides page, LocalPageScope provides model.scope, LocalDock provides room(at.tab >= Nav.MUSIC)) {
                        // Shorts choose their own place each time they open.
                        val music = at.tab >= Nav.MUSIC
                        SideTheme(music) { Box(Modifier.fillMaxSize().ofSide(nav, music)) { if (t == 1) shown() else holder.SaveableStateProvider(at.key) { shown() } } }
                    }
                }
            }
        }
        }
        }
        // Under the open player there's nothing to see, so the dock goes out of the way.
        val away = Modifier.graphicsLayer { translationY = covered() * size.height * 0.5f; alpha = 1f - covered() }
        BothSides(nav) { music ->
            val onOpen = { nav.flight = Flights.of(MINI_ID); nav.flew = nav.flight != null; nav.watchOpen = true }
            Box(Modifier.fillMaxSize().ofSide(nav, music), contentAlignment = Alignment.BottomCenter) {
                if (music) {
                    MusicDock(nav, look, docked, wide, nav.behind, away, onOpen) { player.close() }
                } else if (!wide || docked) {
                    val black = onShorts && !wide
                    Column(Modifier.padding(start = if (wide) 88.dp else 0.dp).then(away)
                        // The small player stays; the tabs go below the edge.
                        .graphicsLayer { if (!wide) translationY = nav.bars.away * (if (docked) BAR else BAR + low).toPx() }.fillMaxWidth().background(if (black) Color.Black else V.glass)) {
                        AnimatedVisibility(
                            docked && !nav.watchOpen,
                            enter = expandVertically(tween(260, easing = Motion.IN), Alignment.Top) + fadeIn(tween(160)), exit = shrinkVertically(tween(200), Alignment.Top) + fadeOut(tween(120)),
                        ) { MiniPlayer(onOpen, onClose = { player.close() }) }
                        if (!wide) { HorizontalDivider(thickness = 0.6.dp, color = if (black) Color(0x33FFFFFF) else V.rim); FlatTabs(nav, dark = black || V.dark) }
                        Spacer(Modifier.navigationBarsPadding())
                    }
                }
            }
        }
        val tv = VidsApp.app.remote.state.collectAsState().value as? com.keval.vids.tv.TvRemote.State.On
        // What was opened went to the TV: its remote shows instead of a player.
        LaunchedEffect(nav.watchOpen, video == null, tv != null) { if (tv != null && nav.watchOpen && video == null) { nav.watchOpen = false; nav.flight = null; nav.tvOpen = true } }
        if (!onShorts) SideTheme(nav.music) {
            Column(Modifier.align(Alignment.BottomStart).padding(start = if (wide) 100.dp else 12.dp, end = 12.dp, bottom = room(nav.music) + 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // The ghost beside the bell says it already, where it shows.
                val ghost = VidsApp.app.settings.privateButton.flow.collectAsState().value && nav.stack.isEmpty() && (nav.tab == 0 || nav.tab == 2)
                if (!nav.music && !ghost && VidsApp.app.settings.private.flow.collectAsState().value) PrivateSign(Modifier)
                if (tv != null) TvStrip(tv.name, { nav.tvOpen = true }, Modifier)
            }
        }
        SideLight(nav)
        AnimatedVisibility(
            nav.watchOpen && video != null,
            enter = if (nav.flew) fadeIn(tween(90)) else Motion.playerIn, exit = if (cover) Motion.songOut else Motion.playerOut,
        ) {
            Crossfade(cover, animationSpec = tween(420), label = "song") { song -> SideTheme(music = song) { if (song) SongScreen(nav) else WatchScreen(nav, host) } }
        }
        SwapLight(nav)
        nav.flight?.let { f -> FlyingPicture(f, { if (f.home) MiniAt.now else PictureAt.now }, { if (!f.home) PictureAt.corner else if (nav.music) look.corner else 14.dp }) { if (nav.flight === f) nav.flight = null } }
    }
    if (nav.drive) SideTheme(true) { DriveMode(host) { nav.drive = false } }
    SideTheme(nav.music) { BreakAsk() }
    if (nav.tvOpen) SideTheme(nav.music) { TvSheet { nav.tvOpen = false } }
    // Never over a video, and not on top of the update page itself.
    val offer by VidsApp.app.updater.offer.collectAsState()
    val playing by player.playing.collectAsState()
    // Once it's on the screen the card stays through the download, up to Install.
    var updating by remember { mutableStateOf(false) }
    val free = !nav.watchOpen && !onShorts && nav.stack.lastOrNull() != Page.Update
    LaunchedEffect(offer, playing, free) { if (!free) updating = false else if (offer && !playing) updating = true }
    if (updating && free) SideTheme(nav.music) { UpdateSheet { updating = false } }
}

internal class Tab(val id: Int, val label: String, val icon: ImageVector, val on: ImageVector)

private val VIDEO_TABS = listOf(
    Tab(0, "Home", Icons.Outlined.Home, Icons.Filled.Home),
    Tab(1, "Shorts", VIcons.shorts, VIcons.shortsOn),
    Tab(2, "Subscriptions", Icons.Outlined.Subscriptions, Icons.Filled.Subscriptions),
    Tab(3, "You", Icons.Outlined.AccountCircle, Icons.Filled.AccountCircle),
)

internal val MUSIC_TABS = listOf(
    Tab(10, "Home", Icons.Outlined.Home, Icons.Filled.Home),
    Tab(11, "Explore", Icons.Outlined.Explore, Icons.Filled.Explore),
    Tab(12, "Library", Icons.Outlined.LibraryMusic, Icons.Filled.LibraryMusic),
    Tab(13, "You", Icons.Outlined.AccountCircle, Icons.Filled.AccountCircle),
)

/** The tabs along the left edge on a wide screen, big enough to hit in a moving car. */
@Composable
private fun SideBar(nav: Nav, music: Boolean, dark: Boolean, modifier: Modifier) {
    val bg = if (dark) Color.Black else Color.Transparent
    val ink = if (dark) Color.White else V.ink
    val pick = if (dark) Color(0xFF272727) else V.chip
    Column(
        modifier.width(88.dp).fillMaxHeight().background(bg).statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        (if (music) MUSIC_TABS else VIDEO_TABS).forEach { tab ->
            val i = tab.id
            val on = nav.tab == i
            Column(
                Modifier.fillMaxWidth().height(68.dp).clip(RoundedCornerShape(if (music) 22.dp else 12.dp)).background(animateColorAsState(if (on) pick else pick.copy(alpha = 0f), tween(180), label = "tab").value)
                    .clickable { nav.watchOpen = false; nav.goTab(i) },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
            ) {
                Icon(if (on) tab.on else tab.icon, tab.label, tint = ink, modifier = Modifier.size(26.dp).hop(on))
                Text(tab.label, style = Type.tab.copy(fontSize = 11.sp), color = ink, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

/** The Video side's flat bar and the small player on top of it. */
private val BAR = 50.dp
private val BAR_MINI = 62.dp
internal const val MINI_ID = "small player"

/** The Video side's tabs, as on YouTube: pictures without words, and your own picture for You. */
@Composable
private fun FlatTabs(nav: Nav, dark: Boolean) {
    val ink = if (dark) Color(0xFFF1F1F1) else V.ink
    val me by VidsApp.app.account.state.collectAsState()
    Row(Modifier.fillMaxWidth().height(BAR).graphicsLayer { alpha = 1f - nav.bars.away }) {
        VIDEO_TABS.forEach { tab ->
            val on = nav.tab == tab.id
            Box(
                Modifier.weight(1f).fillMaxSize().semantics { selected = on; if (tab.id == 3 && me.signedIn) contentDescription = tab.label }
                    .clickable(remember { MutableInteractionSource() }, indication = null) { nav.watchOpen = false; nav.goTab(tab.id) },
                contentAlignment = Alignment.Center,
            ) {
                if (tab.id == 3 && me.signedIn) Box(Modifier.hop(on).size(32.dp).border(2.dp, animateColorAsState(if (on) ink else ink.copy(alpha = 0f), tween(200), label = "me").value, CircleShape), contentAlignment = Alignment.Center) { Avatar(me.avatar, me.name.ifBlank { "Y" }, 25.dp) }
                else Icon(if (on) tab.on else tab.icon, tab.label, tint = ink, modifier = Modifier.size(27.dp).hop(on))
            }
        }
    }
}

/** The small player above the tabs: the video keeps playing in it, from edge to edge. The Music side's are in Docks.kt. */
@Composable
private fun MiniPlayer(onOpen: () -> Unit, onClose: () -> Unit) {
    val player = VidsApp.app.player
    val video by player.video.collectAsState()
    val playing by player.playing.collectAsState()
    val watch by player.watch.collectAsState()
    val v = video ?: return
    val up by player.upNext.collectAsState()
    val picture by player.picture.collectAsState()
    val cover = up.song && !picture
    var progress by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(v.id) {
        while (true) {
            val d = player.exo.duration
            progress = if (d > 0) (player.exo.currentPosition.toFloat() / d).coerceIn(0f, 1f) else 0f
            delay(500)
        }
    }
    val scope = rememberCoroutineScope()
    val aside = remember { Animatable(0f) }
    Column(
        Modifier.fillMaxWidth().graphicsLayer { translationX = aside.value; alpha = 1f - (abs(aside.value) / size.width.coerceAtLeast(1f)).coerceIn(0f, 1f) * 0.7f }
            // Up opens it, a swipe to either side closes it.
            .pointerInput(Unit) {
                var up = 0f
                detectVerticalDragGestures(onDragStart = { up = 0f }) { c, dy -> c.consume(); up -= dy; if (up > 18.dp.toPx()) { up = Float.NEGATIVE_INFINITY; onOpen() } }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        scope.launch {
                            if (abs(aside.value) > size.width * 0.3f) { aside.animateTo(if (aside.value > 0) size.width.toFloat() else -size.width.toFloat(), tween(160)); onClose() }
                            else aside.animateTo(0f, spring(dampingRatio = 0.75f, stiffness = 500f))
                        }
                    },
                    onDragCancel = { scope.launch { aside.animateTo(0f) } },
                ) { c, dx -> c.consume(); scope.launch { aside.snapTo(aside.value + dx) } }
            }
            .clickable(onClick = onOpen),
    ) {
        Row(Modifier.fillMaxWidth().height(60.dp).padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            DisposableEffect(Unit) { onDispose { MiniAt.now = null } }
            if (cover) SongCover(v, Modifier.padding(start = 9.dp).size(46.dp).flies(MINI_ID, v.image, 14.dp).onPlaced { MiniAt.now = it.boundsInWindow() }, 14.dp)
            else Box(Modifier.width(107.dp).height(60.dp).background(Color.Black)) {
                if (watch != null) PlayerSurface(player.exo, Modifier.fillMaxSize())
                else coil3.compose.AsyncImage(v.image, null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(v.title.ifBlank { "Loading" }, style = Type.rowTitle, color = V.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(v.channel, style = Type.meta, color = V.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = { player.toggle() }) { PlayPauseIcon(playing, V.ink, Modifier.size(28.dp)) }
            if (cover) IconButton(onClick = { player.next() }) { Icon(Icons.Rounded.SkipNext, "Next", tint = V.ink, modifier = Modifier.size(28.dp)) }
            else IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Close", tint = V.ink, modifier = Modifier.size(26.dp)) }
        }
        val red = V.red
        // Drawn from the player's place, so the row itself isn't built again every half second.
        Box(Modifier.fillMaxWidth().height(2.dp).background(V.line).drawBehind { drawRect(red, size = size.copy(width = size.width * progress)) })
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
    DockRoom()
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
            if (kind == "history" && data.videos.isNotEmpty()) IconButton(onClick = { clearing = true }) { Icon(Icons.Outlined.Delete, "Clear all watch history", tint = V.ink) }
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
                    item { DockRoom() }
                }
                else -> {
                    val progress = data.videos.associate { w -> w.video.id to (if (w.video.durationSec > 0) w.positionMs / (w.video.durationSec * 1000f) else null) }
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
                    item { if (rest != null) ListFooter(rest) else DockRoom() }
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
    val here = when (kind) { "history" -> data.videos.map { it.video }; "later" -> data.later; else -> data.likedVideos }
    val more = rest?.items.orEmpty()
    if (more.isEmpty()) return here
    val seen = here.mapTo(HashSet()) { it.id }
    return here + more.filter { it.id !in seen && (kind != "history" || it.id !in data.hidden.removed) && (kind != "liked" || !data.apart.inMusic(it)) }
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
