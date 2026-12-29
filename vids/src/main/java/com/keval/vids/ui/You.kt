package com.keval.vids.ui

import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Podcasts
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.border
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Check
import com.keval.music.core.vids.Reached
import com.keval.music.core.vids.Outbox
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistPlay
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.outlined.WatchLater
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.keval.music.core.vids.Video
import com.keval.vids.VidsApp
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.draw.drawBehind
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import com.keval.vids.data.AccountState

// ---- Subscriptions -------------------------------------------------------------------------------

@Composable
fun SubsScreen(model: AppModel, nav: Nav) {
    val lib = VidsApp.app.library
    val data by lib.data.collectAsState()
    val pager = model.subs
    LaunchedEffect(data.subs.size) {
        if (data.subs.isNotEmpty() && model.subsLoadedFor != data.subs.size) {
            model.subsLoadedFor = data.subs.size
            pager.load(refresh = pager.items.isNotEmpty())
        }
    }
    var filter by remember { mutableStateOf("All") }
    var menu by remember { mutableStateOf<Video?>(null) }
    val list = rememberLazyListState()
    LoadMore(list, pager)
    val columns = cardColumns
    val day = 86_400_000L
    val now = System.currentTimeMillis()
    val started = data.videos.filter { it.positionMs > 5_000 }.associate { it.video.id to it }
    val shown = when (filter) {
        "Today" -> pager.items.filter { it.uploadedAt > now - day }
        "Videos" -> pager.items.filter { !it.live && !it.short }
        "Live" -> pager.items.filter { it.live }
        "Continue watching" -> pager.items.filter { it.id in started }
        else -> pager.items
    }

    if (data.subs.isEmpty()) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.padding(top = videoHeader)) { EmptyBox("Don't miss new videos", "Subscribe to channels and their newest videos show up here.") }
            VideoHeader(model, nav)
        }
        return
    }
    HeadedList(model, nav, pager.refreshing, { pager.load(refresh = true) }) { top ->
            WithSilent(list, nav, shown) {
            LazyColumn(state = list, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(top = top)) {
                item(key = "channels") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LazyRow(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            items(data.subs, key = { it.url }) { c ->
                                Column(Modifier.width(64.dp).clickable { nav.openChannel(c.url, c.name) }, horizontalAlignment = Alignment.CenterHorizontally) {
                                    Avatar(c.avatar, c.name, 56.dp)
                                    Text(c.name, style = Type.meta, color = V.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                                }
                            }
                        }
                        Text("All", style = Type.button, color = V.link, modifier = Modifier.clickable { nav.push(Page.Saved("subs")) }.padding(horizontal = 16.dp, vertical = 20.dp))
                    }
                }
                item(key = "chips") {
                    ChipRow(listOf("All", "Today", "Videos", "Live", "Continue watching"), filter, onSelect = { filter = it }, modifier = Modifier.padding(vertical = 10.dp))
                }
                if (pager.note.isNotBlank()) item(key = "note") { NoteBar(pager.note, Modifier.padding(bottom = 8.dp)) { pager.load(refresh = true) } }
                videoGrid(shown, columns) { v ->
                    val w = started[v.id]
                    VideoCard(
                        v, onClick = { nav.openVideo(v) }, onChannel = { nav.openChannel(v.channelUrl, v.channel) }, onMore = { menu = v },
                        progress = w?.let { if (it.video.durationSec > 0) it.positionMs / (it.video.durationSec * 1000f) else null },
                    )
                }
                item { if (pager.loaded && shown.isEmpty()) EmptyBox("Nothing here", "No videos match this filter.") else ListFooter(pager) }
            }
            }
    }
    menu?.let { v -> VideoMenu(v, onDismiss = { menu = null }, onChannel = { nav.openChannel(v.channelUrl, v.channel) }) }
}

// ---- You -----------------------------------------------------------------------------------------

