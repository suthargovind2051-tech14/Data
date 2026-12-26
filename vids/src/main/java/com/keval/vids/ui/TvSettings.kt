package com.keval.vids.ui

import com.keval.music.core.vids.Outbox
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.keval.vids.VidsApp
import com.keval.vids.data.UpdatePhase
import kotlinx.coroutines.delay

private class Choice(val title: String, val sub: String, val options: List<Triple<Int, String, String>>, val selected: Int, val pick: (Int) -> Unit)

private val MODES = listOf(
    Triple(0, "Auto (recommended)", "Adjusts to your screen and connection"),
    Triple(1, "Higher picture quality", "Uses more data"),
    Triple(2, "Data saver", "Lower picture quality"),
)

@Composable
fun TvSettings(nav: Nav, music: Boolean = false) {
    val app = VidsApp.app
    val s = app.settings
    val wifi by s.wifiMode.flow.collectAsState()
    val mobile by s.mobileMode.flow.collectAsState()
    val autoplay by s.autoplay.flow.collectAsState()
    val skip by s.skipSec.flow.collectAsState()
    val layout by s.layout.flow.collectAsState()
    val logo by s.logo.flow.collectAsState()
    val news by s.updateNews.flow.collectAsState()
    val skipSponsors by s.skipSponsors.flow.collectAsState()
    val private by s.private.flow.collectAsState()
    val even by s.videoEven.flow.collectAsState()
    val fromPhone by s.fromPhone.flow.collectAsState()
    val mix by s.musicMix.flow.collectAsState()
    val soundOn by s.soundOn.flow.collectAsState()
    val soundShape by s.soundShape.flow.collectAsState()
    val soundEven by s.soundEven.flow.collectAsState()
    val voice by s.voiceLang.flow.collectAsState()
    val speak by s.speak.flow.collectAsState()
    val ytHistory by s.ytHistory.flow.collectAsState()
    val data by app.library.data.collectAsState()
    val st by app.account.state.collectAsState()
    val update by app.updater.state.collectAsState()
    val version = remember { app.updater.versionName }
    val first = remember { FocusRequester() }
    var choice by remember { mutableStateOf<Choice?>(null) }
    var signOut by remember { mutableStateOf(false) }
    var details by remember { mutableStateOf(false) }
    var reached by remember { mutableStateOf(false) }
    val sent by app.account.sent.collectAsState()
    val scope = LocalTvScope.current
    val theme by s.theme.flow.collectAsState()
    val page = LocalTvPage.current
    var back by remember { mutableStateOf<FocusRequester?>(null) }
    TvFocus(first)
    // Closing a list of choices goes back to the row it came from.
    val channel by app.account.music.state.collectAsState()
    val songHistory by s.musicHistory.flow.collectAsState()
    val songAutoplay by s.musicAutoplay.flow.collectAsState()
    val songsOnly by s.songsOnly.flow.collectAsState()
    val songWords by s.songWords.flow.collectAsState()
    val sound by s.musicWifi.flow.collectAsState()
    val songsSent by app.account.music.sent.collectAsState()
    val ctx = LocalContext.current
    fun closed() { choice = null; signOut = false; details = false; reached = false; val b = back; scope { delay(60); runCatching { b?.requestFocus() } } }

    Row(Modifier.fillMaxSize()) {
        TvPin(200.dp) {
            LazyColumn(Modifier.width(500.dp).fillMaxHeight(), contentPadding = PaddingValues(start = TV_START, bottom = 60.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                item { TvTitle(if (music) "Music settings" else "Settings") }
                item { TvGroup("Account") }
                item {
                    if (st.signedIn) TvSetting("Signed in as ${st.name.ifBlank { "your channel" }}", "Sign out of YouTube here", fr = first) { back = it; signOut = true }
                    else TvSetting("Sign in to YouTube", "See your own suggestions, history and playlists", fr = first) { app.account.requestSignIn() }
                }
                st.error?.let { e -> item { Text(e, color = V.red, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 18.dp)) } }
                if (st.ended) item { TvSetting("Sign in again", "YouTube ended this sign-in") { app.account.requestSignIn() } }
                if (st.error != null && st.details.isNotBlank()) item { TvSetting("What went wrong", "Details you can take a picture of") { back = it; details = true } }
                if (music && st.signedIn) {
                    if (channel.stopped) item { TvSetting("Songs aren't sent to YouTube Music", SONGS_STOPPED) { back = it; choice = Choice("Songs on YouTube Music", SONGS_STOPPED.substringBefore(" Tap"), STOPPED_CHOICES, -1) { n -> if (n == 1) app.account.music.sendAnyway() } } }
                    item { TvSetting("Add to YouTube Music history", "Songs you play here teach YouTube Music your taste", on = songHistory) { s.musicHistory.value = !songHistory } }
                    if (!channel.stopped) item { TvSetting("Your songs on YouTube Music", Outbox.songs(songsSent)) { app.account.music.checkNow() } }
                } else if (st.signedIn) {
                    item { TvSetting("Add to YouTube history", "What you watch and search for here goes into your YouTube history", on = ytHistory) { s.ytHistory.value = !ytHistory } }
                    item { TvSetting("Your videos on YouTube", Outbox.line(sent)) { back = it; reached = true } }
                }
                item { TvGroup("Playing") }
                if (music) {
                    item { TvSetting("Autoplay similar songs", "When your list ends, songs like it go on", on = songAutoplay) { s.musicAutoplay.value = !songAutoplay } }
                    item { TvSetting("Sound quality", SOUND_MODES[sound.coerceIn(0, 2)].second) { back = it; choice = Choice("Sound quality", "", SOUND_MODES, sound) { m -> s.musicWifi.value = m; app.player.soundChanged() } } }
                    item { TvSetting("Mix songs together", if (mix == 0) "Off" else "$mix seconds") { back = it; choice = Choice("Mix songs together", "The end of a song fades into the next one.", MIXES.map { m -> m.copy(third = "") }, mix) { m -> s.musicMix.value = m } } }
                    item { TvSetting("Equaliser", if (soundOn) com.keval.music.core.vids.SoundShape.of(soundShape).label else "Off") { back = it; choice = Choice("Equaliser", "Changes the sound of songs.", com.keval.music.core.vids.SoundShape.entries.dropLast(1).map { x -> Triple(x.ordinal, x.label, "") }, if (soundOn) soundShape else 0) { x -> s.soundShape.value = x; s.soundOn.value = x != 0; app.player.retune() } } }
                    item { TvSetting("Songs equally loud", "Quiet songs come up and loud ones go down", on = soundOn && soundEven) { s.soundEven.value = !(soundOn && soundEven); if (s.soundEven.value) { if (!soundOn) s.soundShape.value = 0; s.soundOn.value = true }; app.player.retune() } }
                    item { TvSetting("Always open as a song", "Music videos open with their cover", on = songsOnly) { s.songsOnly.value = !songsOnly } }
                    item { TvSetting("Lyrics in the player", "The line being sung shows beside the cover", on = songWords) { s.songWords.value = !songWords } }
                } else {
                    item { TvSetting("Autoplay next video", "When a video ends, the next one starts after 5 seconds", on = autoplay) { s.autoplay.value = !autoplay } }
                    item { TvSetting("Skip sponsor parts", "Jumps over paid ads inside videos, where SponsorBlock's users marked them", on = skipSponsors) { s.skipSponsors.value = !skipSponsors } }
                    item { TvSetting("Stable volume", "Quiet voices come up and loud parts go down", on = even) { s.videoEven.value = !even; app.player.retune() } }
                    item { TvSetting("Video quality", MODES[wifi.coerceIn(0, 2)].second) { back = it; choice = Choice("Video quality", "", MODES, wifi) { m -> s.wifiMode.value = m } } }
                    item { TvSetting("Video quality on mobile networks", MODES[mobile.coerceIn(0, 2)].second) { back = it; choice = Choice("Video quality on mobile networks", "", MODES, mobile) { m -> s.mobileMode.value = m } } }
                    item { TvSetting("Skip with left and right", "$skip seconds") { back = it; choice = Choice("Skip with left and right", "", listOf(5, 10, 15, 20, 30, 60).map { n -> Triple(n, "$n seconds", "") }, skip) { n -> s.skipSec.value = n } } }
                }
                item { TvGroup("App") }
                item { TvSetting("Play from your phone", "A phone with $APP_NAME on the same Wi-Fi can send videos and songs here. A new phone needs a code from this screen", on = fromPhone) { s.fromPhone.value = !fromPhone } }
                if (!music) item { TvSetting("Private mode", PRIVATE_WORDS, on = private) { s.private.value = !private } }
                item { TvSetting("Screen layout", LAYOUTS[layout.coerceIn(0, 2)].second) { back = it; choice = Choice("Screen layout", "The screen changes right away. You can change it back in Settings.", LAYOUTS, layout) { l -> s.layout.value = l } } }
                item { TvSetting("Appearance", if (theme == 1) "Light" else "Dark") { back = it; choice = Choice("Appearance", "Videos always play on a dark screen.", listOf(Triple(2, "Dark", ""), Triple(1, "Light", "")), if (theme == 1) 1 else 2) { t -> s.theme.value = t } } }
                item { TvSetting("App logo", com.keval.vids.data.Logo.of(logo).title) { back = it; choice = Choice("App logo", "The icon on the home screen changes after you leave the app.", com.keval.vids.data.Logo.entries.map { l -> Triple(l.ordinal, l.title, "") }, logo) { l -> s.logo.value = l } } }
                item { TvSetting("Voice search language", VOICE_LANGUAGES[voice.coerceIn(0, 2)].second) { back = it; choice = Choice("Voice search language", "", VOICE_LANGUAGES, voice) { l -> s.voiceLang.value = l } } }
                item { TvSetting("Spoken replies", "Says what it plays when you ask", on = speak) { s.speak.value = !speak } }
                item { TvSetting("App update", updateSetting(update, version), dot = update.phase == UpdatePhase.AVAILABLE || update.phase == UpdatePhase.READY) { nav.push(Page.Update) } }
                item { TvSetting("Tell me about new versions", "A message when you open the app", on = news) { s.updateNews.value = !news; com.keval.vids.data.News.plan(app, !news) } }
                item { TvGroup("History") }
                if (music) {
                    item { TvSetting("Clear played songs", data.songs.size.let { n -> if (n == 1) "1 song" else "$n songs" }) { back = it; choice = Choice("Clear played songs?", "Your history on YouTube Music stays.", listOf(Triple(0, "Cancel", ""), Triple(1, "Clear in $APP_NAME", "")), 0) { n -> if (n == 1) app.library.clearSongs() } } }
                    item { TvSetting("Clear music searches", data.songSearches.size.let { n -> if (n == 1) "1 search" else "$n searches" }) { app.library.clearSearches(song = true) } }
                }
                if (!music) item { TvSetting("Watch history", "${data.videos.size} videos. See or clear them") { nav.push(Page.Saved("history")) } }
                if (!music) item { TvSetting("Clear search history", data.searches.size.let { n -> if (n == 1) "1 search" else "$n searches" }) { app.library.clearSearches() } }
            }
        }
        Column(Modifier.weight(1f).fillMaxHeight().padding(start = 40.dp, end = TV_END), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            VidsMark(96.dp)
            Text(APP_NAME, color = TvColors.ink, fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp))
            Text("Version $version", color = TvColors.ink2, fontSize = 15.sp)
            Text(
                "Plays videos from YouTube without ads. It isn't made by YouTube or Google. Your sign-in stays on this device and is only sent to YouTube.",
                color = TvColors.ink2, fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 18.dp),
            )
        }
    }
    if (reached) {
        val on = remember { FocusRequester() }
        FocusOnce(on)
        TvPanelBox(onBack = ::closed) {
            item { TvPanelTitle("Your videos on YouTube", Outbox.line(sent)) }
            item { TvPanelRow("Check now", if (sent.checkedAt > 0) "Checked ${ago(sent.checkedAt)}" else "", fr = on) { app.account.checkNow() } }
            sent.seen.takeLast(20).reversed().forEach { v -> item(key = v.key) { TvPanelRow(v.title, Outbox.word(v)) {} } }
        }
    }
    if (details) TvDetails(st.details) { closed() }
    choice?.let { c ->
        val on = remember(c) { FocusRequester() }
        FocusOnce(on, key = c)
        TvPanelBox(onBack = ::closed) {
            item { TvPanelTitle(c.title, c.sub) }
            c.options.forEachIndexed { i, (value, label, sub) ->
                item { TvPanelRow(label, sub, selected = value == c.selected, fr = if (value == c.selected || i == 0 && c.options.none { it.first == c.selected }) on else null) { c.pick(value); closed() } }
            }
        }
    }
    if (signOut) TvAsk("Sign out of YouTube?", "Your likes and subscriptions stay in $APP_NAME.", listOf("Cancel" to ::closed, "Sign out" to { app.account.signOut(); closed() }), onBack = ::closed)
}

