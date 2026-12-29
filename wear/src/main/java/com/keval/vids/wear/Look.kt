package com.keval.vids.wear

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.keval.music.core.Track
import com.keval.music.core.vids.Video
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The phone app's colours: near-black pages that take the colours of the cover, white words, red for videos. */
object C {
    val bg = Color(0xFF0B0A0D)
    val ink = Color(0xFFFAF8FB)
    val ink2 = Color(0xC4FFFFFF)
    val chip = Color(0x24FFFFFF)
    val row = Color(0x1FFFFFFF)
    val red = Color(0xFFFF0033)
    val video = Brush.linearGradient(listOf(Color(0xFFE0102E), Color(0xFFF04A2E)))
    val music = Brush.linearGradient(listOf(Color(0xFFB04BFF), Color(0xFFFF4F9A)))
    /** While the cover isn't there yet. */
    val plain = Color(0xFF6A3A72)
}

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
val Sans = FontFamily(listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold).map { w -> Font(R.font.instrument_sans, w, variationSettings = FontVariation.Settings(FontVariation.weight(w.weight))) })

@Composable
fun Words(text: String, size: TextUnit, modifier: Modifier = Modifier, color: Color = C.ink, weight: FontWeight = FontWeight.Normal, lines: Int = 1, align: TextAlign = TextAlign.Start, line: Float = 1.2f) =
    BasicText(text, modifier, TextStyle(color = color, fontSize = size, fontWeight = weight, fontFamily = Sans, textAlign = align, lineHeight = size * line), maxLines = lines, overflow = TextOverflow.Ellipsis)

@Composable
fun Icon(i: ImageVector, size: Int, modifier: Modifier = Modifier, color: Color = C.ink) = androidx.compose.foundation.Image(i, null, modifier.size(size.dp), colorFilter = ColorFilter.tint(color))

/** A button: it gives a little under your finger. */
fun Modifier.press(label: String? = null, state: String? = null, onClick: () -> Unit): Modifier = composed {
    val from = remember { MutableInteractionSource() }
    val down by from.collectIsPressedAsState()
    val s by animateFloatAsState(if (down) .94f else 1f, label = "press")
    graphicsLayer { scaleX = s; scaleY = s }
        .semantics { if (label != null) contentDescription = label; if (state != null) stateDescription = state }
        .clickable(from, null, role = Role.Button, onClick = onClick)
}

/** Colours from the covers, worked out once each from a few dots. */
object Tints {
    private val known = LruCache<String, Color>(60)
    fun of(b: Bitmap): Color {
        val s = Bitmap.createScaledBitmap(b, 12, 12, true)
        var r = 0f; var g = 0f; var l = 0f; var n = 0f
        val hsv = FloatArray(3)
        for (x in 0 until 12) for (y in 0 until 12) {
            val p = s.getPixel(x, y)
            android.graphics.Color.colorToHSV(p, hsv)
            val w = .04f + hsv[1] * hsv[2]
            r += android.graphics.Color.red(p) * w; g += android.graphics.Color.green(p) * w; l += android.graphics.Color.blue(p) * w; n += w
        }
        android.graphics.Color.RGBToHSV((r / n).toInt(), (g / n).toInt(), (l / n).toInt(), hsv)
        // Neither too pale for white words nor too dark to be a colour.
        hsv[1] = (hsv[1] * 1.15f).coerceAtMost(.78f); hsv[2] = hsv[2].coerceIn(.34f, .62f)
        return Color(android.graphics.Color.HSVToColor(hsv))
    }
    fun ready(url: String?): Color? = url?.let { known.get(it) }
    suspend fun load(c: android.content.Context, url: String): Color? = ready(url) ?: withContext(Dispatchers.IO) {
        val r = SingletonImageLoader.get(c).execute(ImageRequest.Builder(c).data(url).size(48).allowHardware(false).build())
        (r as? SuccessResult)?.image?.toBitmap()?.let(::of)?.also { known.put(url, it) }
    }
}

/** A cover small enough for a watch. */
fun Video.cover(px: Int): String = if (thumb.startsWith(Store.NO_ART)) "" else if (thumb.isBlank() || "ytimg.com" in thumb) "https://i.ytimg.com/vi/$id/mqdefault.jpg" else if (thumb.startsWith("http")) Track.sized(thumb, px) else thumb

