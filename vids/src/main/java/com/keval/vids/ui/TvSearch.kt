package com.keval.vids.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SpaceBar
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.keval.music.core.YouTubeLinks
import com.keval.music.core.vids.Hit
import com.keval.music.core.vids.MusicFilter
import com.keval.music.core.vids.MusicItem
import com.keval.music.core.vids.Video
import com.keval.vids.VidsApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val LETTERS = ("abcdefghijklmnopqrstuvwxyz" + "0123456789").chunked(9)
private val KEY = 40.dp
private val GAP = 6.dp

/**
 * Search with a remote: the app's own keyboard (many boxes only have a phone keyboard, which a
 * remote can't use), suggestions beside it, and results below that fill in as you type.
 */
@Composable
fun TvSearch(model: AppModel, nav: Nav, host: Host) {
    val app = VidsApp.app
    val lib = app.library
    val data by lib.data.collectAsState()
    var text by keep("text") { mutableStateOf("") }
    var query by keep("query") { mutableStateOf("") }
    var pager by keep("pager") { mutableStateOf<Pager<Hit>?>(null) }
    // On the Music side it looks for songs, albums, artists and playlists.
    val music = nav.music
    var found by keep("found") { mutableStateOf<Pager<MusicItem>?>(null) }
    var suggestions by keep("suggestions") { mutableStateOf<List<String>>(emptyList()) }
    /** The device's own keyboard, for other alphabets. */
    var typing by remember { mutableStateOf(false) }
    val first = remember { FocusRequester() }
    TvFocus(first)

    fun look(q: String) {
        if (q == query) return
        query = q
        found = if (q.isBlank() || !music) null else Pager(model.scope, { i: MusicItem -> i.key }) { app.songs.search(q, MusicFilter.ALL) }.also { it.load() }
        pager = if (q.isBlank() || music) null else Pager(model.scope, ::hitKey) { app.feeds.search(q) }.also { it.load() }
    }
    fun submit(raw: String) {
        val q = raw.trim()
        if (q.isEmpty()) return
        YouTubeLinks.videoId(q)?.takeIf { q.contains("youtu") }?.let { nav.openVideo(Video(it, "")); return }
        text = q
        lib.addSearch(q, music)
        look(q)
    }
    LaunchedEffect(nav.asked) { nav.asked?.let { nav.asked = null; submit(it) } }
    LaunchedEffect(text) {
        delay(200)
        suggestions = withContext(Dispatchers.IO) { runCatching {
            if (music) (if (text.isBlank()) emptyList() else app.songs.catalog.suggestions(text))
            else app.account.searchSuggestions(text) ?: if (text.isBlank()) emptyList() else app.catalog.suggestions(text)
        }.getOrDefault(emptyList()) }
        // Results come by themselves once you stop typing; half a word isn't searched for as you.
        delay(1_300)
        if (text.trim().length >= 3 || text.isBlank()) look(text.trim())
    }

    Box(Modifier.fillMaxSize().onPreviewKeyEvent { e ->
        // A real keyboard, or the letters on some remotes.
        if (typing || e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        val c = e.utf16CodePoint.takeIf { it > 0 }?.toChar()
        when {
            e.key == Key.Backspace -> { text = text.dropLast(1); true }
            c != null && (c.isLetterOrDigit() || c == ' ') -> { text += c; true }
            else -> false
        }
    }) {
        val hits = pager
        val videos = hits?.items.orEmpty().filter { it is Hit.V || it is Hit.P }
        val shorts = hits?.items.orEmpty().flatMap { (it as? Hit.S)?.shorts.orEmpty() }.distinctBy { it.id }
        val channels = hits?.items.orEmpty().mapNotNull { (it as? Hit.C)?.channel }
        TvHitGrid(
            videos, nav, onOpen = { v -> if (query.isNotBlank()) lib.addSearch(query); nav.openVideo(v) },
            header = {
                Column(Modifier.padding(top = TV_TOP)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                        Column(Modifier.width(KEY * 9 + GAP * 8), verticalArrangement = Arrangement.spacedBy(GAP)) {
                            QueryBox(text, typing, onText = { text = it }, onDone = { typing = false; submit(text) })
                            LETTERS.forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(GAP)) { row.forEach { c -> SearchKey(c.toString(), fr = if (c == 'a') first else null) { text += c } } } }
                            Row(horizontalArrangement = Arrangement.spacedBy(GAP)) {
                                SearchKey("Space", Icons.Outlined.SpaceBar, KEY * 3 + GAP * 2) { if (text.isNotEmpty()) text += " " }
                                SearchKey("Delete", Icons.AutoMirrored.Outlined.Backspace, KEY * 2 + GAP) { text = text.dropLast(1) }
                                SearchKey("Voice", Icons.Rounded.Mic, KEY * 2 + GAP) { host.voiceSearch { submit(it) } }
                                SearchKey("Device keyboard", Icons.Outlined.Keyboard, KEY * 2 + GAP) { typing = true }
                            }
                        }
                        val past = if (music) data.songSearches else data.searches
                        val recent = past.filter { text.isBlank() || it.contains(text, ignoreCase = true) }
                        val list = (if (text.isBlank()) recent.take(6) + suggestions else suggestions + recent).distinct().take(6)
                        Column(Modifier.weight(1f)) {
                            Text(if (text.isBlank() && list.isNotEmpty()) "Recent searches" else if (list.isNotEmpty()) "Suggestions" else if (music) "Type or use your voice to find songs, albums and artists." else "Type or use your voice to find videos and channels.", color = TvColors.ink2, fontSize = 15.sp, modifier = Modifier.padding(start = 14.dp, top = 12.dp, bottom = 8.dp))
                            list.forEach { s -> SuggestionRow(s, s in past) { submit(s) } }
                        }
                    }
                    found?.let { TvMusicFound(it, query, nav) }
                    if (channels.isNotEmpty()) {
                        Text("Channels", color = TvColors.ink, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 26.dp))
                        Box(Modifier.offset(x = -TV_START)) { TvRow(channels, { it.url }, gap = 14.dp) { _, c -> TvChannelCard(c, spot = "channel/${c.url}") { nav.openChannel(c.url, c.name) } } }
                    }
                    if (shorts.isNotEmpty()) {
                        Text("Shorts", color = TvColors.ink, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 26.dp))
                        Box(Modifier.offset(x = -TV_START)) { TvRow(shorts, { it.id }, gap = 16.dp) { _, s -> TvShortCard(s, "short/${s.id}") { nav.openShort(model, s, shorts) } } }
                    }
                    if (hits != null && hits.note.isNotBlank()) Text(hits.note, color = TvColors.ink2, fontSize = 15.sp, modifier = Modifier.padding(top = 22.dp))
                    if (videos.isNotEmpty()) Text("Videos", color = TvColors.ink, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = if (channels.isEmpty()) 26.dp else 8.dp))
                }
            },
            footer = hits?.let { p -> {
                when {
                    p.loaded && p.items.isEmpty() -> Text("No results for \"$query\". Try other words.", color = TvColors.ink2, fontSize = 17.sp, modifier = Modifier.padding(top = 20.dp))
                    p.error != null && p.items.isEmpty() -> Row(Modifier.padding(top = 20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                        TvButton("Try again") { p.load() }
                        Text(p.error ?: "", color = TvColors.ink2, fontSize = 17.sp)
                    }
                    else -> TvFooter(p)
                }
            } },
            more = { pager?.more() },
        )
    }
}

