@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.keval.vids.ui

import androidx.compose.foundation.border
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.AnimatedVisibility
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.outlined.WatchLater
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import com.keval.music.core.vids.ChannelPage
import com.keval.music.core.vids.ChannelTab
import com.keval.music.core.vids.Hit
import com.keval.music.core.vids.PlaylistItem
import com.keval.music.core.vids.Video
import com.keval.music.core.vids.VidsText
import com.keval.vids.VidsApp
import com.keval.vids.data.Feeds
import com.keval.vids.data.LibraryData
import com.keval.vids.data.UpdatePhase
import com.keval.vids.data.Updater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** The TV layout: a left menu, rows of cards and a player, all driven by a remote and read from a sofa. */
@Composable
fun TvRoot(nav: Nav, model: AppModel, host: Host) {
    val light = VidsApp.app.settings.theme.flow.collectAsState().value == 1 && !nav.watchOpen && !(nav.tab == 1 && nav.stack.isEmpty())
    if (TvColors.light != light) TvColors.light = light
    val up by VidsApp.app.player.upNext.collectAsState()
    val picture by VidsApp.app.player.picture.collectAsState()
    val clean = if (nav.watchOpen) !up.song || picture else !nav.music
    if (TvColors.clean != clean) TvColors.clean = clean
    VidsTheme(dark = !light, clean = clean) { TvPages(nav, model, host) }
}

@Composable
private fun TvPages(nav: Nav, model: AppModel, host: Host) = TvScale {
    val player = VidsApp.app.player
    val updater = VidsApp.app.updater
    val video by player.video.collectAsState()
    val playing by player.playing.collectAsState()
    val offer by updater.offer.collectAsState()
    val holder = rememberSaveableStateHolder()
    val book = remember { PageBook() }
    val rail = remember { FocusRequester() }
    var inRail by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf<TvMenuFor?>(null) }
    val chain = listOf("tab${nav.tab}") + nav.stack.mapIndexed { i, p -> "$i:$p" }
    LaunchedEffect(chain) { book.keepOnly(chain).forEach { holder.removeState(it) } }

    BackHandler(enabled = !nav.watchOpen && nav.stack.isNotEmpty()) { nav.pop() }
    BackHandler(enabled = !nav.watchOpen && nav.stack.isEmpty() && nav.tab != nav.home) { nav.tab = nav.home }
    // On Home, Back goes to the menu first; from there it leaves the app.
    BackHandler(enabled = !nav.watchOpen && nav.stack.isEmpty() && nav.tab == nav.home && !inRail) { runCatching { rail.requestFocus() } }
    val up by player.upNext.collectAsState()
    val picture by player.picture.collectAsState()
    LaunchedEffect(nav.music) { nav.side.animateTo(if (nav.music) 1f else 0f, tween(260, easing = Motion.IN)) }
    if (nav.watchOpen && video != null) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            if (up.song && !picture) Box(Modifier.fillMaxSize().arrive(y = 18.dp, ms = 320)) { TvSong(nav) }
            else Box(Modifier.fillMaxSize().arrive(ms = 220)) { TvWatch(nav) }
        }
        return@TvScale
    }
    val key = chain.last()
    val glow = remember { mutableStateOf<String?>(null) }
    val atTop = remember { mutableStateOf(true) }
    // Moving fast along a row doesn't light every picture on the way.
    var lit by remember { mutableStateOf(glow.value) }
    LaunchedEffect(glow.value) { if (lit != null) delay(240); lit = glow.value }
    Box(Modifier.fillMaxSize().aura(lit ?: video?.image)) {
        holder.SaveableStateProvider(key) {
            val page = remember(key) { book.page(key) }
            val back = remember(key) { TvReturn(page.spot) }
            CompositionLocalProvider(LocalTvPage provides page, LocalTvReturn provides back, LocalTvMenu provides { menu = it }, LocalTvGlow provides glow, LocalTvAtTop provides atTop) {
                // The new page settles into place; nothing of the old one is drawn along, so slow boxes keep up.
                Box(Modifier.fillMaxSize().padding(start = TV_RAIL).arrive(key, x = if (chain.size > 1) 28.dp else 0.dp, y = if (chain.size > 1) 0.dp else 10.dp, ms = 260)) {
                    when (val p = nav.stack.lastOrNull()) {
                        Page.Search -> TvSearch(model, nav, host)
                        is Page.ChannelOf -> TvChannel(p.url, model, nav)
                        is Page.PlaylistOf -> TvPlaylist(p.item, model, nav)
                        is Page.Saved -> TvSaved(p.kind, model, nav)
                        Page.Settings, Page.Notifications -> TvSettings(nav)
                        Page.MusicSettings -> TvSettings(nav, music = true)
                        // Reached by touch only: on a TV these are choices in the settings and a row on You.
                        Page.Sound, Page.MonthOf, is Page.YearOf, Page.Time, Page.OnPhone, Page.Podcasts -> TvSettings(nav, music = true)
                        Page.Played -> TvPlayed(nav)
                        Page.Update -> TvUpdate()
                        is Page.MusicOf -> TvMusicGroup(p.group, model, nav)
                        null -> when (nav.tab) {
                            1 -> TvShorts(model, nav)
                            2 -> TvSubs(model, nav)
                            3 -> TvYou(nav)
                            13 -> TvMusicYou(model, nav)
                            10 -> TvMusicHome(model, nav)
                            11 -> TvMusicShelves("Explore", model.musicExplore(), nav)
                            12 -> TvMusicLibrary(model, nav)
                            else -> TvHome(model, nav)
                        }
                    }
                }
            }
        }
        AnimatedVisibility(nav.stack.isEmpty() && nav.tab == nav.home && atTop.value, Modifier.align(Alignment.TopEnd).padding(top = TV_TOP, end = TV_END), enter = fadeIn(tween(200)), exit = fadeOut(tween(120))) { TvSideSwitch(nav) }
        TvRail(nav, rail) { inRail = it }
        menu?.let { m -> TvVideoMenu(m, nav) { menu = null } }
        // Never over a video, and not on top of the update page itself.
        val shorts = nav.tab == 1 && nav.stack.isEmpty()
        if (offer && !playing && !shorts && menu == null && nav.stack.lastOrNull() != Page.Update) TvOffer(nav)
        if (!nav.music && VidsApp.app.settings.private.flow.collectAsState().value) PrivateSign(Modifier.align(Alignment.TopEnd).padding(top = 18.dp, end = 30.dp), tv = true)
    }
}

