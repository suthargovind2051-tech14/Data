package com.cricketcoach.app.ui.screens

import android.content.Context
import android.content.Intent
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.os.SystemClock
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import com.cricketcoach.app.R
import com.cricketcoach.app.analytics.Analytics
import com.cricketcoach.app.ui.components.*
import com.cricketcoach.app.ui.theme.LocalPal
import com.cricketcoach.app.ui.theme.Type
import com.cricketcoach.app.video.*
import com.cricketcoach.core.BallEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs

/** plays one clip round and round at a chosen speed, and stops on any picture you ask for */
class ClipMachine(private val clip: Clip) {
    private var mp: MediaPlayer? = null; private var ready = false; private var want = -1; private var busy = false
    var playing by mutableStateOf(true); private set
    var at by mutableIntStateOf(clip.inMs); private set
    var broken by mutableStateOf(false); private set
    var speed = 1f; set(v) { field = v; if (ready && playing) go() }
    fun show(s: Surface) { stop(); try { mp = MediaPlayer().apply { setDataSource(clip.file.path); setSurface(s); setVolume(0f, 0f)
        setOnPreparedListener { ready = true; seek(clip.inMs); if (playing) go() }; setOnSeekCompleteListener { busy = false; if (want >= 0) { val w = want; want = -1; seek(w) } }
        setOnCompletionListener { if (playing) { seek(clip.inMs); go() } }; setOnErrorListener { _, _, _ -> broken = true; true }; prepareAsync() } } catch (e: Exception) { broken = true } }
    fun stop() { ready = false; busy = false; runCatching { mp?.release() }; mp = null }
    private fun go() { runCatching { mp?.let { it.playbackParams = it.playbackParams.setSpeed(speed) }; mp?.start() }.onFailure { runCatching { mp?.start() } } }
    private fun seek(ms: Int) { if (!ready) return; if (busy) { want = ms; return }; busy = true; runCatching { mp?.seekTo(ms.toLong(), MediaPlayer.SEEK_CLOSEST) }.onFailure { busy = false } }
    fun toggle() { playing = !playing; if (!ready) return; if (playing) { if (at >= clip.lenMs - 60) seek(clip.inMs); go() } else runCatching { mp?.pause() } }
    fun to(ms: Int) { if (playing) { playing = false; runCatching { mp?.pause() } }; at = ms.coerceIn(clip.inMs, clip.lenMs); seek(at) }
    fun tick() { if (ready && playing) at = runCatching { mp?.currentPosition ?: at }.getOrDefault(at).coerceIn(clip.inMs, clip.lenMs) }
}