@Composable
private fun QueryBox(text: String, typing: Boolean, onText: (String) -> Unit, onDone: () -> Unit) {
    val field = remember { FocusRequester() }
    FocusOnce(field, key = typing, enabled = typing)
    Row(
        Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(14.dp)).background(TvColors.card)
            .then(if (typing) Modifier.border(2.dp, TvColors.on, RoundedCornerShape(14.dp)) else Modifier).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Search, null, tint = TvColors.ink2, modifier = Modifier.size(24.dp))
        Box(Modifier.weight(1f).padding(start = 12.dp), contentAlignment = Alignment.CenterStart) {
            if (typing) BasicTextField(
                text, onText, singleLine = true, textStyle = Type.body.copy(color = TvColors.ink, fontSize = 20.sp), cursorBrush = SolidColor(TvColors.strong),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { onDone() }),
                modifier = Modifier.fillMaxWidth().focusRequester(field),
            ) else Text(if (text.length > 30) "..." + text.takeLast(28) else text.ifEmpty { "Search" }, color = if (text.isEmpty()) TvColors.ink2 else TvColors.ink, fontSize = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun SearchKey(label: String, icon: ImageVector? = null, width: Dp = KEY, fr: FocusRequester? = null, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val ink = if (focused) TvColors.onInk else TvColors.ink
    Box(
        Modifier.width(width).height(38.dp).clip(RoundedCornerShape(10.dp)).background(if (focused) TvColors.on else TvColors.card)
            .then(if (fr != null) Modifier.focusRequester(fr) else Modifier)
            .tvSpot("key/$label").onFocusChanged { focused = it.isFocused }
            .semantics { contentDescription = label }.tvClick(onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) Icon(icon, null, tint = ink, modifier = Modifier.size(22.dp)) else Text(label, color = ink, fontSize = 19.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun SuggestionRow(text: String, recent: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().height(39.dp).clip(RoundedCornerShape(10.dp)).background(if (focused) TvColors.on else Color.Transparent)
            .onFocusChanged { focused = it.isFocused }.tvClick(onClick).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (recent) Icons.Outlined.History else Icons.Outlined.Search, null, tint = if (focused) TvColors.onInk else TvColors.ink2, modifier = Modifier.size(20.dp))
        Text(text, color = if (focused) TvColors.onInk else TvColors.ink, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 14.dp))
    }
}
