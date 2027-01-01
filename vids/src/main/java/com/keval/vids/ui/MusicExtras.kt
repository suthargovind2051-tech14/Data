package com.keval.vids.ui

import coil3.toBitmap
import coil3.request.allowHardware
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.keval.music.core.Lyrics
import com.keval.music.core.vids.Feed
import com.keval.music.core.vids.Month
import com.keval.music.core.vids.MusicItem
import com.keval.music.core.vids.MusicShelf
import com.keval.music.core.vids.Video
import com.keval.vids.VidsApp
import com.keval.vids.data.LocalSongs
import com.keval.vids.data.local
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** The screen stays on while this shows. */
@Composable
private fun StayOn() { val view = LocalView.current; DisposableEffect(Unit) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } } }

// ---- Full screen lyrics --------------------------------------------------------------------------

/** The words on the whole screen, large, moving with the song. */
@Composable
internal fun BigWords(v: Video, onClose: () -> Unit) {
    val app = VidsApp.app
    val player = app.player
    val playing by player.playing.collectAsState()
    var share by remember { mutableStateOf(false) }
    BackHandler { onClose() }
    StayOn()
    Box(Modifier.fillMaxSize().background(V.bg).aura(v.image, reach = 1f).pointerInput(Unit) { detectHorizontalDragGestures { c, _ -> c.consume() } }.clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null) {}) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                SongCover(v, Modifier.size(46.dp), 10.dp)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(v.title, style = Type.rowTitle, color = V.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(v.channel, style = Type.meta, color = V.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                LettersSwitch(Modifier.padding(end = 4.dp))
                IconButton(onClick = { share = true }) { Icon(Icons.Outlined.Share, "Share lyrics", tint = V.ink, modifier = Modifier.size(22.dp)) }
                IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Close lyrics", tint = V.ink) }
            }
            Box(Modifier.weight(1f)) { Words(size = if (wideScreen) 40 else 31) }
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(26.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { player.previous() }) { Icon(Icons.Rounded.SkipPrevious, "Previous", tint = V.ink, modifier = Modifier.size(34.dp)) }
                Box(Modifier.size(60.dp).press(to = 0.9f) { player.toggle() }.clip(CircleShape).background(V.on), contentAlignment = Alignment.Center) { PlayPauseIcon(playing, V.onInk, Modifier.size(32.dp)) }
                IconButton(onClick = { player.next() }) { Icon(Icons.Rounded.SkipNext, "Next", tint = V.ink, modifier = Modifier.size(34.dp)) }
            }
        }
    }
    if (share) ShareWords(v) { share = false }
}

