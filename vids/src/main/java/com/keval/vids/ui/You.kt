package com.keval.vids.ui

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
    val started = data.history.filter { it.positionMs > 5_000 }.associate { it.video.id to it }
    val shown = when (filter) {
        "Today" -> pager.items.filter { it.uploadedAt > now - day }
        "Videos" -> pager.items.filter { !it.live && !it.short }
        "Live" -> pager.items.filter { it.live }
        "Continue watching" -> pager.items.filter { it.id in started }
        else -> pager.items
    }

    Column(Modifier.fillMaxSize()) {
        HomeBar(nav)
        if (data.subs.isEmpty()) {
            EmptyBox("Don't miss new videos", "Subscribe to channels and their newest videos show up here.")
            return@Column
        }
        PullToRefreshBox(isRefreshing = pager.refreshing, onRefresh = { pager.load(refresh = true) }, modifier = Modifier.weight(1f)) {
            LazyColumn(state = list, modifier = Modifier.fillMaxSize()) {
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
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(Modifier.fillMaxWidth().statusBarsPadding().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                SearchAction(nav)
                IconButton(onClick = { nav.push(Page.Settings) }) { Icon(Icons.Outlined.Settings, "Settings", tint = V.ink) }
            }
        }
        item { AccountHeader() }
        item { SectionHeader("History", if (data.history.isNotEmpty()) "View all" else null) { nav.push(Page.Saved("history")) } }
        item {
            val recent = data.history.filter { !it.video.short }.take(15)
            if (recent.isEmpty()) {
                Text("Videos you watch show up here.", style = Type.body, color = V.ink2, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            } else {
                LazyRow(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(recent, key = { it.video.id }) { w ->
                        Column(Modifier.width(160.dp).clickable { nav.openVideo(w.video) }) {
                            val p = if (w.video.durationSec > 0) w.positionMs / (w.video.durationSec * 1000f) else null
                            Thumb(w.video, Modifier.fillMaxWidth(), radius = 8.dp, progress = p)
                            Text(w.video.title, style = Type.rowTitle, color = V.ink, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
                            Text(w.video.channel, style = Type.meta, color = V.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                        }
                    }
                }
            }
        }
        item { SectionHeader("Playlists", null) {} }
        item {
            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                item { PlaylistCard("Watch later", data.later, Icons.Outlined.WatchLater) { nav.push(Page.Saved("later")) } }
                item { PlaylistCard("Liked videos", data.liked, Icons.Outlined.ThumbUp) { nav.push(Page.Saved("liked")) } }
                items(data.ytPlaylists, key = { it.url }) { p -> YtPlaylistCard(p) { nav.push(Page.PlaylistOf(p)) } }
            }
        }
        item { HorizontalDivider(color = V.line, thickness = 0.5.dp, modifier = Modifier.padding(top = 18.dp, bottom = 6.dp)) }
        item { ListRow(Icons.Outlined.History, "History") { nav.push(Page.Saved("history")) } }
        item { ListRow(Icons.Outlined.Subscriptions, "All subscriptions") { nav.push(Page.Saved("subs")) } }
        item { ListRow(Icons.Outlined.Settings, "Settings") { nav.push(Page.Settings) } }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

/** Your YouTube account at the top of You: sign in, or who you are and when it last synced. */
@Composable
private fun AccountHeader() {
    val account = VidsApp.app.account
    val st by account.state.collectAsState()
    Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (st.signedIn) Avatar(st.avatar, st.name.ifBlank { "Y" }, 72.dp)
            else Box(Modifier.size(72.dp).clip(CircleShape).background(V.chip), contentAlignment = Alignment.Center) { VidsMark(46.dp) }
            Column(Modifier.padding(start = 16.dp).weight(1f)) {
                Text(if (st.signedIn) st.name.ifBlank { "Your channel" } else "You", style = Type.header.copy(fontSize = 24.sp, lineHeight = 30.sp), color = V.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    when {
                        !st.signedIn -> "Sign in to bring your YouTube likes, playlists and subscriptions"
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
                if (st.ended) Solid("Sign in again") { account.requestSignIn() }
                else OutlinePill(if (st.syncing) "Syncing..." else if (st.error != null) "Try again" else "Sync now") { account.syncNow() }
            }
        }
        AccountProblem(st)
    }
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
private fun YtPlaylistCard(p: com.keval.music.core.vids.PlaylistItem, onClick: () -> Unit) {
    Column(Modifier.width(160.dp).clickable(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(V.chip), contentAlignment = Alignment.Center) {
            if (p.thumb.isNotBlank()) AsyncImage(p.thumb, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else Icon(Icons.AutoMirrored.Outlined.PlaylistPlay, null, tint = V.ink2, modifier = Modifier.size(32.dp))
            Row(
                Modifier.align(Alignment.BottomEnd).padding(6.dp).clip(RoundedCornerShape(4.dp)).background(androidx.compose.ui.graphics.Color(0xCC000000)).padding(horizontal = 4.dp, vertical = 1.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.AutoMirrored.Outlined.PlaylistPlay, null, tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.size(14.dp))
                if (p.count >= 0) Text(" ${p.count}", color = androidx.compose.ui.graphics.Color.White, style = Type.badge)
            }
        }
        Text(p.name, style = Type.rowTitle, color = V.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
            if (p.by == "Private") Icon(Icons.Outlined.Lock, null, tint = V.ink2, modifier = Modifier.size(12.dp).padding(end = 2.dp))
            Text(listOf(p.by, "Playlist").filter { it.isNotBlank() }.joinToString(" · "), style = Type.meta, color = V.ink2)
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
private fun PlaylistCard(title: String, videos: List<Video>, icon: ImageVector, onClick: () -> Unit) {
    Column(Modifier.width(160.dp).clickable(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(V.chip), contentAlignment = Alignment.Center) {
            val first = videos.firstOrNull()
            if (first != null) AsyncImage(first.image, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else Icon(icon, null, tint = V.ink2, modifier = Modifier.size(32.dp))
            Row(
                Modifier.align(Alignment.BottomEnd).padding(6.dp).clip(RoundedCornerShape(4.dp)).background(androidx.compose.ui.graphics.Color(0xCC000000)).padding(horizontal = 4.dp, vertical = 1.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.AutoMirrored.Outlined.PlaylistPlay, null, tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.size(14.dp))
                Text(" ${videos.size}", color = androidx.compose.ui.graphics.Color.White, style = Type.badge)
            }
        }
        Text(title, style = Type.rowTitle, color = V.ink, modifier = Modifier.padding(top = 8.dp))
        Text("Private · Playlist", style = Type.meta, color = V.ink2, modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
private fun ListRow(icon: ImageVector, title: String, onClick: () -> Unit) {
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

@Composable
fun SettingsScreen(nav: Nav) {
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
    val layout by s.layout.flow.collectAsState()
    val voice by s.voiceLang.flow.collectAsState()
    val update by app.updater.state.collectAsState()
    val data by app.library.data.collectAsState()
    var pick by remember { mutableStateOf<String?>(null) }
    val ctx = LocalContext.current
    val inCar = LocalInCar.current
    var carVideo by remember { mutableStateOf(com.keval.vids.CarActivity.isOffered(ctx)) }
    val version = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull().orEmpty() }

    Column(Modifier.fillMaxSize()) {
        TopBar("Settings", onBack = { nav.pop() })
        val account = app.account
        val st by account.state.collectAsState()
        val sent by account.sent.collectAsState()
        LazyColumn(Modifier.weight(1f)) {
            item { Group("Account") }
            if (st.signedIn) {
                if (st.ended) item { ValueRow("Sign in again", "YouTube ended this sign-in") { account.requestSignIn() } }
                item { ValueRow("Signed in as ${st.name.ifBlank { "your channel" }}", listOf(st.handle, st.email).filter { it.isNotBlank() }.joinToString(" · ")) {} }
                item {
                    ValueRow(
                        "Sync with YouTube",
                        if (st.syncing) "Syncing..." else "History, likes, Watch later, playlists and subscriptions · ${if (st.lastSync > 0) "synced ${ago(st.lastSync)}" else "not synced yet"}",
                    ) { account.syncNow() }
                }
                item { SwitchRow("Add to YouTube history", "What you watch and search for here goes into your YouTube history", ytHistory) { s.ytHistory.value = it } }
                item { ValueRow("Your videos on YouTube", Outbox.line(sent)) { pick = "sent" } }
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
            item { Group("General") }
            item { ValueRow("Appearance", listOf("Use device theme", "Light theme", "Dark theme")[theme.coerceIn(0, 2)]) { pick = "theme" } }
            item { ValueRow("Screen layout", LAYOUTS[layout.coerceIn(0, 2)].second) { pick = "layout" } }
            item { ValueRow("Double-tap to seek", "$skip seconds") { pick = "skip" } }
            item { ValueRow("Voice search language", VOICE_LANGUAGES[voice.coerceIn(0, 2)].second) { pick = "voice" } }
            item { SwitchRow("Picture-in-picture", "Keep watching in a small window when you leave the app", pip) { s.pip.value = it } }
            item { Group("Autoplay") }
            item { SwitchRow("Autoplay next video", "When a video ends, play the next one", autoplay) { s.autoplay.value = it } }
            item { Group("Video quality preferences") }
            item { ValueRow("On mobile networks", QUALITY_MODES[mobile.coerceIn(0, 2)].second) { pick = "mobile" } }
            item { ValueRow("On Wi-Fi", QUALITY_MODES[wifi.coerceIn(0, 2)].second) { pick = "wifi" } }
            item { Group("Background play") }
            item { SwitchRow("Background play", "Keep the sound playing with the screen off or in other apps", background) { s.background.value = it } }
            if (!inCar) {
                item { Group("Android Auto") }
                item {
                    SwitchRow(
                        "Video on the car's screen when parked",
                        if (com.keval.vids.CarActivity.possible) "Lets Android Auto open $APP_NAME with its picture while the car is parked. While driving it plays sound only. Turn it off if $APP_NAME goes missing from the car's music apps."
                        else "Android Auto can do this from Android 15 on. This device has Android ${android.os.Build.VERSION.RELEASE}, so the car plays the sound.",
                        carVideo && com.keval.vids.CarActivity.possible,
                    ) { on -> if (com.keval.vids.CarActivity.possible) { com.keval.vids.CarActivity.offer(ctx, on); carVideo = on } }
                }
            }
            item { Group("Manage all history") }
            item { ValueRow("Clear watch history", "${data.history.size} videos") { pick = "clearHistory" } }
            item { ValueRow("Clear search history", "${data.searches.size} searches") { app.library.clearSearches() } }
            item { Group("About") }
            if (!inCar) item { ValueRow("App update", updateSetting(update, version)) { nav.push(Page.Update) } }
            item {
                Text(
                    "$APP_NAME plays videos from YouTube without ads. It isn't made by YouTube or Google. If you sign in, your sign-in stays on this device and is only sent to YouTube.",
                    style = Type.meta, color = V.ink2, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }
            item { Spacer(Modifier.height(30.dp)) }
        }
    }

    when (pick) {
        "wifi" -> Picker("Video quality on Wi-Fi", QUALITY_MODES, wifi, onDismiss = { pick = null }) { s.wifiMode.value = it }
        "mobile" -> Picker("Video quality on mobile networks", QUALITY_MODES, mobile, onDismiss = { pick = null }) { s.mobileMode.value = it }
        "skip" -> Picker("Double-tap to seek", listOf(5, 10, 15, 20, 30, 60).map { Triple(it, "$it seconds", "") }, skip, onDismiss = { pick = null }) { s.skipSec.value = it }
        "voice" -> Picker("Voice search language", VOICE_LANGUAGES, voice, onDismiss = { pick = null }) { s.voiceLang.value = it }
        "layout" -> Picker("Screen layout", LAYOUTS, layout, onDismiss = { pick = null }) { s.layout.value = it }
        "theme" -> Picker("Appearance", listOf(Triple(0, "Use device theme", ""), Triple(1, "Light theme", ""), Triple(2, "Dark theme", "")), theme, onDismiss = { pick = null }) { s.theme.value = it }
        "clearHistory" -> ClearHistorySheet(onDismiss = { pick = null })
        "sent" -> SentSheet(onDismiss = { pick = null })
    }
}

/** What you watched here lately and whether it's in your YouTube history, looked up there. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SentSheet(onDismiss: () -> Unit) {
    val account = VidsApp.app.account
    val sent by account.sent.collectAsState()
    LaunchedEffect(Unit) { if (sent.seen.isNotEmpty()) account.checkNow() }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = V.sheet) {
        LazyColumn(Modifier.padding(bottom = 18.dp)) {
            item {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Your videos on YouTube", style = Type.header, color = V.ink)
                    Text(Outbox.line(sent) + if (sent.checkedAt > 0) " · checked ${ago(sent.checkedAt)}" else "", style = Type.meta, color = V.ink2)
                }
            }
            items(sent.seen.takeLast(20).reversed(), key = { it.key }) { v ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(v.title.ifBlank { "Video" }, style = Type.body.copy(fontSize = 15.sp), color = V.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(Outbox.word(v), style = Type.meta, color = V.ink2)
                    }
                    if (v.state == Reached.LISTED) Icon(Icons.Rounded.Check, null, tint = V.ink, modifier = Modifier.padding(start = 12.dp).size(20.dp))
                }
            }
            item { SheetRow(Icons.Rounded.Refresh, "Check again") { account.checkNow() } }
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

@Composable
private fun Group(title: String) {
    Text(title, style = Type.rowTitle.copy(fontSize = 15.sp), color = V.ink, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 22.dp, bottom = 4.dp))
}

@Composable
private fun ValueRow(title: String, value: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(title, style = Type.body.copy(fontSize = 15.sp), color = V.ink)
        if (value.isNotBlank()) Text(value, style = Type.meta.copy(fontSize = 13.sp), color = V.ink2, modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
private fun SwitchRow(title: String, detail: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!on) }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = Type.body.copy(fontSize = 15.sp), color = V.ink)
            Text(detail, style = Type.meta.copy(fontSize = 13.sp), color = V.ink2, modifier = Modifier.padding(top = 2.dp))
        }
        Switch(checked = on, onCheckedChange = onChange, colors = SwitchDefaults.colors(checkedTrackColor = V.link))
    }
}

@Composable
private fun Picker(title: String, options: List<Triple<Int, String, String>>, selected: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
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
