package com.cricketcoach.app

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.cricketcoach.app.analytics.Analytics
import com.cricketcoach.app.data.Prefs
import com.cricketcoach.app.data.Profile
import com.cricketcoach.app.data.Recordings
import com.cricketcoach.app.data.Repo
import com.cricketcoach.app.data.WatchUp
import com.cricketcoach.app.data.WatchUpdater
import com.cricketcoach.app.ui.components.UpdateCard
import com.cricketcoach.app.ui.components.UpdatesSection
import com.cricketcoach.app.ui.components.WatchCard
import com.cricketcoach.app.ui.screens.*
import com.cricketcoach.app.ui.theme.CricketTheme
import com.cricketcoach.app.ui.theme.LocalPal
import com.cricketcoach.app.ui.theme.Type
import com.cricketcoach.core.BallEvent
import com.cricketcoach.update.Updater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private enum class Tab(val label: String) { TODAY("Today"), BALLS("Balls"), PROGRESS("Progress"), YOU("You") }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repo = (application as CricketApp).repo
        val prefs = Prefs(this)
        lifecycleScope.launch { prefs.pushToWatch(prefs.profile.first()); prefs.flushOutbox(); prefs.askWatchVersion() }
        setContent {
            val profOrNull by prefs.profile.collectAsStateWithLifecycle(null)
            val prof = profOrNull ?: Profile(onboarded = true)
            val latest by repo.latest.collectAsStateWithLifecycle(null to emptyList())
            val (newest, newestBalls) = latest
            val sample = newest?.sample == true
            // the newest session, unless an older one was picked; a new session takes over by itself
            var picked by remember(newest?.id) { mutableStateOf<String?>(null) }
            val older by remember(picked) { picked?.let { repo.session(it) } ?: flowOf(null) }.collectAsStateWithLifecycle(null)
            val current = picked ?: newest?.id
            val balls = if (picked == null) newestBalls else older ?: emptyList()
            val sessions by remember(sample) { repo.sessions(sample) }.collectAsStateWithLifecycle(emptyList())
            val history by remember(sample) { repo.history(sample) }.collectAsStateWithLifecycle(emptyList())
            val allRuns by remember(sample) { repo.runs(sample) }.collectAsStateWithLifecycle(emptyList()); val runs = remember(allRuns, current) { allRuns.filter { it.sessionId == current } }; var card by remember(current) { mutableStateOf(false) }
            val live = picked == null && Repo.isLive(newest, newestBalls.lastOrNull()?.timeMs, System.currentTimeMillis())
            val lefty = !prof.rightHanded
            val a = remember(balls, lefty) { Analytics(balls, lefty) }
            var tab by rememberSaveable { mutableStateOf(Tab.TODAY) }
            var open by remember(current) { mutableStateOf<BallPick?>(null) }; var fromToday by remember(current) { mutableStateOf(false) }; var view by remember(current) { mutableStateOf(BallView()) }; val listAt = remember(current) { androidx.compose.foundation.lazy.LazyListState() }
            fun back() { if (fromToday) tab = Tab.TODAY; open = null }
            var recordings by remember { mutableIntStateOf(0) }
            LaunchedEffect(tab, balls.size) { recordings = withContext(Dispatchers.IO) { Recordings.count(this@MainActivity) } }
            val scope = rememberCoroutineScope()
            fun say(s: String, long: Boolean = false) = Toast.makeText(this@MainActivity, s, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
            fun watch(mode: String?) { scope.launch {
                val ok = if (mode == null) prefs.stopOnWatch() else prefs.startOnWatch(mode)
                say(if (!ok) "Watch not connected" else if (mode == null) "Session stopped" else "Sent to your watch. If it doesn't start by itself, tap the notification there.", ok && mode != null)
            } }
            fun fix(e: BallEvent, sh: BallEvent.Shot) { scope.launch { repo.relabel(e, sh, lefty); if (!sample && e.peakOmega > 0) prefs.sendLabel(sh.name, e.swingPlane, e.peakOmega) } } // sample balls must not teach the watch
            fun loadSample() { scope.launch { val f = withContext(Dispatchers.IO) { com.cricketcoach.app.data.Swings.sample(this@MainActivity, lefty, prof.onTopHand) }; repo.loadSample(lefty, prof.onBowlingArm, f); tab = Tab.TODAY } }
            val upd by Updater.state.collectAsStateWithLifecycle(); val watchHas by prefs.watch.collectAsStateWithLifecycle(null)
            val watchNew = remember(watchHas, upd.step) { watchHas?.let { Updater.newer(this@MainActivity, "watch", it.first)?.name } }
            val wup by WatchUpdater.state.collectAsStateWithLifecycle()
            fun updateWatch(again: Boolean = false) { val code = watchHas?.first ?: 0
                if (code >= WatchUpdater.CAN_RECEIVE) WatchUpdater.go(this@MainActivity, code, again) // older ones can only be nudged
                else scope.launch { say(if (prefs.updateWatch()) "This once, tap the notification on your watch and update there" else "Watch not connected", true) } }
            androidx.activity.compose.BackHandler(prof.onboarded && tab != Tab.TODAY) { if (open != null) back() else tab = Tab.TODAY }

            CricketTheme(prof.light) {
                val p = LocalPal.current
                LaunchedEffect(p.dark) { androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).apply { isAppearanceLightStatusBars = !p.dark; isAppearanceLightNavigationBars = !p.dark } }
                if (profOrNull == null) { Box(Modifier.fillMaxSize().background(p.bg)); return@CricketTheme }
                if (!prof.onboarded) { OnboardingScreen(prof, { com.cricketcoach.app.ui.screens.RestorePanel(label = "I have a backup to restore") }) { done -> scope.launch { prefs.update { done } } }; return@CricketTheme }
                val day = sessions.firstOrNull { it.session.id == current }?.let { dayName(it.session.startMs) } ?: "Today"
                if (card && a.all.isNotEmpty()) { androidx.activity.compose.BackHandler { card = false }; com.cricketcoach.app.ui.screens.ShareScreen(a, runs, sessions.firstOrNull { it.session.id == current }?.let { java.text.SimpleDateFormat("d MMMM yyyy", java.util.Locale.getDefault()).format(java.util.Date(it.session.startMs)) } ?: day, sample) { card = false }; return@CricketTheme }
                val film = if (prof.video && !sample) ({ startActivity(android.content.Intent(this@MainActivity, com.cricketcoach.app.video.FilmActivity::class.java)) }) else null
                Column(Modifier.fillMaxSize().background(p.bg)) {
                    AnimatedContent(tab to open, Modifier.weight(1f), contentKey = { it.first to (it.second != null) }, transitionSpec = { (fadeIn(tween(260)) + slideInVertically(tween(320)) { it / 24 }) togetherWith fadeOut(tween(120)) }, label = "tab") { (t, o) ->
                        if (t == Tab.BALLS && o == null) TimelineScreen(balls, runs, if (sample) "$day, sample" else day, live, prof.video, view, { view = it }, listAt) { fromToday = false; open = it } else
                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(horizontal = 18.dp).padding(top = 16.dp, bottom = 32.dp)) {
                            when (t) {
                                Tab.TODAY -> { if (upd.offered && !live) UpdateCard(upd, { Updater.go(this@MainActivity) }, Updater::cancel, Modifier.padding(bottom = 22.dp))
                                    else if (!live && (watchNew != null || wup.step != WatchUp.Step.NONE)) WatchCard(wup, watchNew, (watchHas?.first ?: 0) >= WatchUpdater.CAN_RECEIVE, ::updateWatch, { WatchUpdater.stop(this@MainActivity) }, WatchUpdater::dismiss, Modifier.padding(bottom = 22.dp))
                                    TodayScreen(a, sessions, current, live, sample, balls.count { it.removed }, runs, { card = true }, film, { picked = if (it == newest?.id) null else it }, { fromToday = true; open = it; tab = Tab.BALLS }, ::fix, { e -> scope.launch { repo.setRemoved(e, true) } }, ::loadSample, { scope.launch { repo.clearSample() } }, ::watch) }
                                Tab.BALLS -> BallsScreen(balls, o, lefty, !prof.rightArm, prof.onTopHand, day, runs, prof.video, if (fromToday) "Today" else "All balls", ::back, ::fix) { e, r -> scope.launch { repo.setRemoved(e, r) } }
                                Tab.PROGRESS -> ProgressScreen(history, sessions, lefty, sample, allRuns)
                                Tab.YOU -> { val h = remember(history) { Analytics(if (sample) emptyList() else history) }
                                    YouScreen(prof, h.paced.lastOrNull(), h.checkedRight to h.checked.size, recordings, { f -> scope.launch { prefs.update(f) } }, { m, est -> scope.launch { say(if (prefs.calibratePace(m, est)) "Matched. New balls will use it." else "Type a speed between 30 and 170 km/h") } },
                                        ::loadSample, sample, { scope.launch { repo.clearSample(); say("Sample removed") } }, { scope.launch { say(if (prefs.resetShots()) "Back to textbook shots" else "Will clear when the watch is in range") } }, { scope.launch { prefs.update { it.copy(onboarded = false) } } },
                                        { scope.launch { val f = withContext(Dispatchers.IO) { Recordings.zip(this@MainActivity, repo.allReal()) }; startActivity(Recordings.shareIntent(this@MainActivity, f)) } }, { scope.launch { withContext(Dispatchers.IO) { Recordings.clear(this@MainActivity) }; recordings = 0; say("Recordings deleted") } }, backup = { com.cricketcoach.app.ui.screens.BackupSection() }, video = { com.cricketcoach.app.ui.screens.VideoSection(prof.video, prof.videoMb, { v -> scope.launch { prefs.update { it.copy(video = v) } } }, { m -> scope.launch { prefs.update { it.copy(videoMb = m) }; withContext(Dispatchers.IO) { com.cricketcoach.app.video.ClipStore.of(this@MainActivity).tidy(m) }; com.cricketcoach.app.video.Film.changes.value++ } }) }, updates = {
                                        UpdatesSection(upd, Updater.installed(this@MainActivity).second, watchHas?.second, watchNew, { Updater.check(this@MainActivity); scope.launch { prefs.askWatchVersion() } }, { Updater.go(this@MainActivity) }, Updater::cancel, wup, (watchHas?.first ?: 0) >= WatchUpdater.CAN_RECEIVE, ::updateWatch, { WatchUpdater.stop(this@MainActivity) }, WatchUpdater::dismiss) }) }
                            }
                        }
                    }
                    NavBar(tab, a.toCheck.size) { open = null; tab = it }
                }
            }
        }
    }

    override fun onResume() { super.onResume(); Updater.checkQuietly(this); Updater.resumed(this) }

    @Composable
    private fun NavBar(tab: Tab, asks: Int, onTab: (Tab) -> Unit) {
        val p = LocalPal.current
        Box(Modifier.fillMaxWidth().height(1.dp).background(p.line))
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 8.dp, vertical = 7.dp)) {
            Tab.entries.forEach { t -> val on = t == tab; val c by animateColorAsState(if (on) p.tx else p.mu, label = "c"); val bar by animateColorAsState(if (on) p.act else Color.Transparent, label = "b")
                Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).clickable(role = Role.Tab) { onTab(t) }.semantics { selected = on }.padding(vertical = 5.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(26.dp, 3.dp).clip(RoundedCornerShape(2.dp)).background(bar)); Spacer(Modifier.height(6.dp))
                    Canvas(Modifier.size(23.dp)) { icon(t, c); if (t == Tab.TODAY && asks > 0) { drawCircle(p.bg, size.width * .24f, Offset(size.width * .95f, size.height * .08f)); drawCircle(p.late, size.width * .16f, Offset(size.width * .95f, size.height * .08f)) } }
                    Text(t.label, style = Type.strong(13), color = c, modifier = Modifier.padding(top = 3.dp))
                }
            }
        }
    }

    private fun DrawScope.icon(t: Tab, c: Color) {
        val s = size.width; val st = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (t) {
            Tab.TODAY -> { drawOval(c, Offset(1.dp.toPx(), s * .08f), Size(s - 2.dp.toPx(), s * .84f), style = st); drawLine(c, Offset(s / 2, s * .36f), Offset(s / 2, s * .64f), 4.dp.toPx(), StrokeCap.Round) } // the ground and its pitch
            Tab.BALLS -> { drawCircle(c, s * .43f, style = st); drawPath(Path().apply { moveTo(s * .3f, s * .14f); quadraticTo(s * .56f, s * .5f, s * .3f, s * .86f) }, c, style = st); drawPath(Path().apply { moveTo(s * .52f, s * .1f); quadraticTo(s * .8f, s * .5f, s * .52f, s * .9f) }, c, style = st) }
            Tab.PROGRESS -> drawPath(Path().apply { moveTo(s * .08f, s * .8f); lineTo(s * .36f, s * .48f); lineTo(s * .58f, s * .64f); lineTo(s * .92f, s * .18f) }, c, style = Stroke(2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            Tab.YOU -> { drawCircle(c, s * .19f, Offset(s / 2, s * .29f), style = st); drawArc(c, 180f, 180f, false, Offset(s * .14f, s * .58f), Size(s * .72f, s * .7f), style = st) }
        }
    }
}