/** Pick up to six lines in a row; they go out as a picture in the cover's colours. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ShareWords(v: Video, onDismiss: () -> Unit) {
    val app = VidsApp.app
    val ctx = LocalContext.current
    var words by remember(v.id) { mutableStateOf<Lyrics?>(null) }
    var looked by remember(v.id) { mutableStateOf(false) }
    val letters by app.settings.letters.flow.collectAsState()
    LaunchedEffect(v.id, letters) { words = withContext(Dispatchers.IO) { runCatching { app.songs.words(v) }.getOrNull() }; looked = true }
    val lines = remember(words) { words?.let { w -> if (w.isSynced) w.synced.map { it.text } else w.plain.lines() }.orEmpty().map { it.trim() }.filter { it.isNotEmpty() } }
    val now = remember(words) { words?.takeIf { it.isSynced }?.let { w -> w.synced.getOrNull(w.lineAt(app.player.exo.currentPosition))?.text?.trim()?.let(lines::indexOf) } ?: 0 }
    var from by remember(lines) { mutableIntStateOf(now.coerceAtLeast(0)) }
    var to by remember(lines) { mutableIntStateOf((now.coerceAtLeast(0) + 1).coerceAtMost((lines.size - 1).coerceAtLeast(0))) }
    val list = rememberLazyListState()
    LaunchedEffect(lines) { if (lines.isNotEmpty()) list.scrollToItem((from - 1).coerceAtLeast(0)) }
    val scope = rememberCoroutineScope()
    var picture by remember { mutableStateOf<Bitmap?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(lines, from, to) {
        if (lines.isEmpty() || to > lines.lastIndex) return@LaunchedEffect
        val made = withContext(Dispatchers.Default) { runCatching { WordsPicture.make(ctx, v, lines.subList(from, to + 1)) } }
        made.exceptionOrNull()?.let { if (it is kotlinx.coroutines.CancellationException) throw it }
        picture = made.getOrNull(); failed = made.isFailure
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = V.sheet) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.9f)) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) { Text("Share lyrics", style = Type.header, color = V.ink, modifier = Modifier.weight(1f)); LettersSwitch() }
            Text("Tap the first line, then the last. Up to $MOST_LINES lines.", style = Type.meta, color = V.ink2, modifier = Modifier.padding(start = 20.dp, top = 2.dp, bottom = 10.dp))
            when {
                !looked -> Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = V.ink2, strokeWidth = 2.dp, modifier = Modifier.size(28.dp)) }
                lines.isEmpty() -> EmptyBox("No words found for this song", "There's nothing to share.")
                else -> {
                    picture?.let { b -> Image(b.asImageBitmap(), "The picture", contentScale = ContentScale.Fit, modifier = Modifier.padding(horizontal = 20.dp).fillMaxWidth().height(230.dp)) } ?: Box(Modifier.fillMaxWidth().height(if (failed) 64.dp else 230.dp).padding(horizontal = 20.dp), contentAlignment = Alignment.Center) {
                        if (failed) Text("The picture couldn't be made here. You can still share the words as text.", style = Type.body, color = V.ink2, textAlign = TextAlign.Center) else CircularProgressIndicator(color = V.ink2, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                    }
                    var first by remember { mutableStateOf(true) }
                    LazyColumn(state = list, modifier = Modifier.weight(1f).padding(top = 10.dp)) {
                        itemsIndexed(lines) { i, l ->
                            val on = i in from..to
                            Text(l, style = Type.body.copy(fontSize = 16.sp, fontWeight = if (on) Type.button.fontWeight else null), color = if (on) V.ink else V.ink2, modifier = Modifier.fillMaxWidth().semantics { selected = on }.background(if (on) V.chip else Color.Transparent).clickable {
                                if (first || i < from) { from = i; to = i; first = false } else { to = i.coerceAtMost(from + MOST_LINES - 1); first = true }
                            }.padding(horizontal = 20.dp, vertical = 10.dp))
                        }
                    }
                    Row(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        @Composable fun key(t: String, strong: Boolean, go: () -> Unit) = Box(Modifier.weight(1f).press(onClick = go).height(50.dp).clip(RoundedCornerShape(50)).background(if (strong) V.on else V.chip), contentAlignment = Alignment.Center) { Text(t, style = Type.button, color = if (strong) V.onInk else V.ink) }
                        key("Share as text", picture == null) { WordsPicture.sendText(ctx, v, lines.subList(from, (to + 1).coerceAtMost(lines.size))); onDismiss() }
                        if (picture != null) key("Share picture", true) { picture?.let { b -> scope.launch { if (WordsPicture.send(ctx, b)) onDismiss() else { picture = null; failed = true } } } }
                    }
                }
            }
        }
    }
}

private const val MOST_LINES = 6

internal object WordsPicture {
    /** A square card, 1080 on each side: the cover and names above the lines. */
    suspend fun make(ctx: Context, v: Video, lines: List<String>): Bitmap {
        val n = 1080
        // Without its cover the picture is still worth sending.
        val cover = try { (coil3.SingletonImageLoader.get(ctx).execute(ask(ctx, v)) as? coil3.request.SuccessResult)?.image?.toBitmap()?.let(::plain) }
        catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { null }
        val dot = cover?.let { Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(it, 8, 8, true), 1, 1, true).getPixel(0, 0) } ?: 0xFF7A35E8.toInt()
        val hsv = FloatArray(3).also { android.graphics.Color.colorToHSV(dot, it) }
        // Never so light that white words get lost on it.
        fun shade(value: Float) = android.graphics.Color.HSVToColor(floatArrayOf(hsv[0], (hsv[1] * 1.25f).coerceIn(0f, 0.85f), value))
        val out = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888); val c = Canvas(out)
        c.drawRect(0f, 0f, n.toFloat(), n.toFloat(), Paint().apply { shader = LinearGradient(0f, 0f, n * 0.4f, n.toFloat(), shade(0.5f), shade(0.16f), Shader.TileMode.CLAMP) })
        val face = runCatching { androidx.core.content.res.ResourcesCompat.getFont(ctx, com.keval.vids.R.font.instrument_sans) }.getOrNull()
        val bold = android.graphics.Typeface.create(face, android.graphics.Typeface.BOLD)
        val smooth = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        cover?.let { b ->
            val box = RectF(80f, 80f, 220f, 220f); val side = minOf(b.width, b.height)
            val square = Bitmap.createScaledBitmap(Bitmap.createBitmap(b, (b.width - side) / 2, (b.height - side) / 2, side, side), 140, 140, true)
            smooth.shader = android.graphics.BitmapShader(square, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(android.graphics.Matrix().apply { setTranslate(80f, 80f) }) }
            c.drawRoundRect(box, 28f, 28f, smooth)
        }
        fun text(t: String, size: Float, color: Int, tf: android.graphics.Typeface?, x: Float, y: Float, width: Int) {
            val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; this.color = color; typeface = tf }
            c.drawText(android.text.TextUtils.ellipsize(t, p, width.toFloat(), android.text.TextUtils.TruncateAt.END).toString(), x, y, p)
        }
        text(v.title, 44f, Color.White.toArgb(), bold, 250f, 142f, 740)
        text(v.channel, 34f, 0xCCFFFFFF.toInt(), face, 250f, 194f, 740)
        // As large as fits.
        var size = 82f
        var l: StaticLayout
        while (true) {
            val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; color = Color.White.toArgb(); typeface = bold }
            val t = lines.joinToString("\n")
            l = StaticLayout.Builder.obtain(t, 0, t.length, p, n - 160).setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(size * 0.14f, 1f).build()
            if (l.height <= 640 || size <= 30f) break
            size -= 4f
        }
        c.save(); c.translate(80f, 290f + ((640 - l.height) / 2f).coerceAtLeast(0f)); l.draw(c); c.restore()
        text(APP_NAME, 34f, 0xB3FFFFFF.toInt(), bold, 80f, 1010f, 500)
        return out
    }

    /** A cover that can be drawn on: phones keep pictures on the graphics chip otherwise, and drawing one of those here fails. */
    internal fun ask(ctx: Context, v: Video) = coil3.request.ImageRequest.Builder(ctx).data(v.image).size(300, 300).allowHardware(false).build()
    internal fun plain(b: Bitmap): Bitmap = if (b.config == Bitmap.Config.ARGB_8888) b else b.copy(Bitmap.Config.ARGB_8888, false)

    fun sendText(ctx: Context, v: Video, lines: List<String>) {
        val i = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, lines.joinToString("\n") + "\n\n" + listOf(v.title, v.channel).filter { it.isNotBlank() }.joinToString(", "))
        runCatching { ctx.startActivity(android.content.Intent.createChooser(i, "Share lyrics").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    /** False when it couldn't be handed on. */
    suspend fun send(ctx: Context, b: Bitmap): Boolean = runCatching {
        val f = withContext(Dispatchers.IO) { File(ctx.cacheDir, "shared").apply { mkdirs() }.let { d -> File(d, "lyrics.png").also { f -> f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } } } }
        val uri = androidx.core.content.FileProvider.getUriForFile(ctx, "com.keval.vids.files", f)
        val i = android.content.Intent(android.content.Intent.ACTION_SEND).setType("image/png").putExtra(android.content.Intent.EXTRA_STREAM, uri).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = android.content.ClipData.newRawUri("", uri) }
        ctx.startActivity(android.content.Intent.createChooser(i, "Share lyrics").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    }.isSuccess
}

