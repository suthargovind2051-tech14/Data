package com.keval.vids.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NorthWest
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.keval.music.core.YouTubeLinks
import com.keval.music.core.vids.Hit
import com.keval.music.core.vids.MusicFilter
import com.keval.music.core.vids.MusicItem
import com.keval.music.core.vids.SearchFilter
import com.keval.music.core.vids.Video
import com.keval.vids.VidsApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
fun SearchScreen(model: AppModel, nav: Nav, host: Host) {
    val app = VidsApp.app
    val lib = app.library
    val data by lib.data.collectAsState()
    var text by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf<String?>(null) }
    var editing by rememberSaveable { mutableStateOf(true) }
    var filter by rememberSaveable { mutableStateOf(SearchFilter.ALL) }
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = LocalPageScope.current
    var menu by remember { mutableStateOf<Video?>(null) }

    // On the Music side the same page looks for songs, albums, artists and playlists.
    val music = nav.music
    var kind by rememberSaveable { mutableStateOf(MusicFilter.ALL) }
    val found = query?.takeIf { music }?.let { q -> keep("m$q/$kind") { Pager(scope, { it: MusicItem -> it.key }) { app.songs.search(q, kind) }.also { it.load() } } }
    val pager = query?.takeIf { !music }?.let { q -> keep("$q/$filter") { Pager(scope, ::hitKey) { app.feeds.search(q, filter) }.also { it.load() } } }
    val list = rememberLazyListState()
    val wide = wideScreen
    if (pager != null) LoadMore(list, pager)
    if (found != null) LoadMore(list, found)

    LaunchedEffect(Unit) { if (query == null && nav.asked == null) runCatching { focus.requestFocus() } }
    LaunchedEffect(text, editing) {
        if (!editing) return@LaunchedEffect
        delay(150)
        suggestions = withContext(Dispatchers.IO) { 
            if (music) (if (text.isBlank()) emptyList() else runCatching { app.songs.catalog.suggestions(text) }.getOrDefault(emptyList()))
            else app.account.searchSuggestions(text) ?: if (text.isBlank()) emptyList() else app.catalog.suggestions(text)
        }
    }

    fun submit(raw: String) {
        val q = raw.trim()
        if (q.isEmpty()) return
        val id = YouTubeLinks.videoId(q)
        if (id != null && (q.contains("youtu") || q.length == 11)) {
            nav.openVideo(Video(id, ""))
            return
        }
        text = q
        query = q
        editing = false
        lib.addSearch(q, music)
        keyboard?.hide()
    }

    LaunchedEffect(nav.asked) { nav.asked?.let { nav.asked = null; submit(it) } }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().height(56.dp).padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.pop() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = V.ink) }
            Row(
                Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(50)).background(V.chip).padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) {
                    if (text.isEmpty()) Text(if (music) "Search songs, albums, artists" else "Search $APP_NAME", maxLines = 1, overflow = TextOverflow.Ellipsis, style = Type.body.copy(fontSize = 16.sp), color = V.ink2)
                    BasicTextField(
                        value = text,
                        onValueChange = { text = it; editing = true },
                        singleLine = true,
                        textStyle = Type.body.copy(color = V.ink, fontSize = 16.sp),
                        cursorBrush = SolidColor(V.ink),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { submit(text) }),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus).onFocusChanged { if (it.isFocused) editing = true },
                    )
                }
                if (text.isNotEmpty()) IconButton(onClick = { text = ""; editing = true; runCatching { focus.requestFocus() } }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Rounded.Close, "Clear", tint = V.ink, modifier = Modifier.size(20.dp))
                }
            }
            Box(
                Modifier.padding(start = 8.dp).size(40.dp).clip(CircleShape).background(V.chip).clickable { host.voiceSearch { said -> submit(said) } },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Mic, "Search with your voice", tint = V.ink, modifier = Modifier.size(22.dp)) }
        }

        if (editing || query == null) {
            val history = (if (music) data.songSearches else data.searches).filter { text.isBlank() || it.contains(text, ignoreCase = true) }.distinct().take(if (text.isBlank()) 15 else 3)
            LazyColumn(Modifier.weight(1f)) {
                items(history, key = { "h$it" }) { h -> SuggestionRow(h, past = true, onClick = { submit(h) }, onFill = { text = h }, onRemove = { lib.removeSearch(h, music) }) }
                items(suggestions.filter { s -> history.none { it.equals(s, true) } }.distinct(), key = { "s$it" }) { s ->
                    SuggestionRow(s, past = false, onClick = { submit(s) }, onFill = { text = "$s " })
                }
                item(key = "end") { DockRoom() }
            }
        } else if (found != null) {
            ChipRow(MusicFilter.entries.map { it.label }, kind.label, onSelect = { l -> kind = MusicFilter.entries.first { it.label == l } }, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))
            MusicResults(found, list, nav, Modifier.weight(1f), meant = if (found.loaded && kind == MusicFilter.ALL) app.songs.meant[query.orEmpty()].orEmpty() else "") { submit(app.songs.meant[query.orEmpty()].orEmpty()) }
        } else if (pager != null) {
            ChipRow(SearchFilter.entries.map { it.label }, filter.label, onSelect = { l -> filter = SearchFilter.entries.first { it.label == l } }, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))
            LazyColumn(state = list, modifier = Modifier.weight(1f)) {
                if (pager.note.isNotBlank()) item(key = "note") { NoteBar(pager.note, Modifier.padding(bottom = 8.dp)) { pager.load(refresh = true) } }
                items(pager.items, key = { hitKey(it) }) { h ->
                    when (h) {
                        is Hit.V -> if (wide) VideoRow(h.video, onClick = { nav.openVideo(h.video) }, onMore = { menu = h.video }, thumb = 240.dp) else VideoCard(h.video, onClick = { nav.openVideo(h.video) }, onChannel = { nav.openChannel(h.video.channelUrl, h.video.channel) }, onMore = { menu = h.video })
                        is Hit.C -> ChannelRow(h.channel, data.subs.any { it.url == h.channel.url }, onClick = { nav.openChannel(h.channel.url, h.channel.name) }, onSub = { lib.toggleSub(h.channel) })
                        is Hit.P -> PlaylistRow(h.playlist) { nav.openList(h.playlist) }
                        is Hit.S -> ShortsShelf(h.shorts) { s -> nav.openShort(model, s, h.shorts) }
                    }
                }
                item {
                    if (pager.loaded && pager.items.isEmpty()) EmptyBox("No results found", "Try different keywords or remove search filters.") else ListFooter(pager)
                }
            }
        }
    }
    menu?.let { v -> VideoMenu(v, onDismiss = { menu = null }, onChannel = { nav.openChannel(v.channelUrl, v.channel) }) }
}

@Composable
private fun SuggestionRow(text: String, past: Boolean, onClick: () -> Unit, onFill: () -> Unit, onRemove: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().height(52.dp).clickable(onClick = onClick).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (past) Icons.Outlined.History else Icons.Outlined.Search, null, tint = V.ink, modifier = Modifier.size(22.dp))
        Text(text, style = Type.body.copy(fontSize = 16.sp), color = V.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 18.dp))
        if (onRemove != null) IconButton(onClick = onRemove) { Icon(Icons.Rounded.Close, "Remove", tint = V.ink2, modifier = Modifier.size(18.dp)) }
        IconButton(onClick = onFill) { Icon(Icons.Rounded.NorthWest, "Fill in", tint = V.ink, modifier = Modifier.size(20.dp)) }
    }
}
