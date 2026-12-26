package com.keval.vids.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.keval.music.core.vids.ChannelPage
import com.keval.music.core.vids.ChannelTab
import com.keval.music.core.vids.Hit
import com.keval.music.core.vids.Video
import com.keval.music.core.vids.VidsText
import com.keval.vids.VidsApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val POSTS = "Posts"

@Composable
fun ChannelScreen(url: String, name: String, nav: Nav) {
    val app = VidsApp.app
    val lib = app.library
    val data by lib.data.collectAsState()
    val scope = LocalPageScope.current
    var page by keep("page") { mutableStateOf<ChannelPage?>(null) }
    var error by remember(url) { mutableStateOf<String?>(null) }
    var attempt by remember(url) { mutableIntStateOf(0) }
    var tab by keep("tab") { mutableStateOf(ChannelTab.VIDEOS) }
    var menu by remember { mutableStateOf<Video?>(null) }
    var more by remember(url) { mutableStateOf(false) }
    val pagers = keep("pagers") { HashMap<String, Pager<Hit>>() }

    LaunchedEffect(url, attempt) {
        if (page != null) return@LaunchedEffect
        error = null
        runCatching { withContext(Dispatchers.IO) { app.catalog.channel(url) } }
            .onSuccess { p -> page = p; if (tab !in p.tabs && tab != POSTS) tab = p.tabs.firstOrNull() ?: ChannelTab.VIDEOS }
            .onFailure { error = VidsText.problem(it, "Couldn't open this channel.") }
    }
    val p = page
    val postsFrom = p?.channel?.url?.substringAfter("/channel/", "")?.substringBefore('/').orEmpty()
    val posts = keep("posts") { Pager(scope, { x: com.keval.music.core.vids.Post -> x.id }) { app.extras.posts(page!!.channel.url.substringAfter("/channel/").substringBefore('/')) } }
    LaunchedEffect(tab, postsFrom) { if (tab == POSTS && postsFrom.isNotBlank()) posts.ensure() }
    val pager = p?.takeIf { tab != POSTS }?.let { cp -> pagers.getOrPut(tab) { Pager(scope, ::hitKey) { app.catalog.channelTab(cp, tab) } } }
    LaunchedEffect(pager) { pager?.ensure() }
    val list = rememberLazyListState()
    if (pager != null) LoadMore(list, pager)
    val perRow = if (sideTabs) 6 else if (wideScreen) 5 else 3

    Column(Modifier.fillMaxSize()) {
        TopBar(p?.channel?.name ?: name, onBack = { nav.pop() }) { SearchAction(nav) }
        LazyColumn(state = list, modifier = Modifier.weight(1f)) {
            if (p == null) {
                item { if (error != null) ErrorBox(error ?: "", onRetry = { attempt++ }) else SkeletonCards(3, rows = true) }
                return@LazyColumn
            }
            if (p.banner.isNotBlank()) item(key = "banner") {
                AsyncImage(
                    p.banner, null, contentScale = ContentScale.Crop,
                    modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth().aspectRatio(6.2f).clip(RoundedCornerShape(12.dp)).background(V.chip),
                )
            }
            item(key = "head") {
                val c = p.channel
                val subscribed = data.subs.any { it.url.trimEnd('/') == c.url.trimEnd('/') }
                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(c.avatar, c.name, 72.dp)
                        Column(Modifier.padding(start = 16.dp).weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(c.name, style = Type.header.copy(fontSize = 24.sp, lineHeight = 30.sp), color = V.ink, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                if (c.verified) Verified(16.dp)
                            }
                            if (c.subscribers >= 0) Text(VidsText.subscribers(c.subscribers), style = Type.meta, color = V.ink2)
                        }
                    }
                    if (p.description.isNotBlank()) Row(Modifier.clickable { more = !more }) {
                        Text(
                            p.description, style = Type.meta.copy(fontSize = 13.sp, lineHeight = 18.sp), color = V.ink2,
                            maxLines = if (more) 30 else 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                        )
                        if (!more) Text(" ...more", style = Type.meta.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium), color = V.ink)
                    }
                    SubscribeButton(subscribed, onToggle = { lib.toggleSub(c) }, modifier = Modifier.fillMaxWidth(), name = c.name)
                }
            }
            if (p.tabs.size > 1 || postsFrom.isNotBlank()) item(key = "tabs") {
                Column {
                    LazyRow(Modifier.fillMaxWidth()) {
                        items(if (postsFrom.isBlank()) p.tabs else p.tabs + POSTS) { t ->
                            val on = t == tab
                            Column(Modifier.clickable { tab = t }.padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(t, style = Type.button.copy(fontSize = 15.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium), color = if (on) V.ink else V.ink2, modifier = Modifier.padding(vertical = 12.dp))
                                Box(Modifier.height(2.dp).width(if (on) 40.dp else 0.dp).background(V.ink))
                            }
                        }
                    }
                    Box(Modifier.fillMaxWidth().height(0.5.dp).background(V.line))
                    Spacer(Modifier.height(8.dp))
                }
            }
            if (tab == POSTS) {
                items(posts.items, key = { "post" + it.id }) { PostCard(it, nav) }
                item { if (posts.loaded && posts.items.isEmpty()) EmptyBox("No posts", "This channel hasn't posted anything.") else ListFooter(posts); LaunchedEffect(posts.items.size) { posts.more() } }
            } else if (pager != null) {
                if (tab == ChannelTab.SHORTS) {
                    val shorts = pager.items.mapNotNull { (it as? Hit.V)?.video }
                    items(shorts.chunked(perRow), key = { row -> "s" + row.first().id }) { row ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 1.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            row.forEach { v ->
                                Box(Modifier.weight(1f).aspectRatio(9f / 16f).background(V.chip).clickable { nav.openVideo(v.copy(short = true), shorts) }) {
                                    AsyncImage(v.image, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.7f to Color.Transparent, 1f to Color(0x99000000))))
                                    if (v.views >= 0) Text(VidsText.views(v.views), color = Color.White, style = Type.meta.copy(fontWeight = FontWeight.Medium), modifier = Modifier.align(Alignment.BottomStart).padding(8.dp))
                                }
                            }
                            repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                } else {
                    items(pager.items, key = { tab + hitKey(it) }) { h ->
                        when (h) {
                            is Hit.V -> VideoRow(h.video, onClick = { nav.openVideo(h.video) }, onMore = { menu = h.video }, showChannel = false)
                            is Hit.P -> PlaylistRow(h.playlist) { nav.openList(h.playlist) }
                            is Hit.C -> ChannelRow(h.channel, data.subs.any { it.url == h.channel.url }, onClick = { nav.openChannel(h.channel.url, h.channel.name) }, onSub = { lib.toggleSub(h.channel) })
                            is Hit.S -> Unit
                        }
                    }
                }
                item { if (pager.loaded && pager.items.isEmpty()) EmptyBox("This channel doesn't have any content here", "Try another tab.") else ListFooter(pager) }
            }
        }
    }
    menu?.let { v -> VideoMenu(v, onDismiss = { menu = null }, onChannel = null) }
}