// ---- Drive mode ----------------------------------------------------------------------------------

/** Very large buttons and few words, for a phone in a holder: a swipe changes the song, and the microphone finds one. */
@Composable
internal fun DriveMode(host: Host, onClose: () -> Unit) {
    val app = VidsApp.app
    val player = app.player
    val video by player.video.collectAsState()
    val up by player.upNext.collectAsState()
    val playing by player.playing.collectAsState()
    val loading by player.loading.collectAsState()
    val error by player.error.collectAsState()
    val data by app.library.data.collectAsState()
    val v = video.takeIf { up.song }
    val act = LocalContext.current as? com.keval.vids.AppActivity
    BackHandler { onClose() }
    StayOn()
    fun start() { val s = data.songs.take(30); if (v != null) player.toggle() else if (s.isNotEmpty()) player.openSong(s[0], s, "Listen again") }
    var pulled by remember { mutableFloatStateOf(0f) }
    BoxWithConstraints(
        Modifier.fillMaxSize().background(Color.Black).aura(v?.image, reach = 1f).pointerInput(Unit) {
            detectHorizontalDragGestures(onDragEnd = { if (kotlin.math.abs(pulled) > size.width * 0.18f) { if (pulled < 0) player.next() else player.back() }; pulled = 0f }) { c, dx -> c.consume(); pulled += dx }
        }.statusBarsPadding().navigationBarsPadding(),
    ) {
        val low = maxHeight < 480.dp
        val big: Dp = if (low) 104.dp else 148.dp
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().height(64.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Drive mode", style = Type.button.copy(fontSize = 17.sp), color = V.ink2, modifier = Modifier.weight(1f))
                Box(Modifier.size(60.dp).press(to = 0.88f, onClick = onClose).clip(CircleShape).background(V.chip), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Close, "Leave drive mode", tint = V.ink, modifier = Modifier.size(32.dp)) }
            }
            Spacer(Modifier.weight(1f))
            if (!low && v != null) SongCover(v, Modifier.size(190.dp), 34.dp)
            Text(error?.takeIf { it != "retry" } ?: v?.title?.ifBlank { "Loading" } ?: if (data.songs.isEmpty()) "Say what you want to hear" else "Ready when you are", style = Type.header.copy(fontSize = 32.sp, lineHeight = 38.sp), color = V.ink, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 20.dp))
            Text(v?.channel.orEmpty(), style = Type.header.copy(fontSize = 21.sp, lineHeight = 27.sp), color = V.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth().widthIn(max = 620.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                DriveKey(Icons.Rounded.SkipPrevious, "Previous song", 88.dp) { player.back() }
                Box(Modifier.size(big).press(to = 0.92f) { start() }.clip(CircleShape).background(V.on), contentAlignment = Alignment.Center) {
                    if (loading) CircularProgressIndicator(color = V.onInk, modifier = Modifier.size(54.dp)) else PlayPauseIcon(playing, V.onInk, Modifier.size(big * 0.55f))
                }
                DriveKey(Icons.Rounded.SkipNext, "Next song", 88.dp) { player.next() }
            }
            Spacer(Modifier.weight(if (low) 0.4f else 0.8f))
            Row(Modifier.fillMaxWidth().widthIn(max = 620.dp).padding(bottom = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally)) {
                DriveWide(Icons.Rounded.Mic, "Say a song", Modifier.weight(1.4f)) { host.voiceSearch { said -> if (act != null) act.driveAsk(said) } }
                if (v != null && !v.local) data.likes(v.id).let { on -> DriveWide(if (on) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp, if (on) "Liked" else "Like", Modifier.weight(1f)) { app.library.toggleLiked(v, song = true) } }
            }
        }
    }
}