@Composable
fun rememberTint(v: Video?): Color {
    val c = LocalContext.current
    val url = v?.cover(120)?.ifBlank { null }
    var tint by remember { mutableStateOf(Tints.ready(url) ?: C.plain) }
    LaunchedEffect(url) { tint = if (url == null) C.plain else Tints.load(c, url) ?: C.plain }
    return tint
}
fun light(c: Color) = lerp(c, Color.White, .6f)

/** The page's light: the cover's colour from above, fading to black. */
fun Modifier.aura(c: Color): Modifier = drawBehind {
    drawRect(Brush.verticalGradient(0f to lerp(C.bg, c, .55f), .92f to C.bg))
    val r = size.width * .75f
    scale(1f, .8f, Offset(size.width / 2, size.height * .12f)) {
        drawRect(Brush.radialGradient(listOf(c, c.copy(alpha = 0f)), Offset(size.width / 2, size.height * .12f), r), Offset(0f, -size.height), Size(size.width, size.height * 3))
    }
}

@Composable
fun Cover(v: Video, size: Int, modifier: Modifier = Modifier, shape: Shape = CircleShape) {
    Box(modifier.size(size.dp).clip(shape).background(C.chip), Alignment.Center) {
        val url = v.cover(size * 3)
        if (url.isBlank()) Icon(Icons.Rounded.MusicNote, size / 2) else AsyncImage(url, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
    }
}

/** One line of a list: a picture or a sign, a name and what belongs to it. */
@Composable
fun Line(title: String, sub: String = "", modifier: Modifier = Modifier, icon: ImageVector? = null, video: Video? = null, wide: Boolean = false, on: Boolean = false, tint: Color? = null, state: String? = null, live: Boolean = false, onClick: () -> Unit) {
    val back = if (on) Brush.linearGradient(listOf(Color.White, Color.White)) else if (tint != null) Brush.linearGradient(listOf(lerp(tint, Color.White, .07f), lerp(tint, Color.Black, .4f))) else Brush.linearGradient(listOf(C.row, C.row))
    val ink = if (on) C.bg else C.ink
    val centre = icon == null && video == null
    Row(
        modifier.fillMaxWidth().press(state = state, onClick = onClick).clip(RoundedCornerShape(26.dp)).background(back).defaultMinSize(minHeight = 52.dp).padding(start = if (centre) 14.dp else 8.dp, end = if (centre) 14.dp else 12.dp, top = 6.dp, bottom = 6.dp),
        horizontalArrangement = if (centre) Arrangement.Center else Arrangement.Start, verticalAlignment = Alignment.CenterVertically,
    ) {
        if (video != null) Cover(video, 38, shape = if (wide) RoundedCornerShape(9.dp) else CircleShape)
        else if (icon != null) Box(Modifier.size(38.dp).clip(CircleShape).background(if (on) C.bg.copy(alpha = .1f) else C.chip), Alignment.Center) { Icon(icon, 21, color = ink) }
        Column((if (centre) Modifier else Modifier.weight(1f)).padding(start = if (centre) 0.dp else 9.dp), horizontalAlignment = if (centre) Alignment.CenterHorizontally else Alignment.Start) {
            Words(title, 15.sp, color = ink, weight = FontWeight.SemiBold, lines = 2, line = 1.15f, align = if (centre) TextAlign.Center else TextAlign.Start)
            if (sub.isNotBlank()) Words(sub, 13.sp, color = if (on) C.bg.copy(alpha = .74f) else Color(0xB8FFFFFF))
        }
        if (live) Bars(Modifier.padding(start = 6.dp))
    }
}

/** The three small bars beside what plays. Still ones: moving them would keep the watch busy. */
@Composable
fun Bars(modifier: Modifier = Modifier) = Row(modifier, Arrangement.spacedBy(2.5.dp), Alignment.Bottom) {
    listOf(9, 15, 6).forEach { h -> Box(Modifier.size(3.dp, h.dp).clip(CircleShape).background(C.ink)) }
}

@Composable
fun Pill(text: String, quiet: Boolean = false, onClick: () -> Unit) =
    Box(Modifier.press(onClick = onClick).clip(CircleShape).background(if (quiet) C.chip else Color.White).defaultMinSize(minWidth = 104.dp, minHeight = 48.dp).padding(horizontal = 18.dp), Alignment.Center) {
        Words(text, 15.sp, color = if (quiet) C.ink else C.bg, weight = FontWeight.SemiBold)
    }