@Composable
fun YouScreen(nav: Nav) {
    val lib = VidsApp.app.library
    val data by lib.data.collectAsState()
    val me by VidsApp.app.account.state.collectAsState()
    // The page takes the colour of your picture.
    val light by animateColorAsState(rememberTint(me.avatar.takeIf { me.signedIn && it.isNotBlank() })?.deep?.let { if (V.dark) it else lerp(it, Color.White, 0.55f) } ?: V.bg, tween(500), label = "you")
    val bg = V.bg
    Column(Modifier.fillMaxSize().drawBehind { drawRect(Brush.verticalGradient(listOf(light, bg), endY = minOf(size.height, 460.dp.toPx()))) }) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().height(56.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { nav.push(Page.Notifications) }) { Icon(Icons.Outlined.Notifications, "Notifications", tint = V.ink) }
            SearchAction(nav)
            IconButton(onClick = { nav.push(Page.Settings) }) { Icon(Icons.Outlined.Settings, "Settings", tint = V.ink) }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            item { AccountHeader(music = false, pill = lerp(light, V.ink, 0.16f), onChannel = me.handle.takeIf { me.signedIn && it.startsWith("@") }?.let { h -> { nav.openChannel("https://www.youtube.com/$h", me.name) } }) }
            item { Chevron("History") { nav.push(Page.Saved("history")) } }
            item {
                val recent = data.videos.filter { !it.video.short }.take(15)
                if (recent.isEmpty()) {
                    Text("Videos you watch show up here.", style = Type.body, color = V.ink2, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
                } else {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(recent, key = { it.video.id }) { w ->
                            Column(Modifier.width(168.dp).press { nav.openVideo(w.video) }) {
                                val p = if (w.video.durationSec > 0) w.positionMs / (w.video.durationSec * 1000f) else null
                                Thumb(w.video, Modifier.fillMaxWidth(), radius = 12.dp, progress = p)
                                Text(w.video.title, style = Type.rowTitle, color = V.ink, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
                                Text(w.video.channel, style = Type.meta, color = V.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                            }
                        }
                    }
                }
            }
            item { Text("Library", style = Type.section, color = V.ink, modifier = Modifier.padding(start = 16.dp, top = 22.dp, bottom = 8.dp)) }
            item { ShelfRow("Watch later", "Private", data.later.firstOrNull()?.image.orEmpty(), data.later.size, Icons.Outlined.WatchLater) { nav.push(Page.Saved("later")) } }
            item { ShelfRow("Liked videos", "Private", data.likedVideos.firstOrNull()?.image.orEmpty(), data.likedVideos.size, Icons.Outlined.ThumbUp) { nav.push(Page.Saved("liked")) } }
            items(data.ytPlaylists, key = { it.url }) { p -> ShelfRow(p.name, p.by.ifBlank { "Playlist" }, p.thumb, p.count.toInt(), null) { nav.push(Page.PlaylistOf(p)) } }
            item { Spacer(Modifier.height(10.dp)); ListRow(Icons.Outlined.Subscriptions, "All subscriptions") { nav.push(Page.Saved("subs")) } }
            item { ListRow(Icons.Outlined.Schedule, "Time watched") { nav.push(Page.Time) } }
            item { Spacer(Modifier.height(24.dp)); DockRoom() }
        }
    }
}

/** A heading that leads to all of it. */
@Composable
private fun Chevron(title: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = Type.section, color = V.ink)
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = V.ink, modifier = Modifier.size(24.dp))
    }
}