// ---- The left menu -------------------------------------------------------------------------------

@Composable
private fun TvRail(nav: Nav, selected: FocusRequester, onFocus: (Boolean) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val width by animateDpAsState(if (open) 280.dp else TV_RAIL, animationSpec = tween(200, easing = Motion.IN), label = "rail")
    val page = nav.stack.lastOrNull()
    val st by VidsApp.app.account.state.collectAsState()
    val update by VidsApp.app.updater.state.collectAsState()
    val at = when (page) { Page.Search -> 4; Page.Settings, Page.MusicSettings, Page.Update, Page.Notifications -> 5; else -> nav.tab }
    // A shade over the page while the menu is open, so its words read well over any picture.
    AnimatedVisibility(open, Modifier.zIndex(1f), enter = fadeIn(tween(160)), exit = fadeOut(tween(160))) { Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to TvColors.bg.copy(alpha = 0.94f), 0.3f to TvColors.bg.copy(alpha = 0.9f), 0.5f to TvColors.bg.copy(alpha = 0.66f), 1f to TvColors.bg.copy(alpha = 0.4f)))) }
    Column(
        Modifier.fillMaxHeight().width(width).zIndex(2f).alpha(if (LocalTvDim.current.intValue > 0) 0.4f else 1f)
            .onFocusChanged { open = it.hasFocus; onFocus(it.hasFocus) }
            // Going left always lands on the page you're on, not on whatever is at the same height.
            .focusProperties { enter = { selected } }.focusGroup()
            .padding(top = 24.dp, bottom = 24.dp, start = 24.dp, end = if (open) 16.dp else 8.dp)
            .clip(RoundedCornerShape(28.dp)).background(TvColors.glass).border(1.dp, TvColors.rim, RoundedCornerShape(28.dp)).padding(horizontal = 4.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.padding(start = 7.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            VidsMark(34.dp)
            if (open) Text(APP_NAME, color = TvColors.ink, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.padding(start = 12.dp))
        }
        @Composable fun item(i: Int, icon: ImageVector, on: ImageVector, label: String, picture: (@Composable () -> Unit)? = null, dot: Boolean = false, act: () -> Unit) =
            RailItem(icon, on, label, at == i, open, if (at == i) selected else null, picture, dot, act)
        item(4, Icons.Outlined.Search, Icons.Outlined.Search, "Search") { if (page != Page.Search) nav.push(Page.Search) }
        item(nav.home, Icons.Outlined.Home, Icons.Filled.Home, "Home") { nav.goTab(nav.home) }
        if (nav.music) {
            item(11, Icons.Outlined.Explore, Icons.Filled.Explore, "Explore") { nav.goTab(11) }
            item(12, Icons.Outlined.LibraryMusic, Icons.Filled.LibraryMusic, "Library") { nav.goTab(12) }
        } else {
            item(1, VIcons.shorts, VIcons.shortsOn, "Shorts") { nav.goTab(1) }
            item(2, Icons.Outlined.Subscriptions, Icons.Filled.Subscriptions, "Subscriptions") { nav.goTab(2) }
        }
        item(nav.home + 3, Icons.Outlined.AccountCircle, Icons.Outlined.AccountCircle, if (st.signedIn) st.name.ifBlank { "You" } else "You", if (st.signedIn) { { Avatar(st.avatar, st.name.ifBlank { "Y" }, 28.dp) } } else null) { nav.goTab(nav.home + 3) }
        Spacer(Modifier.weight(1f))
        // Music plays on while you browse; this goes back to it.
        val song by VidsApp.app.player.video.collectAsState()
        val up by VidsApp.app.player.upNext.collectAsState()
        song?.takeIf { up.song }?.let { s -> item(6, Icons.Outlined.MusicNote, Icons.Outlined.MusicNote, "Now playing", { SongCover(s, Modifier.size(28.dp), 6.dp) }) { nav.watchOpen = true } }
        val new = update.phase == UpdatePhase.AVAILABLE || update.phase == UpdatePhase.READY
        item(5, Icons.Outlined.Settings, Icons.Outlined.Settings, "Settings", dot = new) { if (page != Page.Settings && page != Page.MusicSettings) nav.openSettings() }
    }
}

