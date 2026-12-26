package com.keval.vids.ui

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.VisibilityOff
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Size
import coil3.toBitmap
import com.keval.music.core.vids.Glances
import com.keval.vids.VidsApp

/** Puts what follows over a place on a line, [frac] of the way, inside its ends. */
internal fun Modifier.along(frac: Float) = layout { m, c ->
    val p = m.measure(c.copy(minWidth = 0))
    val x = (c.maxWidth * frac.coerceIn(0f, 1f) - p.width / 2f).toInt().coerceIn(0, (c.maxWidth - p.width).coerceAtLeast(0))
    layout(c.maxWidth, p.height) { p.placeRelative(x, 0) }
}

internal suspend fun glanceSheet(context: Context, url: String): android.graphics.Bitmap? {
    val ask = ImageRequest.Builder(context).data(url).size(Size.ORIGINAL).allowHardware(false).build()
    return (SingletonImageLoader.get(context).execute(ask) as? SuccessResult)?.image?.toBitmap()
}
private suspend fun sheet(context: Context, url: String): ImageBitmap? = glanceSheet(context, url)?.asImageBitmap()

/** The picture at [ms] with its time, while you look for a place in the video. Only the time when YouTube has no pictures. */
@Composable
internal fun Glance(glances: Glances?, ms: Long, time: String, width: Dp, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val at = glances?.at(ms)
    // The sheet before stays until the next one is there, so nothing blinks.
    var shown by remember(glances) { mutableStateOf<Pair<Glances.At, ImageBitmap>?>(null) }
    val sheets = remember(glances) { HashMap<String, ImageBitmap>() }
    LaunchedEffect(at) {
        if (at == null) return@LaunchedEffect
        val b = sheets[at.sheet] ?: sheet(ctx, at.sheet)?.also { if (sheets.size > 3) sheets.clear(); sheets[at.sheet] = it } ?: return@LaunchedEffect
        shown = at to b
    }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        if (glances != null) {
            val tall = width * glances.height / glances.width
            val shape = RoundedCornerShape(10.dp)
            Canvas(Modifier.size(width, tall).clip(shape).background(Color(0xFF1C1C1E)).border(1.5.dp, Color(0xE6FFFFFF), shape)) {
                val (a, b) = shown ?: return@Canvas
                // The last sheet may be cut short.
                if (a.x + glances.width <= b.width && a.y + glances.height <= b.height)
                    drawImage(b, IntOffset(a.x, a.y), IntSize(glances.width, glances.height), IntOffset.Zero, IntSize(size.width.toInt(), size.height.toInt()))
            }
        }
        Text(time, color = Color.White, style = Type.button.copy(fontWeight = FontWeight.Bold), modifier = Modifier.padding(top = 5.dp).clip(RoundedCornerShape(7.dp)).background(Color(0xB3000000)).padding(horizontal = 8.dp, vertical = 2.dp))
    }
}

/** After a sponsor part was jumped over: a few seconds to go back. */
@Composable
internal fun SponsorSkipped(modifier: Modifier, big: Boolean = false) {
    val player = VidsApp.app.player
    val jumped by player.jumped.collectAsState()
    AnimatedVisibility(jumped != null, enter = fadeIn(tween(160)), exit = fadeOut(tween(220)), modifier = modifier) {
        Row(Modifier.clip(RoundedCornerShape(50)).background(Color(0xD9000000)).padding(start = 16.dp, end = if (big) 16.dp else 5.dp).height(if (big) 48.dp else 40.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (big) "Sponsor part skipped. Press left to go back" else "Sponsor part skipped", color = Color.White, style = if (big) Type.button.copy(fontSize = 17.sp) else Type.meta.copy(fontWeight = FontWeight.Medium))
            if (!big) Text("Undo", color = Color.Black, style = Type.button, modifier = Modifier.padding(start = 12.dp).clip(RoundedCornerShape(50)).background(Color.White).clickable { player.undoSkip() }.padding(horizontal = 14.dp, vertical = 6.dp))
        }
    }
}

/** Always to be seen while private mode is on, unless the ghost says so already. */
@Composable
internal fun PrivateSign(modifier: Modifier, tv: Boolean = false) {
    val on = VidsApp.app.settings.private
    Row(modifier.clip(RoundedCornerShape(50)).background(V.on).padding(start = 13.dp, end = if (tv) 15.dp else 5.dp).height(34.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.VisibilityOff, null, tint = V.onInk, modifier = Modifier.size(19.dp))
        Text("Private mode", style = Type.button, color = V.onInk, modifier = Modifier.padding(start = 7.dp))
        if (!tv) Text("Turn off", style = Type.button, color = V.on, modifier = Modifier.padding(start = 11.dp).clip(RoundedCornerShape(50)).background(V.onInk).clickable { on.value = false }.padding(horizontal = 11.dp, vertical = 4.dp))
    }
}
