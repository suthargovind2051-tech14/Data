package com.keval.vids.ui

import com.keval.vids.data.Feeds
import com.keval.music.core.vids.Hit
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.keval.music.core.vids.Video
import com.keval.music.core.vids.VidsText
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.foundation.clickable
import com.keval.vids.VidsApp

@Composable
fun HomeScreen(model: AppModel, nav: Nav) {
    val chip = model.homeChip
    val pager = model.home(chip)
    val state = model.homeLists.getOrPut(chip) { LazyListState() }
    LaunchedEffect(pager) { pager.ensure() }
    val columns = cardColumns
    LaunchedEffect(Unit) { model.shorts.ensure() }
    val again = remember { nav.again }
    LaunchedEffect(nav.again) { if (nav.again != again) { if (state.firstVisibleItemIndex > 8) state.scrollToItem(8); state.animateScrollToItem(0) } }
    LoadMore(state, pager)
    val data by VidsApp.app.library.data.collectAsState()
    val progressOf = remember(data.videos) {
        data.videos.associate { it.video.id to (if (it.video.durationSec > 0) it.positionMs / (it.video.durationSec * 1000f) else 0f) }
    }
    var menu by remember { mutableStateOf<Video?>(null) }
    val going = remember(data.videos) {
        data.videos.filter { !it.video.short && !it.video.live && (progressOf[it.video.id] ?: 0f) in 0.03f..0.94f }.take(8).map { it.video }
    }
    PicturesAhead(state, remember(pager.items) { pager.items.map { (it as? Hit.V)?.video?.image.orEmpty() } })

    HeadedList(model, nav, pager.refreshing, { pager.load(refresh = true) }) { top ->
            WithSilent(state, nav, remember(pager.items) { pager.items.mapNotNull { (it as? Hit.V)?.video } }) {
            LazyColumn(state = state, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(top = top)) {
                if (pager.note.isNotBlank()) item(key = "note") { NoteBar(pager.note, Modifier.padding(bottom = 6.dp)) { pager.load(refresh = true) } }
                // What you didn't finish comes after the first videos.
                val later = if (columns > 1) 1 else 2
                // YouTube's own list has its Shorts in place; a list made here gets a row after the first videos.
                val ownShorts = pager.items.any { it is Hit.S }
                hitGrid(pager.items, columns, after = { i ->
                    if (i == 0 && chip == "All" && !ownShorts && model.shorts.items.isNotEmpty()) {
                        ShortsShelf(model.shorts.items.take(12)) { s -> model.shortsStart = s.id; nav.goTab(1) }
                    }
                    if (i == later && chip == Feeds.ALL && going.isNotEmpty()) GoingOn(going, progressOf) { nav.openVideo(it) }
                }) { h ->
                    when (h) {
                        is Hit.V -> h.video.let { v ->
                            VideoCard(
                                v,
                                onClick = { nav.openVideo(v) },
                                onChannel = { nav.openChannel(v.channelUrl, v.channel) },
                                onMore = { menu = v },
                                progress = progressOf[v.id],
                            )
                        }
                        is Hit.P -> ListCard(h.playlist) { nav.openList(h.playlist) }
                        is Hit.S -> ShortsShelf(h.shorts) { s -> nav.openShort(model, s, h.shorts) }
                        is Hit.C -> Unit
                    }
                }
                item { ListFooter(pager) }
            }
            }
    }
    menu?.let { v -> VideoMenu(v, onDismiss = { menu = null }, onChannel = { nav.openChannel(v.channelUrl, v.channel) }) }
}

/** A list that scrolls under the [VideoHeader], and loads again when pulled. */
@Composable
fun HeadedList(model: AppModel, nav: Nav, refreshing: Boolean, onRefresh: () -> Unit, list: @Composable (top: androidx.compose.ui.unit.Dp) -> Unit) {
    val top = videoHeader
    val pull = rememberPullToRefreshState()
    Box(Modifier.fillMaxSize()) {
        PullToRefreshBox(
            isRefreshing = refreshing, onRefresh = onRefresh, state = pull, modifier = Modifier.fillMaxSize(),
            indicator = { PullToRefreshDefaults.Indicator(pull, refreshing, Modifier.align(Alignment.TopCenter).padding(top = top)) },
        ) { list(top) }
        VideoHeader(model, nav)
    }
}

/** What you started and didn't finish. */
@Composable
private fun GoingOn(videos: List<Video>, progress: Map<String, Float>, onOpen: (Video) -> Unit) {
    Column(Modifier.padding(bottom = 26.dp)) {
        Text("Continue watching", style = Type.section, color = V.ink, modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(videos, key = { it.id }) { v ->
                Column(Modifier.width(if (wideScreen) 260.dp else 236.dp).press { onOpen(v) }) {
                    Thumb(v, Modifier.fillMaxWidth(), radius = pieceCorner, progress = progress[v.id])
                    Text(v.title, style = Type.rowTitle, color = V.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 9.dp, start = 4.dp))
                    Text(v.channel, style = Type.meta, color = V.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 4.dp))
                }
            }
        }
    }
}

/** Two tall Shorts side by side from edge to edge, with more of them to the side. */
@Composable
fun ShortsShelf(items: List<Video>, onOpen: (Video) -> Unit) {
    var menu by remember { mutableStateOf<Video?>(null) }
    val flat = V.clean
    Column(Modifier.padding(bottom = if (flat) 12.dp else 24.dp)) {
        Row(Modifier.padding(start = 14.dp, end = 12.dp, top = if (flat) 8.dp else 0.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(VIcons.shortsOn, null, tint = V.red, modifier = Modifier.size(26.dp))
            Text("Shorts", style = Type.section, color = V.ink, modifier = Modifier.padding(start = 6.dp))
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val gap = if (wideScreen) 10.dp else 4.dp
            val w = if (wideScreen) 170.dp else (maxWidth - gap) / 2
            LazyRow(contentPadding = PaddingValues(horizontal = if (wideScreen) 12.dp else 0.dp), horizontalArrangement = Arrangement.spacedBy(gap)) {
                items(items, key = { it.id }) { v ->
                    Box(Modifier.width(w).aspectRatio(if (wideScreen) 9f / 16f else 0.62f).press { onOpen(v) }.clip(RoundedCornerShape(if (wideScreen) pieceCorner else 6.dp)).background(V.chip)) {
                        AsyncImage(v.image, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0x40000000), 0.2f to Color.Transparent, 0.6f to Color.Transparent, 1f to Color(0xB3000000))))
                        Box(Modifier.align(Alignment.TopEnd).size(44.dp).clickable { menu = v }, contentAlignment = Alignment.Center) { Icon(Icons.Rounded.MoreHoriz, "More", tint = Color.White, modifier = Modifier.size(22.dp)) }
                        Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 12.dp, vertical = 12.dp)) {
                            Text(v.title, color = Color.White, style = Type.cardTitle, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (v.views >= 0) Text(VidsText.views(v.views), color = Color.White, style = Type.meta, modifier = Modifier.padding(top = 2.dp))
                        }
                    }
                }
            }
        }
    }
    menu?.let { v -> VideoMenu(v, onDismiss = { menu = null }, onChannel = null) }
}