/** One of your lists: a large picture with the others behind it, its name and who sees it. [sign] marks YouTube's own lists. */
@Composable
private fun ShelfRow(title: String, line: String, image: String, count: Int, sign: ImageVector?, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().press(to = 0.98f, onClick = onClick).padding(horizontal = 16.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.width(156.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth(0.86f).height(4.dp).clip(RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp)).background(V.ink2.copy(alpha = 0.45f)))
            Spacer(Modifier.height(2.dp))
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)).background(V.chip), contentAlignment = Alignment.Center) {
                if (image.isNotBlank()) AsyncImage(image, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                if (sign != null) {
                    if (image.isBlank()) Icon(sign, null, tint = V.ink2, modifier = Modifier.size(30.dp))
                    else Box(Modifier.size(38.dp).clip(CircleShape).background(Color(0x99000000)), contentAlignment = Alignment.Center) { Icon(sign, null, tint = Color.White, modifier = Modifier.size(21.dp)) }
                }
                if (count >= 0) TimeBadge("$count", Modifier.align(Alignment.BottomEnd).padding(6.dp))
            }
        }
        Column(Modifier.weight(1f).padding(start = 14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = Type.cardTitle.copy(fontSize = 16.sp), color = V.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(line, style = Type.meta, color = V.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** You on the Music side: your songs, playlists and the channel they belong to. */
@Composable
fun MusicYouScreen(model: AppModel, nav: Nav) {
    val app = VidsApp.app
    val data by app.library.data.collectAsState()
    val ctx = LocalContext.current
    val signedIn = app.account.state.collectAsState().value.signedIn
    val channel by app.account.music.state.collectAsState()
    val pager = model.musicLibrary()
    LaunchedEffect(pager) { pager.ensure() }
    var menu by remember { mutableStateOf<Video?>(null) }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(Modifier.fillMaxWidth().statusBarsPadding().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                SearchAction(nav)
                IconButton(onClick = { nav.push(Page.MusicSettings) }) { Icon(Icons.Outlined.Settings, "Music settings", tint = V.ink) }
            }
        }
        item { AccountHeader(music = true) }
        item { SectionHeader("Recently played", if (data.songs.isNotEmpty()) "View all" else null) { nav.push(Page.Played) } }
        item {
            if (data.songs.isEmpty()) Text("Songs you play show up here.", style = Type.body, color = V.ink2, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            else LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(data.songs.take(20), key = { it.id }) { v -> MusicCard(com.keval.music.core.vids.MusicItem.Song(v), 132.dp) { nav.openSong(v) } }
            }
        }
        val lists = pager.items.firstOrNull { it.title == "Playlists" }
        if (lists != null) item(key = "lists") { Box(Modifier.padding(top = 10.dp)) { Shelf(lists, nav) { menu = it } } }
        item { HorizontalDivider(color = V.line, thickness = 0.5.dp, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp)) }
        if (signedIn || data.likedSongs.isNotEmpty()) item { ListRow(Icons.Outlined.ThumbUp, "Liked songs") { nav.push(Page.MusicOf(com.keval.music.core.vids.MusicCatalog.LIKED)) } }
        item { ListRow(Icons.Outlined.History, "History") { nav.push(Page.Played) } }
        item { ListRow(Icons.Outlined.LibraryMusic, "Library") { nav.goTab(12) } }
        item { ListRow(Icons.Outlined.AutoAwesome, "Your month in music") { nav.push(Page.MonthOf) } }
        item { java.time.LocalDate.now().let { d -> if (d.monthValue == 1) d.year - 1 else d.year }.let { y -> ListRow(Icons.Outlined.Star, "Your $y in music") { nav.push(Page.YearOf("$y")) } } }
        item { ListRow(Icons.Outlined.PhoneAndroid, "Songs on this device") { nav.push(Page.OnPhone) } }
        item { ListRow(Icons.Outlined.Podcasts, "Podcasts") { nav.push(Page.Podcasts) } }
        item { ListRow(Icons.Outlined.DirectionsCar, "Drive mode") { nav.drive = true } }
        item { ListRow(Icons.Outlined.GraphicEq, "Equaliser") { nav.push(Page.Sound) } }
        if (signedIn && channel.stopped) item { ValueRow("Songs aren't sent to YouTube Music", SONGS_STOPPED) { nav.push(Page.MusicSettings) } }
        item { ListRow(Icons.Outlined.Settings, "Music settings") { nav.push(Page.MusicSettings) } }
        item { Spacer(Modifier.height(24.dp)); DockRoom() }
    }
    menu?.let { SongMenu(it, nav) { menu = null } }
}

/** Your YouTube account at the top of You: sign in, or who you are and when it last synced. */
@Composable
private fun AccountHeader(music: Boolean, pill: Color? = null, onChannel: (() -> Unit)? = null) {
    val account = VidsApp.app.account
    val st by account.state.collectAsState()
    Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (st.signedIn) Avatar(st.avatar, st.name.ifBlank { "Y" }, if (music) 72.dp else 84.dp)
            else Box(Modifier.size(72.dp).clip(CircleShape).background(V.chip), contentAlignment = Alignment.Center) { VidsMark(46.dp) }
            Column(Modifier.padding(start = 16.dp).weight(1f)) {
                Text(if (st.signedIn) st.name.ifBlank { "Your channel" } else "You", style = Type.header.copy(fontSize = 24.sp, lineHeight = 30.sp), color = V.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    when {
                        !st.signedIn -> if (music) "Sign in to bring your YouTube Music likes, playlists and artists" else "Sign in to bring your YouTube likes, playlists and subscriptions"
                        st.syncing -> "${st.handle.ifBlank { "Signed in" }} · Syncing with YouTube"
                        else -> "${st.handle.ifBlank { "Signed in" }} · Synced ${ago(st.lastSync)}"
                    },
                    style = Type.meta, color = V.ink2, modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!st.signedIn) {
                Box(
                    Modifier.height(36.dp).clip(RoundedCornerShape(50)).background(V.on).clickable { account.requestSignIn() }.padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(if (st.signingIn) "Signing in..." else "Sign in with Google", style = Type.button, color = V.onInk) }
            } else {
                if (onChannel != null) Tonal("View channel", pill, onChannel)
                if (st.ended) Solid("Sign in again") { account.requestSignIn() }
                else (if (st.syncing) "Syncing..." else if (st.error != null) "Try again" else "Sync now").let { word -> if (pill != null) Tonal(word, pill) { account.syncNow() } else OutlinePill(word) { account.syncNow() } }
            }
        }
        AccountProblem(st)
    }
}

