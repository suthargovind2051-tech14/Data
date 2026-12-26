package com.keval.vids.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.keval.music.core.vids.Month
import com.keval.music.core.vids.SoundShape
import com.keval.music.core.vids.Video
import com.keval.vids.VidsApp
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

private val MIXED = Brush.verticalGradient(listOf(Color(0xFFB04CF5), Color(0xFFF2468E)))

/** The equaliser: ready-made sounds, five sliders of your own, more bass and even loudness. */
@Composable
fun SoundScreen(nav: Nav) {
    val app = VidsApp.app
    val s = app.settings
    val on by s.soundOn.flow.collectAsState()
    val shape = SoundShape.of(s.soundShape.flow.collectAsState().value)
    val own by s.soundOwn.flow.collectAsState()
    val bass by s.soundBass.flow.collectAsState()
    val even by s.soundEven.flow.collectAsState()
    val five = if (shape == SoundShape.OWN) SoundShape.read(own) else shape.five()
    fun again() = app.player.retune()
    /** Touching anything switches it on: nothing would be heard otherwise. */
    fun touch() { if (!s.soundOn.value) s.soundOn.value = true; again() }
    Column(Modifier.fillMaxSize()) {
        TopBar("Equaliser", onBack = { nav.pop() })
        LazyColumn(Modifier.weight(1f)) {
            item { SwitchRow("Equaliser", if (on && !app.player.canTune) "This device has no equaliser, so only the parts it has work" else "Changes the sound of songs. Videos stay as they are", on) { s.soundOn.value = it; again() } }
            item { ChipRow(SoundShape.entries.map { it.label }, shape.label, onSelect = { l -> s.soundShape.value = SoundShape.entries.first { it.label == l }.ordinal; touch() }, modifier = Modifier.padding(top = 10.dp, bottom = 16.dp)) }
            item {
                Row(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 16.dp).glass(28.dp).padding(horizontal = 10.dp, vertical = 18.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    five.forEachIndexed { i, g ->
                        Band(g, on, SoundShape.PITCHES[i]) { new ->
                            // Moving one makes it your own sound, from the one that was chosen.
                            s.soundOwn.value = SoundShape.write(five.toMutableList().also { it[i] = new }); s.soundShape.value = SoundShape.OWN.ordinal; touch()
                        }
                    }
                }
            }
            item {
                Column(Modifier.widthIn(max = 560.dp).padding(horizontal = 18.dp, vertical = 18.dp)) {
                    Row { Text("More bass", style = Type.body.copy(fontSize = 15.sp), color = V.ink, modifier = Modifier.weight(1f)); Text(if (bass == 0) "Off" else "$bass", style = Type.meta, color = V.ink2) }
                    Slider(bass / 100f, { s.soundBass.value = (it * 20).toInt() * 5; touch() }, Modifier.semantics { contentDescription = "More bass" }, colors = SliderDefaults.colors(thumbColor = V.on, activeTrackColor = V.on, inactiveTrackColor = V.chip))
                }
            }
            if (android.os.Build.VERSION.SDK_INT >= 28) item { SwitchRow("Songs equally loud", "Quiet songs come up and loud ones go down", even) { s.soundEven.value = it; touch() } }
            item { DockRoom() }
        }
    }
}

/** One slider, up and down, with its pitch below. */
@Composable
private fun Band(gain: Float, on: Boolean, hz: Int, onSet: (Float) -> Unit) {
    val set by rememberUpdatedState(onSet)
    val most = SoundShape.MOST
    val name = if (hz < 1000) "$hz" else "${hz / 1000}k"
    fun at(y: Float, h: Int) = ((1f - (y / h).coerceIn(0f, 1f)) * 2 * most - most).let { kotlin.math.round(it * 2) / 2f }.let { if (kotlin.math.abs(it) < 0.75f) 0f else it }
    val ink = V.ink; val quiet = V.chip
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(if (gain == 0f) "0" else "%+.0f".format(Locale.US, gain), style = Type.meta, color = V.ink2)
        Canvas(
            Modifier.padding(vertical = 8.dp).size(46.dp, 170.dp)
                .semantics { contentDescription = "$name hertz"; progressBarRangeInfo = ProgressBarRangeInfo(gain, -most..most); setProgress { set(it.coerceIn(-most, most)); true } }
                .pointerInput(Unit) { detectTapGestures { set(at(it.y, size.height)) } }
                .pointerInput(Unit) { detectVerticalDragGestures { c, _ -> c.consume(); set(at(c.position.y, size.height)) } },
        ) {
            val w = 8.dp.toPx(); val x = (size.width - w) / 2; val r = CornerRadius(w / 2)
            val y = size.height * (1f - (gain + most) / (2 * most)); val mid = size.height / 2
            drawRoundRect(quiet, Offset(x, 0f), Size(w, size.height), r)
            val a = if (on) 1f else 0.35f
            drawRoundRect(MIXED, Offset(x, minOf(y, mid)), Size(w, kotlin.math.abs(y - mid).coerceAtLeast(1f)), r, alpha = a)
            drawCircle(ink, 11.dp.toPx(), Offset(size.width / 2, y.coerceIn(11.dp.toPx(), size.height - 11.dp.toPx())), alpha = if (on) 1f else 0.5f)
        }
        Text(name, style = Type.meta, color = V.ink2)
    }
}

internal fun monthName(key: String): String = runCatching { YearMonth.parse(key).month.getDisplayName(TextStyle.FULL, Locale.ENGLISH) }.getOrDefault(key)