@Composable
private fun RailItem(icon: ImageVector, iconOn: ImageVector, label: String, selected: Boolean, open: Boolean, fr: FocusRequester?, picture: (@Composable () -> Unit)?, dot: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val ink = if (focused) TvColors.onInk else TvColors.ink
    Row(
        Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(24.dp))
            .background(animateColorAsState(if (focused) TvColors.on else if (selected) TvColors.card else Color(0x00FFFFFF), tween(110), label = "rail item").value)
            .then(if (fr != null) Modifier.focusRequester(fr) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .tvClick(onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
            if (picture != null) picture() else Icon(if (selected) iconOn else icon, label, tint = ink, modifier = Modifier.size(26.dp))
            if (dot) Box(Modifier.align(Alignment.TopEnd).size(9.dp).clip(CircleShape).background(V.red))
        }
        if (open) Text(label, color = ink, fontSize = 18.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 18.dp))
    }
}

/** Holding OK on a video: what you can do with it. */
@Composable
private fun TvVideoMenu(m: TvMenuFor, nav: Nav, onClose: () -> Unit) {
    val app = VidsApp.app
    val lib = app.library
    val v = m.video
    val data by lib.data.collectAsState()
    val first = remember { FocusRequester() }
    FocusOnce(first)
    // The remote goes back to the card the menu came from.
    val scope = LocalTvScope.current
    fun close() { onClose(); scope { delay(60); runCatching { m.card.requestFocus() } } }
    TvPanelBox(onBack = ::close) {
        item { TvPanelTitle(v.title, v.channel) }
        item { TvPanelRow("Play", icon = Icons.Rounded.PlayArrow, fr = first) { onClose(); if (nav.music) nav.openSong(v) else nav.openVideo(v) } }
        val later = data.later.any { it.id == v.id }
        item { TvPanelRow(if (later) "Remove from Watch later" else "Save to Watch later", icon = Icons.Outlined.WatchLater) { lib.toggleLater(v); close() } }
        val liked = data.likes(v.id)
        item { TvPanelRow(if (liked) "Remove from Liked videos" else "Like", icon = Icons.Outlined.ThumbUp) { lib.toggleLiked(v); close() } }
        if (v.channelUrl.isNotBlank()) item { TvPanelRow("Go to channel", v.channel, icon = Icons.Outlined.AccountCircle) { onClose(); nav.openChannel(v.channelUrl, v.channel) } }
        if (m.history) item { TvPanelRow("Remove from history", "Only in $APP_NAME", icon = Icons.Outlined.DeleteOutline) { app.account.removeFromHistory(v, onYouTube = false); close() } }
    }
}