/** A filled pill in the page's own colour. */
@Composable
private fun Tonal(text: String, color: Color?, onClick: () -> Unit) {
    Box(Modifier.press(to = 0.95f, onClick = onClick).height(38.dp).clip(RoundedCornerShape(50)).background(color ?: V.chip).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) { Text(text, style = Type.button, color = V.ink) }
}

/** What went wrong with the account, and the details to copy or send. */
@Composable
private fun AccountProblem(st: AccountState, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val e = st.error ?: return
    Column(modifier.padding(top = 8.dp)) {
        Text(e, style = Type.meta, color = V.red)
        if (st.details.isNotBlank()) Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinePill("Copy details") { copyText(ctx, st.details) }
            OutlinePill("Send details") { runCatching { share(ctx, "$APP_NAME details", st.details) }.onFailure { copyText(ctx, st.details) } }
        }
    }
}

@Composable
private fun SectionHeader(title: String, action: String?, onAction: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = Type.header, color = V.ink, modifier = Modifier.weight(1f))
        if (action != null) OutlinePill(action, onAction)
    }
}

@Composable
internal fun ListRow(icon: ImageVector, title: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(52.dp).clickable(onClick = onClick).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = V.ink, modifier = Modifier.size(24.dp))
        Text(title, style = Type.body.copy(fontSize = 15.sp), color = V.ink, modifier = Modifier.padding(start = 22.dp))
    }
}

// ---- Settings ------------------------------------------------------------------------------------

private val QUALITY_MODES = listOf(
    Triple(0, "Auto (recommended)", "Adjusts to your screen and connection"),
    Triple(1, "Higher picture quality", "Uses more data"),
    Triple(2, "Data saver", "Lower picture quality"),
)

/** How much of the sound a song keeps. */
internal val SOUND_MODES = listOf(
    Triple(0, "High", "The best sound YouTube has"),
    Triple(1, "Normal", "Hard to tell apart, uses less data"),
    Triple(2, "Data saver", "Uses the least data"),
)

/** What the microphone listens for. */
val VOICE_LANGUAGES = listOf(
    Triple(0, "This device's language", "What you chose in Android's settings"),
    Triple(1, "English (India)", "Also for Hindi song names said in between"),
    Triple(2, "Hindi", "Writes what you say in Hindi letters"),
)

/** The layouts to choose from, in Settings on every screen. */
val LAYOUTS = listOf(
    Triple(0, "Automatic", "Picks the TV view on a TV, the touch view everywhere else"),
    Triple(1, "Phone and touch screen", "For phones, tablets and rear seat screens"),
    Triple(2, "TV", "For a big screen and a remote"),
)

