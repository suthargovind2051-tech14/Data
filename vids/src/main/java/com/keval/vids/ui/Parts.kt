package com.keval.vids.ui

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.animateColorAsState
import androidx.compose.material.icons.rounded.Sensors
import com.keval.music.core.vids.Hit
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.ui.platform.LocalConfiguration
import android.content.res.Configuration
import android.content.Context
import android.content.Intent
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.WatchLater
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PersonRemove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.keval.music.core.vids.Channel
import com.keval.music.core.vids.Feed
import com.keval.music.core.vids.PlaylistItem
import com.keval.music.core.vids.Video
import com.keval.music.core.vids.VidsText
import com.keval.vids.VidsApp
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.ModeComment
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ---- Icons ---------------------------------------------------------------------------------------

private fun lineIcon(name: String, strokes: List<String>, fills: List<String> = emptyList(), width: Float = 1.8f): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        strokes.forEach {
            addPath(
                pathData = addPathNodes(it), fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = width,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
            )
        }
        fills.forEach { addPath(pathData = addPathNodes(it), fill = SolidColor(Color.Black), pathFillType = PathFillType.EvenOdd) }
    }.build()

object VIcons {
    private const val FRAME = "M9.7,3h4.6a3.2,3.2 0 0 1 3.2,3.2v11.6a3.2,3.2 0 0 1 -3.2,3.2h-4.6a3.2,3.2 0 0 1 -3.2,-3.2V6.2a3.2,3.2 0 0 1 3.2,-3.2z"
    private const val PLAY = "M10.6,9.2l3.8,2.8l-3.8,2.8z"
    /** Shorts: an upright frame with a play mark. */
    val shorts = lineIcon("shorts", listOf(FRAME), listOf(PLAY))
    /** Selected: a filled frame with the play mark cut out. */
    val shortsOn = lineIcon("shortsOn", emptyList(), listOf(FRAME + PLAY))
}

/** The logo you chose, cut out with its own soft shadow. The picture has room for that shadow round it, so it's drawn a little larger. */
@Composable
fun VidsMark(size: Dp = 24.dp) {
    androidx.compose.foundation.Image(
        painter = androidx.compose.ui.res.painterResource(com.keval.vids.data.Logo.of(com.keval.vids.VidsApp.app.settings.logo.flow.collectAsState().value).mark),
        contentDescription = null,
        modifier = Modifier.size(size).graphicsLayer { scaleX = 1.2f; scaleY = 1.2f },
    )
}

@Composable
fun VidsLogo() {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        VidsMark(30.dp)
        Text(APP_NAME, style = Type.logo, color = V.ink)
    }
}

// ---- Wide screens ---------------------------------------------------------------------------------

/**
 * Room for more than one column: a rear seat or headrest screen, a tablet held either way, an
 * unfolded phone, or the app's half of a split screen on one of those. Cards sit side by side.
 */
val wideScreen: Boolean
    @Composable get() = LocalConfiguration.current.screenWidthDp >= 600

/** On its side as well: the tabs move to the left edge, where they take no height. */
val sideTabs: Boolean
    @Composable get() = LocalConfiguration.current.let { it.orientation == Configuration.ORIENTATION_LANDSCAPE && it.screenWidthDp >= 600 }

/** How many video cards fit side by side. */
val cardColumns: Int
    @Composable get() = if (!wideScreen) 1 else ((LocalConfiguration.current.screenWidthDp - if (sideTabs) 80 else 16) / 290).coerceIn(2, 5)

/** The same for rows with a small picture and the words beside it. */
val rowColumns: Int
    @Composable get() = if (sideTabs || LocalConfiguration.current.screenWidthDp >= 760) 2 else 1

/**
 * Whether a video opens filling the screen: on screens as wide as a film. An unfolded phone or a
 * squarish tablet would show mostly black that way, so there it opens with its page.
 */
val filmShaped: Boolean
    @Composable get() = LocalConfiguration.current.let { it.screenWidthDp >= it.screenHeightDp * 1.45f }