@Composable
private fun TvGroup(title: String) {
    Text(title, color = TvColors.ink2, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 18.dp, top = 14.dp, bottom = 4.dp))
}

/** One setting. [on] draws a switch. The click hands over the row, so the remote can come back to it. */
@Composable
private fun TvSetting(title: String, value: String, on: Boolean? = null, dot: Boolean = false, fr: FocusRequester? = null, onClick: (FocusRequester) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val self = remember { FocusRequester() }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (focused) TvColors.on else TvColors.card)
            .focusRequester(self).then(if (fr != null) Modifier.focusRequester(fr) else Modifier)
            .tvSpot("setting/$title").onFocusChanged { focused = it.isFocused }.tvClick({ onClick(self) })
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = if (focused) TvColors.onInk else TvColors.ink, fontSize = 18.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(value, color = if (focused) TvColors.on2 else TvColors.ink2, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (dot) Box(Modifier.padding(start = 12.dp).width(10.dp).height(10.dp).clip(CircleShape).background(V.red))
        if (on != null) Row(
            Modifier.padding(start = 16.dp).width(46.dp).height(26.dp).clip(CircleShape).background(if (on) Color(0xFF3EA6FF) else Color(0xFF6B6B6B)).padding(3.dp),
            horizontalArrangement = if (on) Arrangement.End else Arrangement.Start,
        ) { Box(Modifier.width(20.dp).height(20.dp).clip(CircleShape).background(Color.White)) }
    }
}

