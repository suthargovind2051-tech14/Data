package com.keval.vids.ui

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
import androidx.compose.material.icons.rounded.MoreVert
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
    val progressOf = remember(data.history) {
        data.history.associate { it.video.id to (if (it.video.durationSec > 0) it.positionMs / (it.video.durationSec * 1000f) else 0f) }
    }
    var menu by remember { mutableStateOf<Video?>(null) }

    Column(Modifier.fillMaxSize()) {
        HomeBar(nav)
        ChipRow(model.homeChips, chip, onSelect = { model.homeChip = it }, modifier = Modifier.padding(bottom = 12.dp))
        PullToRefreshBox(isRefreshing = pager.refreshing, onRefresh = { pager.load(refresh = true) }, modifier = Modifier.weight(1f)) {
            LazyColumn(state = state, modifier = Modifier.fillMaxSize()) {
                if (pager.note.isNotBlank()) item(key = "note") { NoteBar(pager.note, Modifier.padding(bottom = 6.dp)) { pager.load(refresh = true) } }
                // YouTube's own list has its Shorts in place; a list made here gets a row after the first videos.
                val ownShorts = pager.items.any { it is Hit.S }
                hitGrid(pager.items, columns, after = { i ->
                    if (i == 0 && chip == "All" && !ownShorts && model.shorts.items.isNotEmpty()) {
                        ShortsShelf(model.shorts.items.take(12)) { s -> model.shortsStart = s.id; nav.goTab(1) }
                    }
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

/** Two tall Shorts side by side, scrolling sideways. */
@Composable
fun ShortsShelf(items: List<Video>, onOpen: (Video) -> Unit) {
    Column(Modifier.padding(bottom = 24.dp)) {
        Row(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(VIcons.shortsOn, null, tint = V.red, modifier = Modifier.size(26.dp))
            Text("Shorts", style = Type.header, color = V.ink, modifier = Modifier.padding(start = 6.dp))
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val w = if (wideScreen) 150.dp else (maxWidth - 12.dp * 2 - 8.dp) / 2
            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(items, key = { it.id }) { v ->
                    Box(Modifier.width(w).aspectRatio(9f / 16f).clip(RoundedCornerShape(8.dp)).background(V.chip).clickable { onOpen(v) }) {
                        AsyncImage(v.image, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.6f to Color.Transparent, 1f to Color(0x99000000))))
                        Icon(Icons.Rounded.MoreVert, null, tint = Color.White, modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(20.dp))
                        Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 10.dp, vertical = 10.dp)) {
                            Text(v.title, color = Color.White, style = Type.cardTitle.copy(fontSize = 15.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (v.views >= 0) Text(VidsText.views(v.views), color = Color.White, style = Type.meta, modifier = Modifier.padding(top = 2.dp))
                        }
                    }
                }
            }
        }
    }
}
