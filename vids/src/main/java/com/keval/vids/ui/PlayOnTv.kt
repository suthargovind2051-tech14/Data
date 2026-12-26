package com.keval.vids.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.keval.music.core.vids.VidsText
import com.keval.vids.VidsApp
import com.keval.vids.tv.TvRemote
import kotlinx.coroutines.delay

private fun clock(ms: Long): String = VidsText.duration(ms / 1000).ifBlank { "0:00" }

/** Find a TV, type its code the first time, and then the phone is its remote. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TvSheet(onDismiss: () -> Unit) {
    val remote = VidsApp.app.remote
    val state by remote.state.collectAsState()
    DisposableEffect(Unit) { remote.look(); onDispose { remote.stopLooking(); if (!remote.on) remote.giveUp() } }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = V.sheet) {
        Column(Modifier.verticalScroll(rememberScrollState()).fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            when (val s = state) {
                is TvRemote.State.On -> RemotePanel(s.name, onDismiss)
                is TvRemote.State.Code -> CodePanel(s.tv.name)
                is TvRemote.State.Connecting -> { Title("Connecting to ${s.tv.name}"); CircularProgressIndicator(color = V.on, modifier = Modifier.padding(26.dp).size(34.dp)) }
                else -> {
                    val found by remote.found.collectAsState()
                    Title("Play on TV")
                    (s as? TvRemote.State.Failed)?.let { Text(it.why, style = Type.body, color = V.ink, textAlign = TextAlign.Center, modifier = Modifier.padding(bottom = 12.dp)) }
                    found.forEach { t ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).press(to = 0.98f) { remote.connect(t) }.height(62.dp).clip(RoundedCornerShape(18.dp)).background(V.chip).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Tv, null, tint = V.ink, modifier = Modifier.size(26.dp))
                            Text(t.name, style = Type.rowTitle, color = V.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 16.dp))
                        }
                    }
                    if (found.isEmpty()) CircularProgressIndicator(color = V.ink2, strokeWidth = 3.dp, modifier = Modifier.padding(16.dp).size(28.dp))
                    Text(if (found.isEmpty()) "Looking for your TV. Open Duet on it, and use the same Wi-Fi as this phone." else "TVs with Duet open on the same Wi-Fi.", style = Type.meta, color = V.ink2, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 380.dp).padding(top = 10.dp))
                }
            }
        }
    }
}

@Composable
private fun Title(text: String) = Text(text, style = Type.header, color = V.ink, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 2.dp, bottom = 16.dp))

@Composable
private fun CodePanel(tv: String) {
    var typed by remember { mutableStateOf("") }
    val field = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(250); runCatching { field.requestFocus() } }
    Title("Type the code on $tv")
    BasicTextField(
        typed, { t -> typed = t.filter { it.isDigit() }.take(6); if (typed.length == 6) VidsApp.app.remote.typed(typed) },
        singleLine = true, cursorBrush = SolidColor(Color.Transparent), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        modifier = Modifier.focusRequester(field).semantics { contentDescription = "Code on the TV" },
        decorationBox = { _ ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(6) { i ->
                    Box(Modifier.size(46.dp, 58.dp).clip(RoundedCornerShape(14.dp)).background(V.chip).border(if (i == typed.length) 2.dp else 0.dp, if (i == typed.length) V.on else Color.Transparent, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                        Text(typed.getOrNull(i)?.toString().orEmpty(), style = Type.header.copy(fontSize = 25.sp), color = V.ink)
                    }
                }
            }
        },
    )
    Text("Only this once. After that the two know each other.", style = Type.meta, color = V.ink2, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 16.dp))
}

@Composable
private fun RemotePanel(name: String, onDismiss: () -> Unit) {
    val remote = VidsApp.app.remote
    val d by remote.doing.collectAsState()
    val skip = VidsApp.app.settings.skipSec.value
    var pos by remember { mutableLongStateOf(remote.place()) }
    LaunchedEffect(d) { while (true) { pos = remote.place(); delay(250) } }
    Row(Modifier.padding(bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.Tv, null, tint = V.ink2, modifier = Modifier.size(20.dp)); Text("On $name", style = Type.button, color = V.ink2, modifier = Modifier.padding(start = 8.dp))
    }
    val v = d.video
    if (v == null) Text("Pick a video or song here, and it plays on the TV.", style = Type.body, color = V.ink, textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = 26.dp))
    else {
        AsyncImage(v.image, null, contentScale = ContentScale.Crop, modifier = Modifier.size(if (d.song) 190.dp else 300.dp, if (d.song) 190.dp else 169.dp).clip(RoundedCornerShape(if (d.song) 26.dp else 18.dp)).background(V.chip))
        Text(v.title.ifBlank { "Loading" }, style = Type.header.copy(fontSize = 19.sp), color = V.ink, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 16.dp))
        Text(d.problem.ifBlank { v.channel }, style = Type.meta, color = if (d.problem.isBlank()) V.ink2 else V.red, maxLines = 2, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 3.dp))
        if (d.length > 0 && !v.live) {
            SeekBar(pos, d.length, 0, emptyList(), active = true, onSeek = { remote.seek(it); pos = it }, modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(top = 14.dp), track = V.chip, loaded = V.chip)
            Row(Modifier.widthIn(max = 520.dp).fillMaxWidth()) { Text(clock(pos), style = Type.meta, color = V.ink2); Spacer(Modifier.weight(1f)); Text(clock(d.length), style = Type.meta, color = V.ink2) }
        }
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            RemoteKey(Icons.Rounded.SkipPrevious, "Previous", 52.dp) { remote.previous() }
            Skip("-$skip", "Back $skip seconds") { remote.seek(remote.place() - skip * 1000L) }
            Box(Modifier.press(to = 0.9f) { remote.toggle() }.size(72.dp).clip(CircleShape).background(V.on).semantics { contentDescription = if (d.playing) "Pause on TV" else "Play on TV" }, contentAlignment = Alignment.Center) {
                if (d.loading && !d.playing) CircularProgressIndicator(color = V.onInk, strokeWidth = 3.dp, modifier = Modifier.size(28.dp)) else Icon(if (d.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, tint = V.onInk, modifier = Modifier.size(38.dp))
            }
            Skip("+$skip", "Ahead $skip seconds") { remote.seek(remote.place() + skip * 1000L) }
            RemoteKey(Icons.Rounded.SkipNext, "Next", 52.dp) { remote.next() }
        }
    }
    Row(Modifier.padding(top = 22.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (v != null) Way("Play here") { remote.bringBack(); onDismiss() }
        Way("Disconnect") { remote.disconnect(); onDismiss() }
    }
    Text(if (v != null) "Disconnect leaves it playing on the TV." else "", style = Type.meta, color = V.ink2, modifier = Modifier.padding(top = 10.dp))
}

@Composable
private fun Way(text: String, onClick: () -> Unit) = Box(Modifier.press(onClick = onClick).height(44.dp).clip(RoundedCornerShape(50)).background(V.chip).padding(horizontal = 22.dp), contentAlignment = Alignment.Center) { Text(text, style = Type.button, color = V.ink) }

@Composable
private fun RemoteKey(icon: ImageVector, label: String, size: Dp, onClick: () -> Unit) = Box(Modifier.press(to = 0.86f, onClick = onClick).size(size).clip(CircleShape), contentAlignment = Alignment.Center) { Icon(icon, label, tint = V.ink, modifier = Modifier.size(34.dp)) }

@Composable
private fun Skip(text: String, label: String, onClick: () -> Unit) = Box(Modifier.press(to = 0.86f, onClick = onClick).size(50.dp).clip(CircleShape).background(V.chip).semantics { contentDescription = label }, contentAlignment = Alignment.Center) { Text(text, style = Type.button, color = V.ink) }

/** On every page while a TV is connected: what it plays, with pause; a tap opens the remote. */
@Composable
internal fun TvStrip(name: String, onOpen: () -> Unit, modifier: Modifier) {
    val remote = VidsApp.app.remote
    val d by remote.doing.collectAsState()
    Row(modifier.widthIn(max = 420.dp).press(to = 0.98f, onClick = onOpen).height(46.dp).clip(RoundedCornerShape(50)).background(V.on).padding(start = 15.dp, end = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.Tv, null, tint = V.onInk, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f, fill = false).padding(horizontal = 11.dp)) {
            Text(d.video?.title?.ifBlank { null } ?: "Pick something to play", style = Type.button, color = V.onInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("On $name", style = Type.meta.copy(fontSize = 11.5.sp), color = V.onInk.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (d.video != null) Box(Modifier.size(36.dp).clip(CircleShape).background(V.onInk).clickable { remote.toggle() }, contentAlignment = Alignment.Center) { Icon(if (d.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (d.playing) "Pause on TV" else "Play on TV", tint = V.on, modifier = Modifier.size(22.dp)) }
    }
}

/** On the TV: the code a new phone has to type. */
@Composable
internal fun TvCode() {
    val c by VidsApp.app.receiver.code.collectAsState()
    val (code, phone) = c ?: return
    Box(Modifier.fillMaxSize().background(Color(0xE6000000)), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$phone wants to play here", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Text("Type this code on it. If that isn't your phone, do nothing.", color = Color(0xFFCFCFCF), fontSize = 17.sp, modifier = Modifier.padding(top = 8.dp, bottom = 26.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                code.forEachIndexed { i, d ->
                    if (i == 3) Spacer(Modifier.width(14.dp))
                    Box(Modifier.size(72.dp, 92.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xFF2A2A2E)), contentAlignment = Alignment.Center) { Text("$d", color = Color.White, fontSize = 46.sp, fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}