/** A new version, told once when the app opens. */
@Composable
private fun TvOffer(nav: Nav) {
    val updater = VidsApp.app.updater
    val s by updater.state.collectAsState()
    val u = s.update ?: return
    val ready = s.phase == UpdatePhase.READY
    TvAsk(
        "$APP_NAME ${u.versionName}", if (ready) "Ready to install" else "A new version, ${Updater.megabytes(u.size)}",
        listOf(
            (if (ready) "Install" else "Update") to { if (!ready) updater.download(); updater.seen(); nav.push(Page.Update) },
            "Later" to { updater.later() },
        ),
        onBack = { updater.later() }, picture = { VidsMark(64.dp) },
    ) { TvNotes(u.notes.take(5)) }
}

@Composable
fun TvNotes(notes: List<String>) {
    Column(Modifier.padding(top = 18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        notes.forEach { n ->
            Row {
                Box(Modifier.padding(top = 9.dp, end = 12.dp).size(6.dp).clip(CircleShape).background(TvColors.ink2))
                Text(n, color = TvColors.ink, fontSize = 16.sp, lineHeight = 22.sp)
            }
        }
    }
}

// ---- Home ----------------------------------------------------------------------------------------

/** How much of a video was watched, for those you didn't finish. */
private fun progress(data: LibraryData): Map<String, Float> = data.videos.filter { it.video.durationSec > 0 && it.positionMs > 0 }.associate { it.video.id to it.positionMs / (it.video.durationSec * 1000f) }

@Composable
private fun TvHome(model: AppModel, nav: Nav) {
    val data by VidsApp.app.library.data.collectAsState()
    val first = remember { FocusRequester() }
    val recommended = model.home("All")
    val keepGoing = remember(data.videos) { data.videos.filter { w -> !w.video.short && w.video.durationSec > 0 && w.positionMs > 10_000 && w.positionMs < w.video.durationSec * 950 }.take(20) }
    val progressOf = remember(data.videos) { progress(data) }
    val any = recommended.items.isNotEmpty() || keepGoing.isNotEmpty()
    LaunchedEffect(Unit) { recommended.ensure(); model.shorts.ensure() }
    TvFocus(first, key = any, enabled = any)
    // Signed in, the rows are the topics YouTube picks for you.
    val mine = model.homeChips.takeIf { it != Feeds.TOPICS }?.drop(1)?.take(10)?.map { it to it }
    val rows = mine ?: listOf("Music" to "Trending in music", "Gaming" to "Gaming", "Live" to "Live now", "Movies" to "Movies and trailers", "News" to "News", "Cricket" to "Cricket", "Comedy" to "Comedy", "Podcasts" to "Podcasts")
    val glow = LocalTvGlow.current
    val show: (Video) -> Unit = { glow.value = it.image }

    if (!any && recommended.error != null) {
        Column(Modifier.padding(start = TV_START, top = 200.dp)) { TvEmpty(recommended.error ?: "", "Try again") { recommended.load() } }
        return
    }
    val list = rememberLazyListState()
    TvTellsTop(list)
    // Mixes and playlists keep YouTube's place between the videos.
    val big = remember(recommended.items, progressOf) {
        recommended.items.mapNotNull { h ->
            when (h) {
                is Hit.V -> h.video.let { v -> TvBig(v.id, "Recommended/${v.id}", v.title, listOf(VidsText.meta(v), if (v.live) "" else VidsText.duration(v.durationSec)).filter { it.isNotBlank() }.joinToString(" · "), v.image, progress = progressOf[v.id] ?: v.watched.takeIf { it > 0 }?.div(100f), live = v.live, menu = v) { nav.openVideo(v) } }
                is Hit.P -> h.playlist.let { p -> TvBig(p.url, "Recommended/${p.url}", p.name, p.by, p.thumb, label = if (p.mix) "Mix" else "Playlist") { nav.openList(p) } }
                else -> null
            }
        }
    }
    TvPin(44.dp) {
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(top = 22.dp, bottom = 90.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            item(key = "recommended") {
                if (big.isNotEmpty()) TvBigRow(big, 498.dp, 280.dp, fr = first) { recommended.more() }
                else if (recommended.loading) Box(Modifier.padding(start = TV_START, top = 12.dp, bottom = 10.dp).size(498.dp, 280.dp).clip(RoundedCornerShape(24.dp)).then(rememberShimmer(TvColors.card, TvColors.glass).block))
            }
            // Why these aren't YouTube's own for you, with a button that asks again.
            if (recommended.note.isNotBlank()) item(key = "note") {
                Row(Modifier.padding(start = TV_START, end = TV_END), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(recommended.note, color = TvColors.ink2, fontSize = 14.sp, lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    TvButton("Try again", spot = "Recommended/note") { recommended.load(refresh = true) }
                }
            }
            if (keepGoing.isNotEmpty()) item(key = "continue") { TvShelf("Continue watching", keepGoing.map { it.video }, nav, progressOf = progressOf, fr = if (big.isEmpty()) first else null, history = true, onFocus = show) }
            if (model.shorts.items.isNotEmpty()) item(key = "shorts") {
                Column {
                    TvRowTitle("Shorts", VIcons.shortsOn)
                    TvRow(model.shorts.items.take(20), { it.id }, gap = 16.dp) { _, s -> TvShortCard(s, "shorts/${s.id}", onFocus = { show(s) }) { model.shortsStart = s.id; nav.goTab(1) } }
                }
            }
            items(rows, key = { it.first }) { (chip, title) -> TvPagerShelf(title, model.home(chip), nav, onFocus = show) }
        }
    }
}

// ---- Subscriptions, You and saved lists ----------------------------------------------------------

@Composable
private fun TvSubs(model: AppModel, nav: Nav) {
    val data by VidsApp.app.library.data.collectAsState()
    val pager = model.subs
    LaunchedEffect(data.subs.size) {
        if (data.subs.isNotEmpty() && model.subsLoadedFor != data.subs.size) { model.subsLoadedFor = data.subs.size; pager.load(refresh = pager.items.isNotEmpty()) }
    }
    if (data.subs.isEmpty()) {
        Column(Modifier.padding(start = TV_START)) {
            TvTitle("Subscriptions")
            TvEmpty("Channels you subscribe to show their newest videos here.", "Find channels") { nav.push(Page.Search) }
        }
        return
    }
    val first = remember { FocusRequester() }
    TvFocus(first)
    TvVideoGrid(
        pager.items, nav, progressOf = progress(data),
        header = {
            Column {
                TvTitle("Subscriptions", pager.note)
                // The row runs to the edges of the screen, past the grid's own margins.
                Box(Modifier.offset(x = -TV_START)) { TvRow(data.subs, { it.url }, gap = 14.dp) { i, c -> TvChannelCard(c, if (i == 0) first else null, "channel/${c.url}") { nav.openChannel(c.url, c.name) } } }
            }
        },
        footer = { TvFooter(pager) }, more = { pager.more() },
    )
}

@Composable
private fun TvTile(icon: ImageVector, title: String, sub: String, fr: FocusRequester? = null, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val ink = if (focused) TvColors.onInk else TvColors.ink
    Row(
        Modifier.width(TV_CARD).height(76.dp).clip(RoundedCornerShape(14.dp)).background(if (focused) TvColors.on else TvColors.card)
            .then(if (fr != null) Modifier.focusRequester(fr) else Modifier)
            .tvSpot("tile/$title").onFocusChanged { focused = it.isFocused }.tvClick(onClick).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = ink, modifier = Modifier.size(26.dp))
        Column(Modifier.padding(start = 14.dp)) {
            Text(title, color = ink, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            Text(sub, color = if (focused) TvColors.on2 else TvColors.ink2, fontSize = 13.sp, maxLines = 1)
        }
    }
}

private fun videos(n: Int) = if (n == 1) "1 video" else "$n videos"

/** You on the Music side. */
@Composable
private fun TvMusicYou(model: AppModel, nav: Nav) {
    val account = VidsApp.app.account
    val data by VidsApp.app.library.data.collectAsState()
    val st by account.state.collectAsState()
    val channel by account.music.state.collectAsState()
    remember { VidsApp.app.months }
    val months by VidsApp.app.heardMonths.collectAsState()
    val pager = model.musicLibrary()
    LaunchedEffect(pager) { pager.ensure() }
    val first = remember { FocusRequester() }
    TvFocus(first)
    TvPin(200.dp) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            item(key = "head") {
                Column {
                    Row(Modifier.padding(start = TV_START, end = TV_END, top = TV_TOP, bottom = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (st.signedIn) Avatar(st.avatar, st.name.ifBlank { "Y" }, 72.dp) else Icon(Icons.Outlined.AccountCircle, null, tint = TvColors.ink2, modifier = Modifier.size(72.dp))
                        Column(Modifier.padding(start = 20.dp).weight(1f)) {
                            Text(if (st.signedIn) st.name.ifBlank { "Your music" } else "You", color = TvColors.ink, fontSize = 30.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            Text(if (st.signedIn) (if (channel.stopped) "Songs aren't sent to YouTube Music. See Music settings" else "In step with YouTube Music") else "Sign in to see your YouTube Music playlists, albums and artists", color = TvColors.ink2, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        if (!st.signedIn || st.ended) TvButton(if (st.signingIn) "Signing in..." else if (st.ended) "Sign in again" else "Sign in", spot = "signin") { account.requestSignIn() }
                    }
                    Row(Modifier.padding(start = TV_START), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                        TvTile(Icons.Outlined.History, "History", data.songs.size.let { n -> if (n == 1) "1 song" else "$n songs" }, first) { nav.push(Page.Played) }
                        if (st.signedIn || data.likedSongs.isNotEmpty()) TvTile(Icons.Outlined.ThumbUp, "Liked songs", "On YouTube Music") { nav.push(Page.MusicOf(com.keval.music.core.vids.MusicCatalog.LIKED)) }
                        TvTile(Icons.Outlined.LibraryMusic, "Library", "Playlists, albums, artists") { nav.goTab(12) }
                        TvTile(Icons.Outlined.Settings, "Music settings", "Sound, lyrics, history") { nav.push(Page.MusicSettings) }
                    }
                }
            }
            if (data.songs.isNotEmpty()) item(key = "played") { TvMusicShelf(com.keval.music.core.vids.MusicShelf("Recently played", data.songs.take(30).map { com.keval.music.core.vids.MusicItem.Song(it) }), nav) }
            months.firstOrNull()?.takeIf { it.top.size > 2 }?.let { m -> item(key = "month") { TvMusicShelf(com.keval.music.core.vids.MusicShelf("Your ${monthName(m.key)}", m.top.take(20).map { com.keval.music.core.vids.MusicItem.Song(it.video) }), nav) } }
            pager.items.firstOrNull { it.title == "Playlists" }?.let { s -> item(key = "lists") { TvMusicShelf(s, nav) } }
        }
    }
}

@Composable
private fun TvYou(nav: Nav) {
    val data by VidsApp.app.library.data.collectAsState()
    val first = remember { FocusRequester() }
    TvFocus(first)
    val history = data.videos.filter { !it.video.short }.take(30)
    val account = VidsApp.app.account
    val st by account.state.collectAsState()
    TvPin(200.dp) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            item(key = "head") {
                Column {
                    Row(Modifier.padding(start = TV_START, end = TV_END, top = TV_TOP, bottom = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (st.signedIn) Avatar(st.avatar, st.name.ifBlank { "Y" }, 72.dp) else Icon(Icons.Outlined.AccountCircle, null, tint = TvColors.ink2, modifier = Modifier.size(72.dp))
                        Column(Modifier.padding(start = 20.dp).weight(1f)) {
                            Text(if (st.signedIn) st.name.ifBlank { "Your channel" } else "You", color = TvColors.ink, fontSize = 30.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            Text(
                                when {
                                    !st.signedIn -> "Sign in to see your own suggestions, history and playlists"
                                    st.syncing -> "${st.handle} · Syncing with YouTube"
                                    else -> "${st.handle} · Synced ${ago(st.lastSync)}"
                                },
                                color = TvColors.ink2, fontSize = 16.sp,
                            )
                            st.error?.let { Text(it, color = V.red, fontSize = 15.sp, modifier = Modifier.padding(top = 4.dp)) }
                        }
                        if (st.ended) TvButton("Sign in again", spot = "signin") { account.requestSignIn() }
                        else if (st.signedIn) TvButton(if (st.syncing) "Syncing..." else "Sync now", spot = "sync") { account.syncNow() }
                        else TvButton(if (st.signingIn) "Signing in..." else "Sign in", spot = "signin") { account.requestSignIn() }
                    }
                    Row(Modifier.padding(start = TV_START), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                        TvTile(Icons.Outlined.History, "History", videos(data.videos.size), first) { nav.push(Page.Saved("history")) }
                        TvTile(Icons.Outlined.WatchLater, "Watch later", videos(data.later.size)) { nav.push(Page.Saved("later")) }
                        TvTile(Icons.Outlined.ThumbUp, "Liked videos", videos(data.likedVideos.size)) { nav.push(Page.Saved("liked")) }
                        TvTile(Icons.Outlined.Subscriptions, "Channels", "${data.subs.size} followed") { nav.push(Page.Saved("subs")) }
                    }
                }
            }
            if (history.isNotEmpty()) item(key = "history") { TvShelf("History", history.map { it.video }, nav, progressOf = progress(data), history = true) }
            if (data.ytPlaylists.isNotEmpty()) item(key = "playlists") {
                Column {
                    TvRowTitle("Your playlists")
                    TvRow(data.ytPlaylists, { it.url }) { _, p -> TvPlaylistCard(p, "playlist/${p.url}") { nav.push(Page.PlaylistOf(p)) } }
                }
            }
            if (data.later.isNotEmpty()) item(key = "later") { TvShelf("Watch later", data.later, nav, list = true) }
            if (data.likedVideos.isNotEmpty()) item(key = "liked") { TvShelf("Liked videos", data.likedVideos, nav, list = true) }
        }
    }
}

@Composable
private fun TvSaved(kind: String, model: AppModel, nav: Nav) {
    val app = VidsApp.app
    val data by app.library.data.collectAsState()
    val first = remember { FocusRequester() }
    val title = when (kind) { "history" -> "History"; "later" -> "Watch later"; "liked" -> "Liked videos"; else -> "Channels" }
    if (kind == "subs") {
        TvFocus(first, enabled = data.subs.isNotEmpty())
        Column {
            Box(Modifier.padding(start = TV_START)) { TvTitle(title, "${data.subs.size} followed") }
            if (data.subs.isEmpty()) Box(Modifier.padding(start = TV_START)) { TvEmpty("You aren't following any channels yet.", "Find channels") { nav.push(Page.Search) } }
            LazyColumn(contentPadding = PaddingValues(start = TV_START, end = TV_END, top = 8.dp, bottom = 48.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
                items(data.subs.chunked(7), key = { it.first().url }) { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) { row.forEach { c -> TvChannelCard(c, if (c === data.subs[0]) first else null, "channel/${c.url}") { nav.openChannel(c.url, c.name) } } }
                }
            }
        }
        return
    }
    val account = app.account
    val signedIn = account.state.collectAsState().value.signedIn
    val rest = keep("rest$signedIn") { java.util.Optional.ofNullable(if (signedIn) Pager(model.scope, { it: Video -> it.id }) { account.savedFeed(kind) } else null) }.orElse(null)
    val videos = savedVideos(data, kind, rest)
    TvFocus(first, enabled = videos.isNotEmpty())
    TvVideoGrid(
        videos, nav, fr = first, history = kind == "history", list = title.takeIf { kind != "history" }, progressOf = progress(data),
        footer = rest?.let { r -> { TvFooter(r) } },
        more = rest?.let { r -> { if (r.loaded) r.more() else if (r.error == null) r.ensure() } },
        moreKey = rest?.items?.size ?: 0,
        header = {
            Column {
                TvTitle(title, if (videos.isEmpty()) "" else videos.size.let { if (rest != null && rest.hasMore) "$it+ videos" else videos(it) })
                if (kind == "history" && videos.isNotEmpty()) TvClearHistory()
                if (videos.isEmpty() && rest?.loading != true) TvEmpty(
                    when (kind) { "history" -> "Videos you watch show here."; "later" -> "Hold OK on any video to save it for later."; else -> "Videos you like show here." }, "Go to Home",
                ) { nav.goTab(0) }
            }
        },
    )
}

/** Clear history with the remote: the button asks what gets cleared where. */
@Composable
private fun TvClearHistory() {
    val account = VidsApp.app.account
    val signedIn = account.state.collectAsState().value.signedIn
    var asking by remember { mutableStateOf(false) }
    val firstChoice = remember { FocusRequester() }
    FocusOnce(firstChoice, key = asking, enabled = asking)
    if (!asking) {
        Row(Modifier.padding(bottom = 8.dp)) { TvButton("Clear all watch history", Icons.Outlined.DeleteOutline, spot = "clear") { asking = true } }
        return
    }
    BackHandler { asking = false }
    Column(Modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            if (signedIn) "Clearing on YouTube removes your whole YouTube watch history on every device. It can't be undone." else "This removes every video from History and where you stopped.",
            color = TvColors.ink, fontSize = 17.sp,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            TvButton("Cancel", fr = firstChoice) { asking = false }
            TvButton(if (signedIn) "Clear only in $APP_NAME" else "Clear") { asking = false; account.clearHistory(onYouTube = false) }
            if (signedIn) TvButton("Clear here and on YouTube") { asking = false; account.clearHistory(onYouTube = true) }
        }
    }
}

// ---- Playlists and channels ----------------------------------------------------------------------

@Composable
private fun TvPlaylist(item: PlaylistItem, model: AppModel, nav: Nav) {
    val app = VidsApp.app
    val pager = keep("list") { Pager(model.scope, { it: Video -> it.id }) { app.feeds.playlist(item) }.also { it.load() } }
    val play = remember { FocusRequester() }
    TvFocus(play, key = pager.items.isNotEmpty(), enabled = pager.items.isNotEmpty())
    TvVideoGrid(
        pager.items, nav, list = item.name,
        header = {
            Column {
                TvTitle(item.name, listOfNotNull(item.by.ifBlank { null }, "Playlist", item.count.takeIf { it >= 0 }?.let { videos(it.toInt()) }).joinToString(" · "))
                if (pager.items.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                    TvButton("Play all", Icons.Rounded.PlayArrow, fr = play) { nav.openVideo(pager.items.first(), pager.items, item.name) }
                    TvButton("Shuffle", Icons.Rounded.Shuffle) { val m = pager.items.shuffled(); nav.openVideo(m.first(), m, item.name) }
                }
            }
        },
        footer = { if (pager.loaded && pager.items.isEmpty()) TvEmpty("This playlist is empty.", "Go back") { nav.pop() } else TvFooter(pager) },
        more = { pager.more() },
    )
}

@Composable
private fun TvChannel(url: String, model: AppModel, nav: Nav) {
    val app = VidsApp.app
    val lib = app.library
    val data by lib.data.collectAsState()
    var page by keep("page") { mutableStateOf<ChannelPage?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var tab by keep("tab") { mutableStateOf(ChannelTab.VIDEOS) }
    val pagers = keep("pagers") { HashMap<String, Pager<Hit>>() }
    val sub = remember { FocusRequester() }
    LaunchedEffect(url, attempt) {
        if (page != null) return@LaunchedEffect
        runCatching { withContext(Dispatchers.IO) { app.catalog.channel(url) } }
            .onSuccess { p -> page = p; if (tab !in p.tabs) tab = p.tabs.firstOrNull() ?: ChannelTab.VIDEOS }
            .onFailure { error = VidsText.problem(it, "Couldn't open this channel.") }
    }
    val p = page
    if (p == null) {
        if (error != null) Column(Modifier.padding(start = TV_START, top = 200.dp)) { TvEmpty(error ?: "", "Try again") { error = null; attempt++ } }
        else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = TvColors.ink2) }
        return
    }
    TvFocus(sub)
    val pager = pagers.getOrPut(tab) { Pager(model.scope, ::hitKey) { app.catalog.channelTab(p, tab) } }
    LaunchedEffect(pager) { pager.ensure() }
    val subscribed = data.subs.any { it.url.trimEnd('/') == p.channel.url.trimEnd('/') }
    TvVideoGrid(
        pager.items.mapNotNull { (it as? Hit.V)?.video?.let { v -> if (tab == ChannelTab.SHORTS) v.copy(short = true) else v } }, nav, progressOf = progress(data),
        header = {
            Column {
                if (p.banner.isNotBlank()) AsyncImage(p.banner, null, contentScale = ContentScale.Crop, modifier = Modifier.padding(top = TV_TOP).fillMaxWidth().aspectRatio(8f).clip(RoundedCornerShape(16.dp)).background(TvColors.card))
                Row(Modifier.padding(top = if (p.banner.isBlank()) TV_TOP else 16.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(p.channel.avatar, p.channel.name, 78.dp)
                    Column(Modifier.padding(start = 20.dp).weight(1f)) {
                        Text(p.channel.name, color = TvColors.ink, fontSize = 30.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(VidsText.subscribers(p.channel.subscribers), color = TvColors.ink2, fontSize = 16.sp)
                    }
                    TvButton(if (subscribed) "Subscribed" else "Subscribe", fr = sub, on = subscribed) { lib.toggleSub(p.channel) }
                }
                if (p.tabs.size > 1) Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(bottom = 6.dp)) {
                    p.tabs.forEach { t -> TvButton(t, on = t == tab, spot = "tab/$t") { tab = t } }
                }
                val lists = pager.items.mapNotNull { (it as? Hit.P)?.playlist }
                if (lists.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(20.dp), modifier = Modifier.padding(top = 12.dp)) {
                    lists.chunked(4).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) { row.forEach { pl -> TvPlaylistCard(pl, "playlist/${pl.url}") { nav.openList(pl) } } } }
                }
            }
        },
        footer = { if (pager.loaded && pager.items.isEmpty()) Text("Nothing here yet.", color = TvColors.ink2, fontSize = 17.sp, modifier = Modifier.padding(top = 12.dp)) else TvFooter(pager) },
        more = { pager.more() },
    )
}