@Composable
fun ClipPlayer(c: Clip, e: BallEvent, modifier: Modifier = Modifier) {
    val p = LocalPal.current; val ctx = LocalContext.current; val scope = rememberCoroutineScope(); val m = remember(c.id) { ClipMachine(c) }; var kept by remember(c.id) { mutableStateOf(c.keep) }; var sure by remember(c.id) { mutableStateOf(false) }; var making by remember { mutableStateOf(false) }; var note by remember(c.id) { mutableStateOf<String?>(null) }
    // slow is as slow as this clip stays smooth: a quarter for 120 pictures a second, half for 60 and less
    val slow = if (c.fps >= 100) .25f else .5f; var sp by remember(c.id) { mutableIntStateOf(0) }; LaunchedEffect(sp) { m.speed = listOf(slow, slow / 2, 1f)[sp] }
    LaunchedEffect(m) { while (isActive) withFrameMillis { m.tick() } }; DisposableEffect(m) { onDispose { m.stop() } }
    val (w, h) = c.upright; val tone = p.of(e.timing()); val bat = e.kind == BallEvent.Kind.BAT
    Column(modifier) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box((if (h > w) Modifier.height(560.dp).aspectRatio(w / h.toFloat(), true) else Modifier.fillMaxWidth().aspectRatio(w / h.toFloat())).clip(RoundedCornerShape(22.dp)).background(Color.Black).clickable(role = Role.Button, onClickLabel = if (m.playing) "Pause" else "Play") { m.toggle() }) {
                AndroidView({ x -> TextureView(x).apply { surfaceTextureListener = object : TextureView.SurfaceTextureListener { var s: Surface? = null
                    override fun onSurfaceTextureAvailable(t: SurfaceTexture, w: Int, h: Int) { s = Surface(t).also(m::show) }
                    override fun onSurfaceTextureDestroyed(t: SurfaceTexture): Boolean { m.stop(); s?.release(); return true }
                    override fun onSurfaceTextureSizeChanged(t: SurfaceTexture, w: Int, h: Int) {}; override fun onSurfaceTextureUpdated(t: SurfaceTexture) {} } } }, Modifier.fillMaxSize())
                Row(Modifier.align(Alignment.TopStart).padding(12.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xD90B0B0D)).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { if (bat) { Box(Modifier.size(9.dp).clip(CircleShape).background(tone)); Spacer(Modifier.width(8.dp)) }; Text(clipTitle(e), style = Type.strong(15), color = Color(0xFFF5F5F7)) }
                if (!m.playing) Canvas(Modifier.align(Alignment.Center).size(64.dp)) { drawCircle(Color(0xB30B0B0D)); val s = size.width; drawPath(Path().apply { moveTo(s * .4f, s * .3f); lineTo(s * .72f, s * .5f); lineTo(s * .4f, s * .7f); close() }, Color(0xFFF5F5F7)) }
                if (m.broken) Text("This clip can't be played", style = Type.strong(15), color = Color(0xFFF5F5F7), modifier = Modifier.align(Alignment.Center))
            }
        }
        // drag along it to stop on any picture; the mark is where the watch felt the ball
        val span = (c.lenMs - c.inMs).coerceAtLeast(1); fun ms(x: Float, wide: Int) = c.inMs + (x / wide * span).toInt()
        Canvas(Modifier.padding(top = 10.dp).fillMaxWidth().height(44.dp).semantics { contentDescription = "Drag to move through the clip" }.pointerInput(c.id) { detectTapGestures { m.to(ms(it.x, size.width)) } }.pointerInput(c.id) { detectHorizontalDragGestures { ch, _ -> ch.consume(); m.to(ms(ch.position.x, size.width)) } }) {
            val y = size.height / 2; val hh = 6.dp.toPx(); fun x(t: Int) = size.width * ((t - c.inMs) / span.toFloat()).coerceIn(0f, 1f)
            drawRoundRect(p.tr, Offset(0f, y - hh / 2), Size(size.width, hh), CornerRadius(hh)); drawRoundRect(p.act, Offset(0f, y - hh / 2), Size(x(m.at), hh), CornerRadius(hh)); val z = x(c.hitMs); drawRoundRect(if (bat) tone else p.leather, Offset(z - 2.dp.toPx(), y - 14.dp.toPx()), Size(4.dp.toPx(), 28.dp.toPx()), CornerRadius(4.dp.toPx())); drawCircle(p.act, 10.dp.toPx(), Offset(x(m.at).coerceIn(10.dp.toPx(), size.width - 10.dp.toPx()), y))
        }
        val d = m.at - c.hitMs; Text(if (abs(d) < 20) (if (bat) "Bat on ball" else "Arm comes over") else "%.2f s %s".format(abs(d) / 1000f, if (d < 0) "before" else "after"), style = Type.text(14), color = p.mu)
        Choice(listOf(if (slow == .25f) "¼ speed" else "½ speed", if (slow == .25f) "⅛ speed" else "¼ speed", "Normal"), sp, Modifier.padding(top = 8.dp)) { sp = it; if (!m.playing) m.toggle() }
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Btn(if (making) "Making it…" else "Share", Modifier.weight(1.2f)) { if (!making) { making = true; note = null; scope.launch { val f = withContext(Dispatchers.IO) { runCatching { shareClip(ctx, c, e, tone.toArgb()) }.getOrNull() }; making = false; if (f == null) note = "The slow-motion copy couldn't be made, so this is the clip as it was filmed."; shareFile(ctx, f ?: withContext(Dispatchers.IO) { c.file.copyTo(shareFileFor(ctx, "cricket-ball.mp4"), true) }, "video/mp4") } } }
            Btn(if (kept) "Kept" else "Keep", Modifier.weight(1f), if (kept) p.willow else p.sf, if (kept) p.ink else p.tx) { kept = !kept; ClipStore.of(ctx).keep(c.id, kept) }
            Btn(if (sure) "Sure?" else "Delete", Modifier.weight(1f), p.sf, p.late) { if (!sure) sure = true else { m.stop(); ClipStore.of(ctx).delete(c.id); Film.changes.update { it + 1 } } }
        }
        note?.let { Text(it, style = Type.text(14), color = p.mu, modifier = Modifier.padding(top = 8.dp)) }
        Text("${c.fps} pictures a second. The mark is where the watch felt the ball; it can be about a tenth of a second off. " + if (kept) "Kept until you delete it." else "Deleted by itself after ${ClipStore.DAYS} days unless you keep it.", style = Type.text(13), color = p.mu, modifier = Modifier.padding(top = 8.dp))
    }
}

/** "Pull, late" */
fun clipTitle(e: BallEvent) = if (e.kind == BallEvent.Kind.BAT) Analytics.label(e.shot) + ", " + Analytics.verdict(e.timing()).lowercase() else e.length?.let { lengthLabel(it) + if (it == BallEvent.Length.YORKER) "" else " length" } ?: "Bowled"

fun shareFileFor(ctx: Context, name: String) = File(File(ctx.cacheDir, "share").apply { mkdirs() }, name)
fun shareFile(ctx: Context, f: File, type: String) { val u = FileProvider.getUriForFile(ctx, ctx.packageName + ".share", f); ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, u).apply { clipData = android.content.ClipData.newRawUri("", u) }.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
private fun shareClip(ctx: Context, c: Clip, e: BallEvent, tone: Int): File { val out = shareFileFor(ctx, "cricket-" + (if (e.kind == BallEvent.Kind.BAT) Analytics.label(e.shot).lowercase().replace(' ', '-') else "ball") + ".mp4"); out.delete()
    val note = if (e.kind == BallEvent.Kind.BAT) "Bat about %.0f km/h · Cricket Coach".format(e.batSpeedKmh) else "Cricket Coach"
    SlowClip.make(c, clipTitle(e), note, tone, ResourcesCompat.getFont(ctx, R.font.archivo_wide)!!, ResourcesCompat.getFont(ctx, R.font.archivo_semibold)!!, out); return out }