@Composable
private fun DriveKey(icon: ImageVector, label: String, size: Dp, onClick: () -> Unit) = Box(Modifier.size(size).press(to = 0.88f, onClick = onClick).clip(CircleShape).background(V.chip), contentAlignment = Alignment.Center) { Icon(icon, label, tint = V.ink, modifier = Modifier.size(size * 0.62f)) }

@Composable
private fun DriveWide(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) = Row(modifier.press(onClick = onClick).height(76.dp).clip(RoundedCornerShape(26.dp)).background(V.chip), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
    Icon(icon, null, tint = V.ink, modifier = Modifier.size(32.dp)); Text(label, style = Type.button.copy(fontSize = 19.sp), color = V.ink, maxLines = 1, modifier = Modifier.padding(start = 12.dp))
}

// ---- Songs on this device ------------------------------------------------------------------------

@Composable
fun OnPhoneScreen(nav: Nav) {
    val ctx = LocalContext.current
    var may by remember { mutableStateOf(LocalSongs.allowed(ctx)) }
    var asked by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { may = it; asked = true }
    var songs by remember { mutableStateOf<List<Video>?>(null) }
    LaunchedEffect(may) { if (may) songs = withContext(Dispatchers.IO) { runCatching { LocalSongs.all(ctx) }.getOrDefault(emptyList()) } }
    var menu by remember { mutableStateOf<Video?>(null) }
    Column(Modifier.fillMaxSize()) {
        TopBar("Songs on this device", onBack = { nav.pop() })
        val s = songs
        when {
            !may -> Column(Modifier.fillMaxWidth().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Outlined.PhoneAndroid, null, tint = V.ink2, modifier = Modifier.size(44.dp))
                Text("Play the music files on this device", style = Type.header, color = V.ink, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 16.dp))
                Text("$APP_NAME needs your permission to see them. They stay here and nothing about them is sent to YouTube.", style = Type.body, color = V.ink2, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp, bottom = 20.dp))
                Box(Modifier.press {
                    // Said no twice, Android doesn't ask again: then only its settings help.
                    if (asked && (ctx as? android.app.Activity)?.shouldShowRequestPermissionRationale(LocalSongs.permission) == false)
                        runCatching { ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", ctx.packageName, null))) }
                    else ask.launch(LocalSongs.permission)
                }.height(46.dp).clip(RoundedCornerShape(50)).background(V.on).padding(horizontal = 26.dp), contentAlignment = Alignment.Center) { Text(if (asked) "Open Android's settings" else "Allow", style = Type.button, color = V.onInk) }
            }
            s == null -> Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = V.ink2, strokeWidth = 2.dp, modifier = Modifier.size(28.dp)) }
            s.isEmpty() -> EmptyBox("No songs here", "Music files you save on this device show up here.")
            else -> LazyColumn(Modifier.weight(1f)) {
                item {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf(Triple(Icons.Rounded.PlayArrow, "Play", s), Triple(Icons.Rounded.Shuffle, "Shuffle", null)).forEach { (i, t, l) ->
                            Row(Modifier.weight(1f).press { val q = l ?: s.shuffled(); nav.openSong(q[0], q, HERE) }.height(46.dp).clip(RoundedCornerShape(50)).background(if (l != null) V.on else V.chip), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                                val ink = if (l != null) V.onInk else V.ink
                                Icon(i, null, tint = ink, modifier = Modifier.size(21.dp)); Text(t, style = Type.button, color = ink, modifier = Modifier.padding(start = 7.dp))
                            }
                        }
                    }
                }
                items(s, key = { it.id }) { v -> SongRow(v, onClick = { nav.openSong(v, s, HERE) }, onMore = { menu = v }) }
                item { DockRoom() }
            }
        }
    }
    menu?.let { SongMenu(it, nav) { menu = null } }
}
private const val HERE = "On this device"