/** The settings of one side of the app: [music] shows those of the Music side, as YouTube Music has its own. */
@Composable
fun SettingsScreen(nav: Nav, music: Boolean = false) {
    val app = VidsApp.app
    val s = app.settings
    val wifi by s.wifiMode.flow.collectAsState()
    val mobile by s.mobileMode.flow.collectAsState()
    val background by s.background.flow.collectAsState()
    val pip by s.pip.flow.collectAsState()
    val autoplay by s.autoplay.flow.collectAsState()
    val skip by s.skipSec.flow.collectAsState()
    val theme by s.theme.flow.collectAsState()
    val ytHistory by s.ytHistory.flow.collectAsState()
    val songHistory by s.musicHistory.flow.collectAsState()
    val songBackground by s.musicBackground.flow.collectAsState()
    val songAutoplay by s.musicAutoplay.flow.collectAsState()
    val songsOnly by s.songsOnly.flow.collectAsState()
    val songWords by s.songWords.flow.collectAsState()
    val songWifi by s.musicWifi.flow.collectAsState()
    val songMobile by s.musicMobile.flow.collectAsState()
    val logo by s.logo.flow.collectAsState()
    val news by s.updateNews.flow.collectAsState()
    val videosOnly by s.videosOnly.flow.collectAsState()
    val skipSponsors by s.skipSponsors.flow.collectAsState()
    val private by s.private.flow.collectAsState()
    val ghost by s.privateButton.flow.collectAsState()
    val preview by s.preview.flow.collectAsState()
    val previewWifi by s.previewWifi.flow.collectAsState()
    val even by s.videoEven.flow.collectAsState()
    val ambient by s.ambient.flow.collectAsState()
    val mix by s.musicMix.flow.collectAsState()
    val soundOn by s.soundOn.flow.collectAsState()
    val soundShape by s.soundShape.flow.collectAsState()
    val dock by s.musicDock.flow.collectAsState()
    val layout by s.layout.flow.collectAsState()
    val voice by s.voiceLang.flow.collectAsState()
    val speak by s.speak.flow.collectAsState()
    val update by app.updater.state.collectAsState()
    val data by app.library.data.collectAsState()
    var pick by remember { mutableStateOf<String?>(null) }
    val ctx = LocalContext.current
    val version = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull().orEmpty() }

    Column(Modifier.fillMaxSize()) {
        TopBar(if (music) "Music settings" else "Settings", onBack = { nav.pop() })
        val account = app.account
        val st by account.state.collectAsState()
        val sent by account.sent.collectAsState()
        val channel by account.music.state.collectAsState()
        val songsSent by account.music.sent.collectAsState()
        LazyColumn(Modifier.weight(1f)) {
            item { Group("Account") }
            if (st.signedIn) {
                if (st.ended) item { ValueRow("Sign in again", "YouTube ended this sign-in") { account.requestSignIn() } }
                item { ValueRow("Signed in as ${st.name.ifBlank { "your channel" }}", listOf(st.handle, st.email).filter { it.isNotBlank() }.joinToString(" · ")) {} }
                item {
                    ValueRow(
                        "Sync with YouTube",
                        if (st.syncing) "Syncing..." else "${if (music) "Played songs, likes and playlists, both ways" else "History, likes, Watch later, playlists and subscriptions"} · ${if (st.lastSync > 0) "synced ${ago(st.lastSync)}" else "not synced yet"}",
                    ) { account.syncNow() }
                }
                if (music) {
                    if (channel.stopped) item { ValueRow("Songs aren't sent to YouTube Music", SONGS_STOPPED) { pick = "music" } }
                    item { SwitchRow("Add to YouTube Music history", "Songs you play here teach YouTube Music your taste", songHistory) { s.musicHistory.value = it } }
                    if (!channel.stopped) item { ValueRow("Your songs on YouTube Music", Outbox.songs(songsSent)) { pick = "songs" } }
                } else {
                    item { SwitchRow("Add to YouTube history", "What you watch and search for here goes into your YouTube history", ytHistory) { s.ytHistory.value = it } }
                    item { ValueRow("Your videos on YouTube", Outbox.line(sent)) { pick = "sent" } }
                }
                item { ValueRow("Sign out", "Your likes and subscriptions stay in $APP_NAME") { account.signOut() } }
            } else {
                item { ValueRow("Sign in to YouTube", "Sync your history, likes, Watch later, playlists and subscriptions, and comment") { account.requestSignIn() } }
                item {
                    Text(
                        "Pick a Google account that's on this device, or sign in on Google's own page. Your sign-in stays locked on this device and is only ever sent to YouTube.",
                        style = Type.meta.copy(fontSize = 13.sp), color = V.ink2, modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                    )
                }
            }
            if (st.error != null) item { AccountProblem(st, Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp)) }
            if (!music) {
                item { Group("Autoplay") }
                item { SwitchRow("Autoplay next video", "When a video ends, the next one starts after 5 seconds", autoplay) { s.autoplay.value = it } }
                item { Group("Sponsors") }
                item { SwitchRow("Skip sponsor parts", SPONSOR_WORDS, skipSponsors) { s.skipSponsors.value = it } }
            }
            if (!music) {
                item { Group("Home") }
                item { SwitchRow("Only videos on Home", "Songs, and the channels of singers you play in Music, stay on the Music side", videosOnly) { s.videosOnly.value = it; VidsApp.app.homeAgain.value++ } }
            }
            if (!music) {
                item { Group("Privacy") }
                item { SwitchRow("Private mode", PRIVATE_WORDS, private) { s.private.value = it } }
                item { SwitchRow("Show private mode button", "A ghost beside the bell switches it on and off", ghost) { s.privateButton.value = it } }
                item { Group("Previews") }
                item { SwitchRow("Video Play Preview", "A video plays by itself, without sound, when you stop on it. Asks YouTube for more, so it may refuse you sooner", preview) { s.preview.value = it } }
                if (preview) item { SwitchRow("Only on Wi-Fi", "Previews use no mobile data", previewWifi) { s.previewWifi.value = it } }
                item { Group("Watching") }
                item { SwitchRow("Stable volume", "Quiet voices come up and loud parts go down", even) { s.videoEven.value = it; app.player.retune() } }
                item { SwitchRow("Ambient mode", "The video's colours glow softly under it, on a dark page", ambient) { s.ambient.value = it } }
                item { ValueRow("Time watched", "How long you watch, and reminders to take a break") { nav.push(Page.Time) } }
            }
            item { Group("App logo") }
            item { LogoChoice(logo) { s.logo.value = it } }
            if (com.keval.vids.widget.PlayerWidget.canAdd(ctx)) item { ValueRow("Home screen widget", "Cover, pause and next, in the colours of what plays. Tap to add it") { com.keval.vids.widget.PlayerWidget.add(ctx) } }
            item { Group("General") }
            item { ValueRow("Appearance", listOf("Use device theme", "Light theme", "Dark theme")[theme.coerceIn(0, 2)]) { pick = "theme" } }
            item { ValueRow("Screen layout", LAYOUTS[layout.coerceIn(0, 2)].second) { pick = "layout" } }
            if (music) {
                item { Group("Bar at the bottom") }
                item { Column { Spacer(Modifier.height(6.dp)); DockChoice(dock) { s.musicDock.value = it } } }
                item { Group("Voice") }
            }
            if (!music) item { ValueRow("Double-tap to seek", "$skip seconds") { pick = "skip" } }
            item { ValueRow("Voice search language", VOICE_LANGUAGES[voice.coerceIn(0, 2)].second) { pick = "voice" } }
            item { SwitchRow("Spoken replies", "$APP_NAME says what it plays when you ask with its microphone", speak) { s.speak.value = it } }
            if (music) {
                item { Group("Playing") }
                item { SwitchRow("Autoplay similar songs", "When your list ends, songs like it go on", songAutoplay) { s.musicAutoplay.value = it } }
                item { ValueRow("Mix songs together", if (mix == 0) "Off" else "The last $mix seconds fade into the next song") { pick = "mix" } }
                item { ValueRow("Equaliser", if (soundOn) com.keval.music.core.vids.SoundShape.of(soundShape).label else "Off") { nav.push(Page.Sound) } }
                item { SwitchRow("Always open as a song", "Music videos open with their cover. Tap Video on the player to watch them", songsOnly) { s.songsOnly.value = it } }
                item { SwitchRow("Lyrics in the player", "The line being sung shows under the cover", songWords) { s.songWords.value = it } }
                item { SwitchRow("Background play", "Keep the music playing with the screen off or in other apps", songBackground) { s.musicBackground.value = it } }
                item { Group("Sound quality") }
                item { ValueRow("On mobile networks", SOUND_MODES[songMobile.coerceIn(0, 2)].second) { pick = "songMobile" } }
                item { ValueRow("On Wi-Fi", SOUND_MODES[songWifi.coerceIn(0, 2)].second) { pick = "songWifi" } }
                item { Group("History") }
                item { ValueRow("Clear played songs", data.songs.size.let { n -> if (n == 1) "1 song" else "$n songs" }) { pick = "clearSongs" } }
                item { ValueRow("Clear music searches", data.songSearches.size.let { n -> if (n == 1) "1 search" else "$n searches" }) { app.library.clearSearches(song = true) } }
            } else {
                item { SwitchRow("Picture-in-picture", "Keep watching in a small window when you leave the app", pip) { s.pip.value = it } }
                item { Group("Video quality preferences") }
                item { ValueRow("On mobile networks", QUALITY_MODES[mobile.coerceIn(0, 2)].second) { pick = "mobile" } }
                item { ValueRow("On Wi-Fi", QUALITY_MODES[wifi.coerceIn(0, 2)].second) { pick = "wifi" } }
                item { Group("Background play") }
                item { SwitchRow("Background play", "Keep the sound playing with the screen off or in other apps", background) { s.background.value = it } }
                item { Group("Manage all history") }
                item { ValueRow("Clear watch history", "${data.videos.size} videos") { pick = "clearHistory" } }
                item { ValueRow("Clear search history", data.searches.size.let { n -> if (n == 1) "1 search" else "$n searches" }) { app.library.clearSearches() } }
            }
            item { Group("About") }
            item { ValueRow("App update", updateSetting(update, version)) { nav.push(Page.Update) } }
            item { SwitchRow("Tell me about new versions", "A notification, and a message when you open the app", news) { s.updateNews.value = it; com.keval.vids.data.News.plan(app, it) } }
            if (news && !com.keval.vids.data.News.allowed(ctx)) item {
                ValueRow("Notifications are off", "Android doesn't let $APP_NAME show any. Tap to allow them") {
                    runCatching { ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, ctx.packageName)) }
                }
            }
            item {
                Text(
                    "$APP_NAME plays videos from YouTube without ads. It isn't made by YouTube or Google. If you sign in, your sign-in stays on this device and is only sent to YouTube.",
                    style = Type.meta, color = V.ink2, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }
            item { Spacer(Modifier.height(30.dp)); DockRoom() }
        }
    }

    when (pick) {
        "wifi" -> Picker("Video quality on Wi-Fi", QUALITY_MODES, wifi, onDismiss = { pick = null }) { s.wifiMode.value = it }
        "mobile" -> Picker("Video quality on mobile networks", QUALITY_MODES, mobile, onDismiss = { pick = null }) { s.mobileMode.value = it }
        "skip" -> Picker("Double-tap to seek", listOf(5, 10, 15, 20, 30, 60).map { Triple(it, "$it seconds", "") }, skip, onDismiss = { pick = null }) { s.skipSec.value = it }
        "mix" -> Picker("Mix songs together", MIXES, mix, onDismiss = { pick = null }) { s.musicMix.value = it }
        "voice" -> Picker("Voice search language", VOICE_LANGUAGES, voice, onDismiss = { pick = null }) { s.voiceLang.value = it }
        "layout" -> Picker("Screen layout", LAYOUTS, layout, onDismiss = { pick = null }) { s.layout.value = it }
        "theme" -> Picker("Appearance", listOf(Triple(0, "Use device theme", ""), Triple(1, "Light theme", ""), Triple(2, "Dark theme", "")), theme, onDismiss = { pick = null }) { s.theme.value = it }
        "clearHistory" -> ClearHistorySheet(onDismiss = { pick = null })
        "clearSongs" -> ClearSongsSheet { pick = null }
        "songWifi" -> Picker("Sound quality on Wi-Fi", SOUND_MODES, songWifi, onDismiss = { pick = null }) { s.musicWifi.value = it; app.player.soundChanged() }
        "songMobile" -> Picker("Sound quality on mobile networks", SOUND_MODES, songMobile, onDismiss = { pick = null }) { s.musicMobile.value = it; app.player.soundChanged() }
        "sent" -> SentSheet(onDismiss = { pick = null })
        "songs" -> SentSheet(songs = true, onDismiss = { pick = null })
        "music" -> Picker("Songs on YouTube Music", STOPPED_CHOICES, -1, onDismiss = { pick = null }) { if (it == 1) VidsApp.app.account.music.sendAnyway() }
    }
}