/** What you heard in a month: the song and singers you came back to most. */
@Composable
fun MonthScreen(nav: Nav) {
    val app = VidsApp.app
    remember { app.months }
    val all by app.heardMonths.collectAsState()
    val some = all.filter { it.top.isNotEmpty() }
    var key by rememberSaveable { mutableStateOf<String?>(null) }
    val m = some.firstOrNull { it.key == key } ?: some.firstOrNull()
    var menu by remember { mutableStateOf<Video?>(null) }
    Column(Modifier.fillMaxSize()) {
        TopBar(if (m == null) "Your month in music" else "Your ${monthName(m.key)}", onBack = { nav.pop() })
        if (m == null) EmptyBox("Your month starts now", "Listen to songs for half a minute or more, and your top songs and singers show here. It's counted on this device only.")
        else LazyColumn(Modifier.weight(1f)) {
            if (some.size > 1) item { ChipRow(some.map { monthName(it.key) + if (it.key.take(4) != some[0].key.take(4)) " " + it.key.take(4) else "" }, some.indexOf(m).let { i -> monthName(some[i].key) + if (some[i].key.take(4) != some[0].key.take(4)) " " + some[i].key.take(4) else "" }, onSelect = { l -> key = some.firstOrNull { l.startsWith(monthName(it.key)) && (l == monthName(it.key) || l.endsWith(it.key.take(4))) }?.key }, modifier = Modifier.padding(bottom = 14.dp)) }
            item { MonthCard(m, nav) }
            tops(m, "Your ${monthName(m.key)}", nav) { menu = it }
            item { Text("Counted on this device only, from half a minute of a song on.", style = Type.meta, color = V.ink2, modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) }
            item { DockRoom() }
        }
    }
    menu?.let { SongMenu(it, nav) { menu = null } }
}

/** The singers and songs heard most. */
internal fun androidx.compose.foundation.lazy.LazyListScope.tops(m: Month, name: String, nav: Nav, onMenu: (Video) -> Unit) {
    val singers = m.singers.take(5)
    if (singers.isNotEmpty()) {
        item { Text("Top singers", style = Type.header, color = V.ink, modifier = Modifier.padding(start = 18.dp, top = 26.dp, bottom = 10.dp)) }
        item { Column(Modifier.widthIn(max = 640.dp).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) { singers.forEachIndexed { i, (n, ms) -> SingerBar(i + 1, n, ms, singers[0].second) { nav.look(n) } } } }
    }
    val top = m.top.take(25)
    item {
        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 16.dp, top = 28.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Top songs", style = Type.header, color = V.ink, modifier = Modifier.weight(1f))
            Row(Modifier.press { nav.openSong(top[0].video, top.map { it.video }, name) }.height(38.dp).clip(RoundedCornerShape(50)).background(V.on).padding(start = 10.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.PlayArrow, null, tint = V.onInk, modifier = Modifier.size(22.dp)); Text("Play all", style = Type.button, color = V.onInk, modifier = Modifier.padding(start = 3.dp))
            }
        }
    }
    itemsIndexed(top, key = { _, h -> h.video.id }) { i, h ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${i + 1}", style = Type.rowTitle, color = V.ink2, modifier = Modifier.width(40.dp).padding(start = 18.dp))
            SongRow(h.video, onClick = { nav.openSong(h.video, top.map { it.video }, name) }, onMore = { onMenu(h.video) }, modifier = Modifier.weight(1f), note = if (h.times == 1) "once" else "${h.times} times")
        }
    }
}

@Composable
private fun MonthCard(m: Month, nav: Nav) {
    val best = m.top.first()
    Row(Modifier.widthIn(max = 640.dp).padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(Brush.linearGradient(listOf(Color(0xFF7A35E8), Color(0xFFD9387F), Color(0xFFF0683C)))).press(to = 0.98f) { nav.openSong(best.video) }.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
        SongCover(best.video, Modifier.width(118.dp).aspectRatio(1f), 22.dp)
        Column(Modifier.weight(1f).padding(start = 18.dp)) {
            Text("Song of the month", style = Type.meta.copy(fontWeight = Type.button.fontWeight), color = Color(0xCCFFFFFF))
            Text(best.video.title, style = Type.header.copy(fontSize = 23.sp, lineHeight = 27.sp), color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
            Text(best.video.channel, style = Type.meta, color = Color(0xCCFFFFFF), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
            Spacer(Modifier.height(12.dp))
            Text("${span(m.minutes)} · ${m.top.size.let { if (it == 1) "1 song" else "$it songs" }}", style = Type.button, color = Color.White, maxLines = 1)
        }
    }
}

internal fun span(minutes: Long): String = when { minutes < 1 -> "Under a minute"; minutes == 1L -> "1 minute"; minutes < 120 -> "$minutes minutes"; else -> "${minutes / 60} hours" }

@Composable
private fun SingerBar(n: Int, name: String, ms: Long, most: Long, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(46.dp).press(to = 0.98f, onClick = onClick).clip(RoundedCornerShape(16.dp)).background(V.chip)) {
        Box(Modifier.fillMaxWidth((ms.toFloat() / most.coerceAtLeast(1)).coerceIn(0.06f, 1f)).height(46.dp).background(Brush.horizontalGradient(listOf(Color(0x8CB04CF5), Color(0x66F2468E)))))
        Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("$n", style = Type.button, color = V.ink2, modifier = Modifier.width(22.dp))
            Text(name, style = Type.rowTitle, color = V.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text(span(ms / 60_000), style = Type.meta, color = V.ink2)
        }
    }
}