// ---- Podcasts ------------------------------------------------------------------------------------

@Composable
fun PodcastsScreen(nav: Nav) {
    val scope = LocalPageScope.current
    val pager = keep("podcasts") { Pager(scope, { s: MusicShelf -> s.title }) { Feed(VidsApp.app.songs.catalog.podcasts().shelves.filter { it.title != "Start exploring" || it.items.size > 2 }) } }
    LaunchedEffect(Unit) { pager.ensure() }
    Column(Modifier.fillMaxSize()) {
        TopBar("Podcasts", onBack = { nav.pop() }) { SearchAction(nav) }
        LazyColumn(Modifier.weight(1f)) {
            pager.items.forEach { s ->
                val shows = s.items.filterIsInstance<MusicItem.Group>()
                item(key = "t" + s.title) { Text(s.title, style = Type.header, color = V.ink, modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 10.dp)) }
                if (shows.isNotEmpty()) item(key = "s" + s.title) {
                    androidx.compose.foundation.lazy.LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) { items(shows, key = { it.key }) { g -> MusicCard(g, 148.dp) { nav.openMusic(g) } } }
                }
                items(s.items.filterIsInstance<MusicItem.Song>().take(8), key = { s.title + it.key }) { e -> EpisodeRow(e, nav) }
            }
            item { if (pager.loading) MusicSkeleton() else if (pager.items.isEmpty()) ErrorBox(pager.error ?: "YouTube Music has no podcasts for you right now.", onRetry = { pager.load() }) }
            item { DockRoom() }
        }
    }
}