/** The logos; the one in the app's corner changes at once, the one on the home screen when you leave. */
@Composable
private fun LogoChoice(now: Int, onPick: (Int) -> Unit) = Column(Modifier.padding(horizontal = 16.dp)) {
    val chosen = com.keval.vids.data.Logo.of(now)
    Row(Modifier.padding(top = 8.dp).widthIn(max = 520.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        com.keval.vids.data.Logo.entries.forEach { l ->
            val on = l == chosen
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) { selected = on }.press { onPick(l.ordinal) }, horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(20.dp)).background(V.chip).border(if (on) 2.dp else 1.dp, if (on) V.ink else V.line, RoundedCornerShape(20.dp)), contentAlignment = Alignment.Center) {
                    androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(l.mark), null, Modifier.fillMaxSize(0.84f))
                }
                Text(l.title, style = Type.meta.copy(fontWeight = Type.button.fontWeight), color = if (on) V.ink else V.ink2, maxLines = 1, modifier = Modifier.padding(top = 7.dp))
            }
        }
    }
    Text("The icon on your home screen changes after you leave the app. If it goes missing there, add it again from your list of apps.", style = Type.meta, color = V.ink2, modifier = Modifier.padding(top = 10.dp))
}

/** Shown only when songs aren't sent any more, because one also turned up among your videos on YouTube. */
internal const val SONGS_STOPPED = "Stopped, because a song also showed in your YouTube video history. Tap to choose"
internal val MIXES = listOf(Triple(0, "Off", "Each song ends before the next begins"), Triple(4, "4 seconds", ""), Triple(8, "8 seconds", "As on the radio"), Triple(12, "12 seconds", "For a party. Songs of one album still play as they were made"))
internal const val SPONSOR_WORDS = "Jumps over paid ads inside videos. The places come from SponsorBlock (sponsor.ajay.app), marked by its users, so not every video has them"
internal const val PRIVATE_WORDS = "Videos you watch and search for aren't kept here or sent to YouTube until you turn this off. Your music goes on as always"
internal val STOPPED_CHOICES = listOf(Triple(1, "Send them anyway", "Songs then also show in the history of the YouTube app"), Triple(0, "Leave it", "Songs you play and like stay in $APP_NAME"))