/** Videos as full-width cards, or as a grid on a wide screen. [after] adds something under row [Int]. */
fun LazyListScope.videoGrid(videos: List<Video>, columns: Int, prefix: String = "", after: (@Composable (Int) -> Unit)? = null, card: @Composable (Video) -> Unit) {
    if (columns <= 1) {
        // Taking one out of a list closes the gap smoothly.
        itemsIndexed(videos, key = { _, v -> prefix + v.id }, contentType = { _, _ -> "video" }) { i, v -> Column(Modifier.animateItem(fadeInSpec = null)) { card(v); after?.invoke(i) } }
        return
    }
    itemsIndexed(videos.chunked(columns), key = { _, row -> prefix + row.first().id }, contentType = { _, _ -> "row" }) { i, row ->
        Row(Modifier.animateItem(fadeInSpec = null).fillMaxWidth().padding(horizontal = 8.dp)) {
            row.forEach { v -> Box(Modifier.weight(1f).padding(horizontal = 6.dp)) { card(v) } }
            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
        }
        after?.invoke(i)
    }
}

/** Like [videoGrid], for lists with Mixes, playlists and rows of Shorts between the videos: each keeps YouTube's place. */
fun LazyListScope.hitGrid(hits: List<Hit>, columns: Int, prefix: String = "", after: (@Composable (Int) -> Unit)? = null, card: @Composable (Hit) -> Unit) {
    val rows = ArrayList<List<Hit>>()
    var row = ArrayList<Hit>()
    val shelves = ArrayList<Hit>()
    hits.forEach { h ->
        // A row of Shorts takes the whole width; the videos around it keep their rows full.
        if (h is Hit.S) { if (row.isEmpty()) rows += listOf(h) else shelves += h; return@forEach }
        row += h
        if (row.size == columns.coerceAtLeast(1)) { rows += row; row = ArrayList(); shelves.forEach { rows += listOf(it) }; shelves.clear() }
    }
    if (row.isNotEmpty()) rows += row
    shelves.forEach { rows += listOf(it) }
    itemsIndexed(rows, key = { _, r -> prefix + hitKey(r.first()) }, contentType = { _, r -> r.first().javaClass }) { i, r ->
        if (columns <= 1 || r.first() is Hit.S) card(r.first())
        else Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
            r.forEach { h -> Box(Modifier.weight(1f).padding(horizontal = 6.dp)) { card(h) } }
            repeat(columns - r.size) { Spacer(Modifier.weight(1f)) }
        }
        after?.invoke(i)
    }
}

/** Says why a list isn't YouTube's own for you, and asks YouTube again. */
@Composable
fun NoteBar(note: String, modifier: Modifier = Modifier, onRetry: () -> Unit) {
    if (note.isBlank()) return
    Row(
        modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).clip(RoundedCornerShape(12.dp)).background(V.chip).padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(note, style = Type.meta.copy(fontSize = 13.sp, lineHeight = 18.sp), color = V.ink, modifier = Modifier.weight(1f))
        Box(Modifier.padding(start = 8.dp).height(40.dp).clip(RoundedCornerShape(50)).clickable(onClick = onRetry).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
            Text("Try again", style = Type.button, color = V.ink)
        }
    }
}

// ---- Pictures ------------------------------------------------------------------------------------

private val AVATAR_COLORS = listOf(0xFF2F8F6B, 0xFF3D5AA8, 0xFFB5651D, 0xFF8E44AD, 0xFF1E7F4F, 0xFFC0392B, 0xFF2C7FA8)