/** An episode; it opens like a song, with only its sound, and stops where the list ends. */
@Composable
internal fun EpisodeRow(e: MusicItem.Song, nav: Nav, by: String = "") {
    val v = e.video.copy(channel = e.video.channel.ifBlank { by })
    Row(Modifier.fillMaxWidth().press(to = 0.98f) { nav.openSong(v) }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        coil3.compose.AsyncImage(v.image, null, contentScale = ContentScale.Crop, modifier = Modifier.size(104.dp, 59.dp).clip(RoundedCornerShape(10.dp)).background(V.chip))
        Column(Modifier.weight(1f).padding(start = 13.dp)) {
            Text(v.title, style = Type.rowTitle, color = V.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (e.plays.isNotBlank()) Text(e.plays, style = Type.meta, color = V.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

// ---- Your year -----------------------------------------------------------------------------------

@Composable
fun YearScreen(year: String, nav: Nav) {
    val app = VidsApp.app
    remember { app.months }
    val all by app.heardMonths.collectAsState()
    val m = remember(all, year) { Month.year(all, year)?.takeIf { it.top.isNotEmpty() } }
    var menu by remember { mutableStateOf<Video?>(null) }
    Column(Modifier.fillMaxSize()) {
        TopBar("Your $year in music", onBack = { nav.pop() })
        if (m == null) EmptyBox("Your $year starts now", "Listen to songs, and what you heard most this year adds up here. It's counted on this device only.")
        else LazyColumn(Modifier.weight(1f)) {
            item {
                Column(Modifier.padding(horizontal = 16.dp).widthIn(max = 640.dp).fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(Brush.linearGradient(listOf(Color(0xFF123B8C), Color(0xFF7A35E8), Color(0xFFF2468E)))).padding(22.dp)) {
                    Text("You listened for", style = Type.meta, color = Color(0xCCFFFFFF))
                    Text(span(m.minutes), style = Type.header.copy(fontSize = 38.sp, lineHeight = 44.sp), color = Color.White)
                    Text("${m.top.size.let { if (it == 1) "1 song" else "$it songs" }} by ${m.singers.size.let { if (it == 1) "1 singer" else "$it singers" }}", style = Type.button, color = Color.White, modifier = Modifier.padding(top = 4.dp))
                    m.singers.firstOrNull()?.let { (n, _) -> Text("Most of all: $n", style = Type.button, color = Color.White, modifier = Modifier.padding(top = 2.dp)) }
                    val busy = all.filter { it.key.startsWith("$year-") }.maxByOrNull { it.minutes }
                    if (busy != null) Text("Your busiest month was ${monthName(busy.key)}", style = Type.meta, color = Color(0xCCFFFFFF), modifier = Modifier.padding(top = 10.dp))
                }
            }
            tops(m, "Your $year", nav) { menu = it }
            item { Text("Counted on this device only, since version 1.0.122.", style = Type.meta, color = V.ink2, modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) }
            item { DockRoom() }
        }
    }
    menu?.let { SongMenu(it, nav) { menu = null } }
}