/** What you watched here lately and whether it's in your YouTube history, looked up there. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SentSheet(songs: Boolean = false, onDismiss: () -> Unit) {
    val account = VidsApp.app.account
    val sent by (if (songs) account.music.sent else account.sent).collectAsState()
    val check = { if (songs) account.music.checkNow() else account.checkNow() }
    LaunchedEffect(Unit) { if (sent.seen.isNotEmpty()) check() }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = V.sheet) {
        LazyColumn(Modifier.padding(bottom = 18.dp)) {
            item {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(if (songs) "Your songs on YouTube Music" else "Your videos on YouTube", style = Type.header, color = V.ink)
                    Text((if (songs) Outbox.songs(sent) else Outbox.line(sent)) + if (sent.checkedAt > 0) " · checked ${ago(sent.checkedAt)}" else "", style = Type.meta, color = V.ink2)
                }
            }
            items(sent.seen.takeLast(20).reversed(), key = { it.key }) { v ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(v.title.ifBlank { if (songs) "Song" else "Video" }, style = Type.body.copy(fontSize = 15.sp), color = V.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(Outbox.word(v, songs), style = Type.meta, color = V.ink2)
                    }
                    if (v.state == Reached.LISTED) Icon(Icons.Rounded.Check, null, tint = V.ink, modifier = Modifier.padding(start = 12.dp).size(20.dp))
                }
            }
            item { SheetRow(Icons.Rounded.Refresh, "Check again") { check() } }
        }
    }
}

/** What gets cleared where: signed in, YouTube keeps its own copy of your history, and clearing that is a choice of its own. */
@Composable
fun ClearHistorySheet(onDismiss: () -> Unit) {
    val account = VidsApp.app.account
    val signedIn = account.state.collectAsState().value.signedIn
    val options = if (!signedIn) listOf(Triple(1, "Clear watch history", "Removes every video from History and where you stopped"), Triple(0, "Cancel", ""))
    else listOf(
        Triple(1, "Clear only in $APP_NAME", "Your YouTube history stays, and won't come back into $APP_NAME"),
        Triple(2, "Clear here and on YouTube", "Clears your whole YouTube watch history on every device. This can't be undone."),
        Triple(0, "Cancel", ""),
    )
    Picker("Clear watch history?", options, -1, onDismiss) { if (it > 0) account.clearHistory(onYouTube = it == 2) }
}