@Composable
fun Avatar(url: String, name: String, size: Dp, modifier: Modifier = Modifier, shape: androidx.compose.ui.graphics.Shape = CircleShape) {
    val bg = Color(AVATAR_COLORS[(name.hashCode() and 0x7fffffff) % AVATAR_COLORS.size])
    Box(modifier.size(size).clip(shape).background(bg), contentAlignment = Alignment.Center) {
        Text(name.trim().removePrefix("@").take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Medium, fontSize = (size.value * 0.42f).sp)
        if (url.isNotBlank()) AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}

/** The small badge on a thumbnail: length or LIVE. */
@Composable
fun TimeBadge(text: String, modifier: Modifier = Modifier, live: Boolean = false) {
    Text(
        text, color = Color.White, style = Type.badge,
        modifier = modifier.clip(RoundedCornerShape(7.dp)).background(if (live) V.red else Color(0xB3000000)).padding(horizontal = 7.dp, vertical = 2.dp),
    )
}

/** A 16:9 thumbnail with its length (or LIVE) and how much you watched. */
@Composable
fun Thumb(video: Video, modifier: Modifier = Modifier, radius: Dp = 0.dp, progress: Float? = null, plays: Boolean = false) {
    // What you watched here, else what YouTube says you watched on another device.
    val done = progress ?: video.watched.takeIf { it > 0 }?.div(100f)
    Box(modifier.aspectRatio(16f / 9f).flies(video.id, video.image, radius).clip(RoundedCornerShape(radius)).background(V.chip)) {
        AsyncImage(model = video.image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        if (plays) SilentPicture(video, Modifier.fillMaxSize())
        // The preview has its own time and red line.
        if (plays && LocalSilent.current?.let { it.on == video.id && it.shows } == true) return@Box
        when {
            video.live -> TimeBadge("LIVE", Modifier.align(Alignment.BottomEnd).padding(if (radius >= ROUND) 10.dp else 6.dp), live = true)
            video.durationSec > 0 -> TimeBadge(VidsText.duration(video.durationSec), Modifier.align(if (done != null && done > 0.01f) Alignment.TopEnd else Alignment.BottomEnd).padding(if (radius >= ROUND) 10.dp else 6.dp))
        }
        if (done != null && done > 0.01f) {
            val red = V.red
            Box((if (V.clean) Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp) else Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(if (radius >= ROUND) 12.dp else 8.dp).height(4.dp).clip(RoundedCornerShape(2.dp))).background(Color(0x8CFFFFFF)).drawBehind { drawRect(red, size = size.copy(width = size.width * done.coerceIn(0f, 1f))) })
        }
    }
}

@Composable
fun Verified(size: Dp = 13.dp) {
    Icon(Icons.Rounded.CheckCircle, "Verified", tint = V.ink2, modifier = Modifier.padding(start = 4.dp).size(size))
}

/** The corner of the big cards. */
val ROUND = 22.dp

/** The corner of a video in a list: none where it goes from edge to edge, as on YouTube. */
val cardCorner: Dp @Composable get() = if (!V.clean) ROUND else if (wideScreen) 12.dp else 0.dp

/** The corner of pictures you could hold: Shorts, a row of small cards. */
val pieceCorner: Dp @Composable get() = if (V.clean) 12.dp else ROUND

/** A picture button in a card's panel. */
@Composable
private fun CardAction(icon: ImageVector, name: String, on: Boolean = false, onClick: () -> Unit) {
    Box(Modifier.size(width = 37.dp, height = 40.dp).clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, androidx.compose.material3.ripple(bounded = false, radius = 20.dp), onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, name, tint = V.ink, modifier = Modifier.size(21.dp).hop(on))
    }
}

/**
 * The feed card: the picture from edge to edge, and under it a panel with the title, who made it,
 * how often and when, and the buttons for what you do most: like, comments, save.
 */