/** Settings > App update, with the remote. */
@Composable
fun TvUpdate() {
    val updater = VidsApp.app.updater
    val s by updater.state.collectAsState()
    val may = rememberMayInstall()
    val from = LocalContext.current.activity()
    val w = updateWords(s, updater.versionName, may)
    val button = remember { FocusRequester() }
    LaunchedEffect(Unit) { updater.seen(); if (s.phase == UpdatePhase.IDLE) updater.check(byHand = true) }
    FocusOnce(button, key = s.phase to may, enabled = w.button != null || w.second != null)
    Row(Modifier.fillMaxSize().padding(start = TV_START + 24.dp, end = TV_END + 24.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("App update", color = TvColors.ink2, fontSize = 17.sp, fontWeight = FontWeight.Medium)
            Text(w.title, color = TvColors.ink, fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
            Text(w.line, color = TvColors.ink2, fontSize = 18.sp, lineHeight = 26.sp, modifier = Modifier.padding(top = 12.dp))
            if (s.phase == UpdatePhase.DOWNLOADING || s.phase == UpdatePhase.FAILED && s.doneBytes > 0) {
                Row(Modifier.padding(top = 22.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f).height(8.dp).clip(CircleShape).background(TvColors.card)) { Box(Modifier.fillMaxWidth(s.progress).fillMaxHeight().clip(CircleShape).background(Color(0xFF3EA6FF))) }
                    Text("${(s.progress * 100).toInt()}%", color = TvColors.ink, fontSize = 17.sp, textAlign = TextAlign.End, modifier = Modifier.width(62.dp))
                }
            }
            Row(Modifier.padding(top = 28.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                w.button?.let { b -> TvButton(b, fr = button) { updateAct(updater, s, may, from) } }
                w.second?.let { b -> TvButton(b, fr = if (w.button == null) button else null) { updater.cancel() } }
            }
        }
        val notes = s.update?.notes.orEmpty()
        Column(Modifier.padding(start = 56.dp).width(320.dp), horizontalAlignment = if (notes.isEmpty()) Alignment.CenterHorizontally else Alignment.Start) {
            VidsMark(if (notes.isEmpty()) 150.dp else 72.dp)
            if (notes.isNotEmpty()) {
                Text(if (s.phase == UpdatePhase.LATEST) "In this version" else "What's new", color = TvColors.ink, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 20.dp))
                TvNotes(notes.take(6))
            }
        }
    }
}
