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
    // The first videos are the big cards; everything else keeps YouTube's order below them.
    val first = remember(pager.items) { pager.items.filterIsInstance<Hit.V>().take(HERO) }
    val rest = remember(pager.items, first) { val up = first.toHashSet(); pager.items.filter { it !in up } }
    val hero = remember(first) {
        first.map { h -> h.video.let { v -> HeroItem(v.id, v.title, listOf(VidsText.meta(v), if (v.live) "" else VidsText.duration(v.durationSec)).filter { it.isNotBlank() }.joinToString(" · "), v.image, wide = true, live = v.live) { nav.openVideo(v) } } }
    }
    val cards = rememberHero(hero.size)
    val going = remember(data.history, first) {
        val up = first.map { it.video.id }.toHashSet()
        data.history.filter { !it.video.short && !it.video.live && it.video.id !in up && (progressOf[it.video.id] ?: 0f) in 0.03f..0.94f }.take(8).map { it.video }
    }
    PicturesAhead(state, remember(rest) { rest.map { (it as? Hit.V)?.video?.image.orEmpty() } })

    Column(Modifier.fillMaxSize()) {
        HomeBar(nav)
        PullToRefreshBox(isRefreshing = pager.refreshing, onRefresh = { pager.load(refresh = true) }, modifier = Modifier.weight(1f)) {
            LazyColumn(state = state, modifier = Modifier.fillMaxSize()) {
                if (pager.note.isNotBlank()) item(key = "note") { NoteBar(pager.note, Modifier.padding(bottom = 6.dp)) { pager.load(refresh = true) } }
                item(key = "hero", contentType = "hero") { if (hero.isNotEmpty()) Hero(hero, cards) { nav.seen = it } else if (pager.loading) HeroSkeleton(cover = false) }
                item(key = "chips") { ChipRow(model.homeChips, chip, onSelect = { model.homeChip = it }, modifier = Modifier.padding(top = 16.dp, bottom = 20.dp)) }
                if (chip == Feeds.ALL && going.isNotEmpty()) item(key = "going") { GoingOn(going, progressOf) { nav.openVideo(it) } }
                // YouTube's own list has its Shorts in place; a list made here gets a row after the first videos.
                val ownShorts = pager.items.any { it is Hit.S }
                hitGrid(rest, columns, after = { i ->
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

private const val HERO = 6

/** What you started and didn't finish. */
@Composable
private fun GoingOn(videos: List<Video>, progress: Map<String, Float>, onOpen: (Video) -> Unit) {
    Column(Modifier.padding(bottom = 26.dp)) {
        Text("Continue watching", style = Type.header, color = V.ink, modifier = Modifier.padding(start = 18.dp, end = 18.dp, bottom = 12.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(videos, key = { it.id }) { v ->
                Column(Modifier.width(if (wideScreen) 260.dp else 236.dp).press { onOpen(v) }) {
                    Thumb(v, Modifier.fillMaxWidth(), radius = ROUND, progress = progress[v.id])
                    Text(v.title, style = Type.rowTitle, color = V.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 9.dp, start = 4.dp))
                    Text(v.channel, style = Type.meta, color = V.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 4.dp))
                }
            }
        }
    }
}

/** Two tall Shorts side by side, scrolling sideways. */
@Composable
fun ShortsShelf(items: List<Video>, onOpen: (Video) -> Unit) {
    Column(Modifier.padding(bottom = 24.dp)) {
        Row(Modifier.padding(start = 16.dp, end = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(VIcons.shortsOn, null, tint = V.red, modifier = Modifier.size(26.dp))
            Text("Shorts", style = Type.header, color = V.ink, modifier = Modifier.padding(start = 6.dp))
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val w = if (wideScreen) 150.dp else (maxWidth - 16.dp * 2 - 10.dp) / 2.3f
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(items, key = { it.id }) { v ->
                    Box(Modifier.width(w).aspectRatio(9f / 16f).press { onOpen(v) }.clip(RoundedCornerShape(ROUND)).background(V.chip)) {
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