@Composable
fun VideoCard(
    video: Video,
    onClick: () -> Unit,
    onChannel: (() -> Unit)? = null,
    onMore: (() -> Unit)? = null,
    progress: Float? = null,
) {
    val r = cardCorner
    val lib = VidsApp.app.library
    val data = lib.data.collectAsState()
    val liked by remember(video.id) { derivedStateOf { data.value.likes(video.id) } }
    val saved by remember(video.id) { derivedStateOf { data.value.later.any { it.id == video.id } } }
    var comments by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(bottom = if (wideScreen) 16.dp else 12.dp).press(to = 0.98f, onClick = onClick).clip(RoundedCornerShape(topStart = r, topEnd = r, bottomStart = 16.dp, bottomEnd = 16.dp)).background(V.panel)) {
        Thumb(video, Modifier.fillMaxWidth(), progress = progress, plays = true)
        Text(video.title, style = Type.cardTitle.copy(fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium), color = V.ink, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 11.dp))
        Row(Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(video.channelAvatar, video.channel, 34.dp, Modifier.clickable(enabled = onChannel != null) { onChannel?.invoke() })
            Column(Modifier.weight(1f).padding(start = 10.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(video.channel, style = Type.meta, color = V.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (video.verified) Verified(11.dp)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (video.live) Text(VidsText.meta(video, withChannel = false), style = Type.meta, color = V.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    else {
                        if (video.views >= 0) {
                            Icon(Icons.Outlined.PlayArrow, null, tint = V.ink2, modifier = Modifier.size(15.dp))
                            Text(VidsText.count(video.views), style = Type.meta, color = V.ink2, maxLines = 1, modifier = Modifier.padding(start = 2.dp, end = 8.dp))
                        }
                        Text(VidsText.uploaded(video.uploaded, video.uploadedAt), style = Type.meta, color = V.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            CardAction(if (liked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder, "Like", liked) { lib.toggleLiked(video) }
            // Four or more cards side by side leave no room for it; it's on the video's page.
            if (!video.live && cardColumns < 4) CardAction(Icons.Outlined.ModeComment, "Comments") { comments = true }
            CardAction(if (saved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder, "Save to Watch later", saved) { lib.toggleLater(video) }
            if (onMore != null) CardAction(Icons.Rounded.MoreHoriz, "More", onClick = onMore)
        }
    }
    if (comments) CommentsSheet(video.id, onDismiss = { comments = false })
}

@Composable
fun MoreButton(onMore: (() -> Unit)?, tint: Color = V.ink) {
    if (onMore == null) { Spacer(Modifier.width(12.dp)); return }
    Box(Modifier.size(width = 40.dp, height = 28.dp).clickable(onClick = onMore), contentAlignment = Alignment.TopCenter) {
        Icon(Icons.Rounded.MoreVert, "More", tint = tint, modifier = Modifier.size(20.dp))
    }
}

/** The compact row: small thumbnail on the left, text on the right. */
@Composable
fun VideoRow(video: Video, onClick: () -> Unit, onMore: (() -> Unit)? = null, progress: Float? = null, showChannel: Boolean = true, thumb: Dp = 168.dp) {
    Row(Modifier.fillMaxWidth().press(to = 0.98f, onClick = onClick).padding(start = 12.dp, top = 6.dp, bottom = 6.dp)) {
        Thumb(video, Modifier.width(thumb), radius = if (V.clean) 10.dp else 14.dp, progress = progress)
        Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(video.title, style = Type.rowTitle, color = V.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (showChannel && video.channel.isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically) {
                Text(video.channel, style = Type.meta, color = V.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (video.verified) Verified(11.dp)
            }
            Text(VidsText.meta(video, withChannel = false), style = Type.meta, color = V.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        MoreButton(onMore)
    }
}

/** Subscribe (filled) or Subscribed (grey, bell and arrow); tapping Subscribed offers Unsubscribe. */
@Composable
fun SubscribeButton(subscribed: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier, name: String = "") {
    var confirm by remember { mutableStateOf(false) }
    Row(
        modifier.height(36.dp).clip(RoundedCornerShape(50)).background(animateColorAsState(if (subscribed) V.chip else V.on, tween(200), label = "subscribe").value)
            .clickable { if (subscribed) confirm = true else onToggle() }.padding(horizontal = 16.dp).animateContentSize(tween(200, easing = Motion.IN)),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        if (subscribed) Icon(Icons.Outlined.NotificationsNone, null, tint = V.ink, modifier = Modifier.size(20.dp).padding(end = 2.dp))
        Text(if (subscribed) "Subscribed" else "Subscribe", style = Type.button, color = if (subscribed) V.ink else V.onInk)
        if (subscribed) Icon(Icons.Rounded.KeyboardArrowDown, null, tint = V.ink, modifier = Modifier.size(20.dp))
    }
    if (confirm) {
        ModalBottomSheet(onDismissRequest = { confirm = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = V.sheet) {
            Column(Modifier.padding(bottom = 18.dp)) {
                if (name.isNotBlank()) Text(name, style = Type.rowTitle, color = V.ink2, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
                SheetRow(Icons.Rounded.PersonRemove, "Unsubscribe") { onToggle(); confirm = false }
            }
        }
    }
}

@Composable
fun ChannelRow(channel: Channel, subscribed: Boolean, onClick: () -> Unit, onSub: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(168.dp), contentAlignment = Alignment.Center) { Avatar(channel.avatar, channel.name, 88.dp) }
        Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(channel.name, style = Type.rowTitle.copy(fontSize = 15.sp), color = V.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (channel.verified) Verified()
            }
            val line = listOfNotNull(
                VidsText.subscribers(channel.subscribers).ifBlank { null },
                channel.videos.takeIf { it > 0 }?.let { "$it videos" },
            ).joinToString(" · ")
            if (line.isNotBlank()) Text(line, style = Type.meta, color = V.ink2)
            SubscribeButton(subscribed, onSub, Modifier.padding(top = 6.dp), name = channel.name)
        }
    }
}

/** "Mix", or how many videos a playlist has. */
@Composable
private fun ListBadge(p: PlaylistItem, modifier: Modifier) {
    Row(modifier.clip(RoundedCornerShape(7.dp)).background(Color(0xB3000000)).padding(horizontal = 7.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (p.mix) Icons.Rounded.Sensors else Icons.AutoMirrored.Outlined.PlaylistAdd, null, tint = Color.White, modifier = Modifier.size(14.dp))
        Text(if (p.mix) " Mix" else if (p.count >= 0) " ${p.count} videos" else " Playlist", color = Color.White, style = Type.badge)
    }
}

/** A Mix or playlist among the videos of a feed: a full-width picture on a small stack. */
@Composable
fun ListCard(p: PlaylistItem, onClick: () -> Unit) {
    val r = cardCorner
    Column(Modifier.fillMaxWidth().padding(bottom = if (wideScreen) 16.dp else 12.dp).press(to = 0.98f, onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        // The edge of the videos behind the first one.
        Box(Modifier.fillMaxWidth(0.94f).height(5.dp).clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp)).background(V.ink2.copy(alpha = 0.45f)))
        Spacer(Modifier.height(2.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = r, topEnd = r, bottomStart = 16.dp, bottomEnd = 16.dp)).background(V.panel)) {
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(V.chip)) {
                AsyncImage(model = p.thumb, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                ListBadge(p, Modifier.align(Alignment.BottomEnd).padding(8.dp))
            }
            Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 11.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(p.name, style = Type.cardTitle.copy(fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium), color = V.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(p.by.ifBlank { if (p.mix) "Mix" else "Playlist" }, style = Type.meta, color = V.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun PlaylistRow(p: PlaylistItem, thumb: Dp = 168.dp, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().press(to = 0.98f, onClick = onClick).padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 6.dp)) {
        Box(Modifier.width(thumb).aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(V.chip)) {
            AsyncImage(model = p.thumb, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            ListBadge(p, Modifier.align(Alignment.BottomEnd).padding(6.dp))
        }
        Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(p.name, style = Type.rowTitle, color = V.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(listOf(p.by, if (p.mix) "Mix" else "Playlist").filter { it.isNotBlank() }.joinToString(" · "), style = Type.meta, color = V.ink2, maxLines = 1)
        }
    }
}

/** The filter chips under the top bar. */
@Composable
fun ChipRow(items: List<String>, selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    val flat = V.clean
    LazyRow(modifier, contentPadding = PaddingValues(horizontal = if (flat) 12.dp else 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        itemsIndexed(items) { _, item ->
            val on = item == selected
            val bg by animateColorAsState(if (on) V.on else V.chip, tween(160), label = "chip")
            val ink by animateColorAsState(if (on) V.onInk else V.ink, tween(160), label = "chip ink")
            Box(
                Modifier.press(to = 0.93f) { onSelect(item) }.height(if (flat) 34.dp else 38.dp).clip(RoundedCornerShape(if (flat) 9.dp else 19.dp)).background(bg).padding(horizontal = if (flat) 12.dp else 16.dp),
                contentAlignment = Alignment.Center,
            ) { Text(item, style = Type.chip, color = ink) }
        }
    }
}

/** An outlined pill: "View all". */
@Composable
fun OutlinePill(text: String, onClick: () -> Unit) {
    Box(
        Modifier.height(32.dp).clip(RoundedCornerShape(50)).border(BorderStroke(1.dp, V.line), RoundedCornerShape(50)).clickable(onClick = onClick).padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = Type.button, color = V.ink) }
}

// ---- Loading and errors -------------------------------------------------------------------------

@Composable
fun SkeletonCards(count: Int = 3, rows: Boolean = false) {
    val light = rememberShimmer(V.chip, V.line).block
    val columns = cardColumns
    Column {
        repeat(count) {
            if (rows) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                    Box(Modifier.width(168.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(14.dp)).then(light))
                    Column(Modifier.padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.fillMaxWidth(0.9f).height(14.dp).clip(RoundedCornerShape(4.dp)).then(light))
                        Box(Modifier.fillMaxWidth(0.5f).height(12.dp).clip(RoundedCornerShape(4.dp)).then(light))
                    }
                }
            } else {
                Row(if (columns > 1) Modifier.padding(horizontal = 8.dp) else Modifier) {
                    repeat(columns) {
                        Column(Modifier.weight(1f).padding(horizontal = if (columns > 1) 6.dp else if (V.clean) 0.dp else 14.dp)) {
                            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(cardCorner)).then(light))
                            Row(Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 22.dp)) {
                                Box(Modifier.size(36.dp).clip(CircleShape).then(light))
                                Column(Modifier.padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Box(Modifier.fillMaxWidth(0.9f).height(14.dp).clip(RoundedCornerShape(4.dp)).then(light))
                                    Box(Modifier.fillMaxWidth(0.55f).height(12.dp).clip(RoundedCornerShape(4.dp)).then(light))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ErrorBox(message: String, onRetry: (() -> Unit)?, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(message, style = Type.body, color = V.ink2, textAlign = TextAlign.Center)
        if (onRetry != null) Box(
            Modifier.height(36.dp).clip(RoundedCornerShape(50)).background(V.on).clickable(onClick = onRetry).padding(horizontal = 18.dp),
            contentAlignment = Alignment.Center,
        ) { Text("Retry", style = Type.button, color = V.onInk) }
    }
}

@Composable
fun EmptyBox(title: String, line: String) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 56.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = Type.header.copy(fontSize = 18.sp), color = V.ink, textAlign = TextAlign.Center)
        Text(line, style = Type.body, color = V.ink2, textAlign = TextAlign.Center)
    }
}

// ---- Lists that load page by page ---------------------------------------------------------------

/** A list that loads its first page, then more as you scroll. */
class Pager<T>(
    private val scope: CoroutineScope, private val key: (T) -> String,
    /** The list from last time, to show while the first page loads. */
    private val seed: (suspend () -> List<T>)? = null,
    /** True when you're somewhere in that list already, so it must not change under you. */
    private val held: () -> Boolean = { false },
    private val first: suspend () -> Feed<T>,
) {
    private var seeded = false
    var items by mutableStateOf<List<T>>(emptyList()); private set
    var loading by mutableStateOf(false); private set
    var refreshing by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    var loaded by mutableStateOf(false); private set
    var loadingMore by mutableStateOf(false); private set
    /** Why this isn't YouTube's own list for you, or blank. */
    var note by mutableStateOf(""); private set
    /** The full count when the source says (comments). */
    var total by mutableIntStateOf(-1); private set
    private var feed: Feed<T>? = null
    /** There's another page (or the first one hasn't been asked for yet). */
    val hasMore: Boolean get() = !loaded || feed?.hasMore == true
    private var job: Job? = null
    private var moreJob: Job? = null
    private var token = 0

    fun load(refresh: Boolean = false) {
        job?.cancel()
        moreJob?.cancel()
        val me = ++token
        if (refresh && items.isNotEmpty()) refreshing = true else loading = true
        error = null
        job = scope.launch {
            try {
                if (seed != null && !loaded && !seeded && items.isEmpty()) {
                    val old = withContext(Dispatchers.IO) { runCatching { seed.invoke() }.getOrDefault(emptyList()) }
                    if (me == token && old.isNotEmpty()) { items = old.distinctBy(key); seeded = true; loading = false }
                }
                val f = withContext(Dispatchers.IO) { first() }
                if (me != token) return@launch
                feed = f
                items = (if (seeded && !refresh && held()) items + f.items else f.items).distinctBy(key)
                seeded = false
                total = f.total
                note = f.note
                loaded = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (me == token) {
                    error = VidsText.problem(e, "Something went wrong.")
                    if (seeded) note = "YouTube can't be reached right now, so this is your list from last time."
                }
            } finally {
                if (me == token) { loading = false; refreshing = false }
            }
        }
    }

    fun ensure() {
        if (!loaded && job?.isActive != true) load()
    }

    /** Puts an item at the top (a comment you just posted). */
    fun prepend(item: T) {
        items = listOf(item) + items.filter { key(it) != key(item) }
        if (total >= 0) total += 1
    }

    fun more() {
        val f = feed ?: return
        if (!f.hasMore || moreJob?.isActive == true || job?.isActive == true) return
        val me = token
        loadingMore = true
        moreJob = scope.launch {
            try {
                val n = withContext(Dispatchers.IO) { f.more() }
                if (me != token) return@launch
                feed = n
                val seen = items.map(key).toHashSet()
                items = items + n.items.filter { seen.add(key(it)) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
            } finally {
                loadingMore = false
            }
        }
    }
}

// ---- Menus ---------------------------------------------------------------------------------------

/** "just now", "5 min ago", "2 h ago", "3 days ago". */
fun ago(ms: Long): String {
    if (ms <= 0) return "never"
    val m = (System.currentTimeMillis() - ms) / 60_000
    return when {
        m < 1 -> "just now"
        m < 60 -> "$m min ago"
        m < 24 * 60 -> "${m / 60} h ago"
        else -> "${m / (24 * 60)} days ago"
    }
}

/** Copies a problem's details, and says so where Android doesn't (13 and newer show it themselves). */
fun copyText(context: Context, text: String) {
    (context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("Details", text))
    if (android.os.Build.VERSION.SDK_INT < 33) android.widget.Toast.makeText(context, "Copied", android.widget.Toast.LENGTH_SHORT).show()
}

fun share(context: Context, title: String, url: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, title).putExtra(Intent.EXTRA_TEXT, url)
    context.startActivity(Intent.createChooser(send, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

@Composable
fun SheetRow(icon: ImageVector, text: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(52.dp).clickable(onClick = onClick).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = V.ink, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(22.dp))
        Text(text, style = Type.body.copy(fontSize = 15.sp), color = V.ink)
    }
}

/** The ⋮ menu of a video. */
@Composable
fun VideoMenu(video: Video, onDismiss: () -> Unit, onChannel: (() -> Unit)?, extra: (@Composable () -> Unit)? = null) {
    val lib = VidsApp.app.library
    var sharing by remember { mutableStateOf(false) }
    if (sharing) { ShareSheet(video, 0, onDismiss); return }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = V.sheet) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 18.dp)) {
            val later = lib.isLater(video.id)
            SheetRow(Icons.Outlined.WatchLater, if (later) "Remove from Watch later" else "Save to Watch later") { lib.toggleLater(video); onDismiss() }
            SheetRow(Icons.Outlined.Share, "Share") { sharing = true }
            if (onChannel != null && video.channelUrl.isNotBlank()) SheetRow(Icons.Outlined.AccountCircle, "Go to channel") { onDismiss(); onChannel() }
            extra?.invoke()
        }
    }
}