/** Clearing the Music side's list; YouTube Music keeps its own. */
@Composable
fun ClearSongsSheet(onDismiss: () -> Unit) =
    Picker("Clear played songs?", listOf(Triple(1, "Clear in $APP_NAME", "Your history on YouTube Music stays"), Triple(0, "Cancel", "")), -1, onDismiss) { if (it == 1) VidsApp.app.library.clearSongs() }

@Composable
private fun Group(title: String) {
    Text(title, style = Type.rowTitle.copy(fontSize = 15.sp), color = V.ink, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 22.dp, bottom = 4.dp))
}

@Composable
internal fun ValueRow(title: String, value: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(title, style = Type.body.copy(fontSize = 15.sp), color = V.ink)
        if (value.isNotBlank()) Text(value, style = Type.meta.copy(fontSize = 13.sp), color = V.ink2, modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
internal fun SwitchRow(title: String, detail: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!on) }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = Type.body.copy(fontSize = 15.sp), color = V.ink)
            Text(detail, style = Type.meta.copy(fontSize = 13.sp), color = V.ink2, modifier = Modifier.padding(top = 2.dp))
        }
        Switch(checked = on, onCheckedChange = onChange, colors = SwitchDefaults.colors(checkedTrackColor = V.link))
    }
}

@Composable
internal fun Picker(title: String, options: List<Triple<Int, String, String>>, selected: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = V.sheet) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 18.dp)) {
            Text(title, style = Type.rowTitle.copy(fontSize = 16.sp), color = V.ink, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            options.forEach { (value, label, sub) ->
                Row(Modifier.fillMaxWidth().clickable { onPick(value); onDismiss() }.padding(start = 8.dp, end = 16.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (selected >= 0) RadioButton(selected = value == selected, onClick = { onPick(value); onDismiss() }, colors = RadioButtonDefaults.colors(selectedColor = V.ink, unselectedColor = V.ink2))
                    else Spacer(Modifier.width(12.dp))
                    Column(Modifier.padding(start = 4.dp, top = 8.dp, bottom = 8.dp)) {
                        Text(label, style = Type.body.copy(fontSize = 15.sp), color = V.ink)
                        if (sub.isNotBlank()) Text(sub, style = Type.meta, color = V.ink2)
                    }
                }
            }
        }
    }
}
