package com.cricketcoach.wear

import android.Manifest
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.ScalingLazyListScope
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.*
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import com.cricketcoach.core.BallEvent
import com.cricketcoach.core.CricketEngine.Mode
import com.cricketcoach.update.UpdateState
import com.cricketcoach.update.UpdateState.Step
import com.cricketcoach.update.Updater
import com.cricketcoach.wear.ui.*
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) { startIfAsked(intent); WatchUpdate.tellPhone(this) }
        setContent { App() }
    }
    override fun onNewIntent(intent: android.content.Intent) { super.onNewIntent(intent); startIfAsked(intent) }
    override fun onResume() { super.onResume(); WatchUpdate.onScreen = true; PhoneLink.flush(this); WatchUpdate.resumed(this); if (!LiveState.state.value.running) { Updater.checkQuietly(this); Updater.resumed(this) } }
    override fun onPause() { super.onPause(); WatchUpdate.onScreen = false }
    override fun onDestroy() { super.onDestroy(); if (isFinishing) WatchUpdate.release(this) }
    private var openUpdate by mutableStateOf(false)

    /** opened from the "Tap to start" notification */
    private fun startIfAsked(i: android.content.Intent?) {
        if (i?.getBooleanExtra("update", false) == true) { i.removeExtra("update"); openUpdate = true; WatchUpdate.opened(this) }
        val mode = i?.getStringExtra("start") ?: return
        i.removeExtra("start"); SessionService.startFromPhone(this, mode)
    }

    @Composable
    private fun App() {
        val ctx = LocalContext.current
        val s by LiveState.state.collectAsStateWithLifecycle()
        val rev by Settings.changes.collectAsStateWithLifecycle()
        val p by rememberUpdatedState(remember(rev) { if (Settings.lightTheme(ctx)) LightPalette else DarkPalette }) // read inside each screen, so an open one changes too
        val start = remember { if (Settings.setupDone(ctx)) "home" else "setup" } // fixed: a changing start screen would rebuild the whole navigation
        val nav = rememberSwipeDismissableNavController()
        val perms = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }
        LaunchedEffect(Unit) { perms.launch(arrayOf(Manifest.permission.BODY_SENSORS, Manifest.permission.POST_NOTIFICATIONS) + if (Settings.gps(ctx)) arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION) else emptyArray()) }
        // keep the screen on while playing so the verdict is readable between balls
        val upd by Updater.state.collectAsStateWithLifecycle()
        DisposableEffect(s.running || upd.working) {
            if (s.running || upd.working) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            onDispose { }
        }
        var wasRunning by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(s.running) {
            if (s.running && nav.currentDestination?.route != "live") nav.navigate("live")
            // ended here or from the phone: show the result, not a frozen dial
            if (!s.running && wasRunning) if (s.lesson == null) nav.navigate("summary") { popUpTo("home") } else nav.popBackStack("home", false)
            wasRunning = s.running
        }
        // first run answered on the phone instead: no need to ask again here
        LaunchedEffect(rev) { if (start == "setup" && Settings.setupDone(ctx) && nav.currentDestination?.route == "setup") nav.navigate("home") { popUpTo("setup") { inclusive = true } } }
        LaunchedEffect(openUpdate) { if (openUpdate) { openUpdate = false; if (Settings.setupDone(ctx) && !s.running) nav.navigate("update") { launchSingleTop = true } } }
        val clock = TimeTextDefaults.timeSource(TimeTextDefaults.timeFormat()).currentTime
        var checking by remember { mutableStateOf<String?>(null) }
        val begin = { mode: Mode -> val on = s.running; SessionService.start(ctx, mode.name); if (on) nav.navigate("live") }

        MaterialTheme {
            // while playing, a sideways swipe turns to the controls instead of closing the session
            val route by nav.currentBackStackEntryFlow.collectAsStateWithLifecycle(null)
            SwipeDismissableNavHost(nav, startDestination = start, userSwipeEnabled = route?.destination?.route != "live") {
                composable("setup") { Setup(p) { lw, rh, ra -> Settings.saveProfile(ctx, lw, rh, ra); nav.navigate("home") { popUpTo("setup") { inclusive = true } } } }
                composable("home") {
                    if (s.running) Listing(p) {
                        head("Session running"); item { Big("Back to it", p.willow, p.onWillow) { nav.navigate("live") } }; item { Big("End session", p.sf, p.tx) { SessionService.stop(ctx) } }
                    } else BallHome(p, clock, { begin(Mode.BAT) }, { begin(Mode.BOWL) }, { nav.navigate("more") }, upd.offered)
                }
                composable("more") { More(p, rev, { nav.navigate("setup") }, { SessionService.start(ctx, Mode.BAT.name, teach = true) }, { begin(Mode.AUTO) }, upd) { nav.navigate("update") } }
                composable("update") { Update(p, upd) }
                composable("live") {
                    if (s.lesson != null) { BackHandler { SessionService.stop(ctx) }; LessonScreen(p, s, { SessionService.skipLessonShot(ctx) }) { SessionService.stop(ctx) } }
                    else {
                        val pages = rememberPagerState { 2 }; val scope = rememberCoroutineScope()
                        BackHandler(pages.currentPage == 0) { scope.launch { pages.animateScrollToPage(1) } } // the lower button works with gloves on
                        // a new ball always brings the result back
                        LaunchedEffect(s.balls.size) { if (pages.currentPage != 0) pages.animateScrollToPage(0) }
                        HorizontalPager(pages, Modifier.fillMaxSize().background(p.bg)) { page ->
                            if (page == 1) Controls(p, s) { scope.launch { pages.animateScrollToPage(0) } }
                            else if (s.showsBowling) BowlingLive(p, s, clock) { len -> s.bowl.lastOrNull()?.let { SessionService.tagLength(ctx, it, len) } }
                            else BattingLive(p, s, clock) { checking = it.id; nav.navigate("check") }
                        }
                    }
                }
                composable("check") { s.balls.firstOrNull { it.id == checking && !it.removed }?.let { e -> Check(p, e) { nav.popBackStack() } } ?: LaunchedEffect(Unit) { nav.popBackStack() } }
                composable("summary") { Summary(p, s) { nav.popBackStack("home", false) } }
            }
        }
    }

    // ---- lists: one calm column, big targets ----
    @Composable
    private fun Listing(p: Palette, content: ScalingLazyListScope.() -> Unit) {
        val list = rememberScalingLazyListState(0)
        Scaffold(Modifier.background(p.bg), timeText = { TimeText(timeTextStyle = TimeTextDefaults.timeTextStyle(color = p.mu).copy(fontFamily = F.semi)) }, positionIndicator = { PositionIndicator(list) }) {
            ScalingLazyColumn(Modifier.fillMaxSize().background(p.bg), state = list, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp), autoCentering = null, contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 38.dp, bottom = 52.dp), content = content)
        }
    }
    private fun ScalingLazyListScope.head(t: String) = item { T(t, LocalInk.current, 17.sp, F.wide, Modifier.padding(horizontal = 14.dp, vertical = 2.dp), lines = 3) }

    @Composable
    private fun Big(text: String, bg: Color, fg: Color, sub: String? = null, onClick: () -> Unit) =
        Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).clip(RoundedCornerShape(26.dp)).background(bg).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 18.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { T(text, fg, 16.sp, F.semi, align = TextAlign.Start, lines = 2); if (sub != null) T(sub, fg.copy(alpha = .72f), 13.sp, align = TextAlign.Start, lines = 3) }
        }

    @Composable
    private fun More(p: Palette, rev: Int, onSetup: () -> Unit, onTeach: () -> Unit, onAuto: () -> Unit, upd: UpdateState, onUpdate: () -> Unit) {
        val ctx = LocalContext.current; val c = remember(rev) { Settings.config(ctx) }; val learned = c.shotModel.learnedShots()
        CompositionLocalProvider(LocalInk provides p.tx) { Listing(p) {
            if (upd.offered) item { Big("Update to ${upd.info!!.name}", p.on, Color(0xFF111113), "Takes a few minutes", onUpdate) }
            item { Big("Teach my shots", p.willow, p.onWillow, if (learned > 0) "Knows $learned of yours. Go again any time" else "Two minutes. Makes shot names right for you", onTeach) }
            item { Big("Bat and bowl", p.sf, p.tx, "The watch works out which", onAuto) }
            item {
                val on = c.countMisses
                Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).clip(RoundedCornerShape(26.dp)).background(p.sf).clickable(role = Role.Switch) { Settings.setCountMisses(ctx, !on) }.padding(horizontal = 18.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { T("Count misses", p.tx, 16.sp, F.semi, align = TextAlign.Start); T(if (on) "Full swings from your stance" else "Only bat on ball", p.mu, 13.sp, align = TextAlign.Start, lines = 2) }
                    Switch(checked = on, colors = SwitchDefaults.colors(checkedThumbColor = p.willow, checkedTrackColor = p.willow.copy(alpha = .5f), uncheckedThumbColor = p.mu, uncheckedTrackColor = p.track))
                }
            }
            item { Big("Change setup", p.sf, p.tx, (if (c.watchOnLeftWrist) "Left wrist" else "Right wrist") + ", " + (if (c.rightHandedBatter) "right-handed" else "left-handed"), onSetup) }
            if (!upd.offered) item { Big("Updates", p.sf, p.tx, "You have version ${Updater.installed(ctx).second}") { Updater.check(ctx); onUpdate() } }
            item { T(if (c.watchOnBowlingArm()) "Bowling: on your bowling arm, so pace is estimated." else "Bowling: on your front arm. Balls, run-up and rhythm, but no pace.", p.mu, 13.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp), lines = 4) }
        } }
    }

    @Composable
    private fun Controls(p: Palette, s: Live, onBack: () -> Unit) {
        val ctx = LocalContext.current; var noted by remember(s.balls.size) { mutableStateOf<String?>(null) }
        CompositionLocalProvider(LocalInk provides p.tx) { Listing(p) {
            item { T(listOfNotNull(if (s.faced > 0 || s.bowled == 0) "${s.faced} faced" else null, if (s.bowled > 0) "${overs(s.bowled)} overs" else null, if (s.heartRate > 0) "${s.heartRate} bpm" else null).joinToString("  "), p.mu, 14.sp, F.semi) }
            if (s.runs.isNotEmpty()) item { T(ranWords(s), p.tx, 14.sp, F.semi, lines = 2) }
            item { Big("End session", p.leather, p.onLeather) { SessionService.stop(ctx) } }
            item { val toBowl = !s.showsBowling; Big(if (toBowl) "Bowl now" else "Bat now", p.willow, p.onWillow) { SessionService.setMode(if (toBowl) Mode.BOWL else Mode.BAT); onBack() } }
            item { Big(noted ?: "Missed a ball?", p.sf, p.tx, if (noted == null) "Tap right after, it helps tune the watch" else null) { noted = if (SessionService.missedOne(ctx)) "Noted, thanks" else "Nothing to note yet" } }
            item { Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(6.dp)) { Box(Modifier.size(8.dp).clip(CircleShape).background(if (s.phoneConnected) p.on else p.mu)); T(if (s.phoneConnected) "  Phone in range" else "  Phone syncs later", p.mu, 13.sp) } }
        } }
    }

    /** a new version, one step at a time */
    @Composable
    private fun Update(p: Palette, s: UpdateState) {
        val ctx = LocalContext.current; val v = s.info?.name; val note = @Composable { t: String -> T(t, p.mu, 14.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp), lines = 5) }
        CompositionLocalProvider(LocalInk provides p.tx) { Listing(p) {
            head(when (s.step) { Step.NONE -> "Updates"; Step.CHECKING -> "Looking"; Step.LATEST -> "All up to date"; Step.DOWNLOADING -> "Getting $v"; Step.INSTALLING -> "Installing $v"; else -> "Version $v" })
            if (s.problem != null) item { T(s.problem!!, p.late, 14.sp, F.semi, Modifier.padding(horizontal = 12.dp), lines = 3) }
            when (s.step) {
                Step.NONE, Step.LATEST -> { item { note("You have version ${Updater.installed(ctx).second}") }; item { Big("Check again", p.sf, p.tx) { Updater.check(ctx) } } }
                Step.CHECKING -> item { note("One moment") }
                Step.READY -> { item { Big("Update", p.willow, p.onWillow) { Updater.go(ctx) } }; item { note("Fastest on Wi-Fi. Your settings stay.") } }
                Step.ALLOW -> { item { note("Allow Cricket Coach to install updates, then come back") }; item { Big("Continue", p.willow, p.onWillow) { Updater.go(ctx) } } }
                Step.DOWNLOADING -> { item { T("${s.percent}%", p.tx, 44.sp, F.wide) }; item { Box(Modifier.fillMaxWidth(.8f).height(8.dp).clip(CircleShape).background(p.track)) { Box(Modifier.fillMaxWidth(s.percent / 100f).fillMaxHeight().background(p.willow)) } }; item { Big("Stop", p.sf, p.tx) { WatchUpdate.stop(ctx) } } }
                Step.CONFIRM -> { item { note("Tap Update when the watch asks") }; item { Big("Ask me again", p.willow, p.onWillow) { Updater.go(ctx) } } }
                Step.INSTALLING -> item { note("The app closes when it's done") }
            }
        } }
    }

    /** one ball: right, wrong or not a ball at all */
    @Composable
    private fun Check(p: Palette, e: BallEvent, onDone: () -> Unit) {
        val ctx = LocalContext.current
        CompositionLocalProvider(LocalInk provides p.tx) { Listing(p) {
            head("Was that a ${shotName(e.shot).lowercase()}?")
            item { Big("Yes", p.willow, p.onWillow) { e.shot?.let { SessionService.confirmShot(ctx, e, it) }; onDone() } }
            BallEvent.Shot.entries.filter { it != e.shot }.forEach { sh -> item { Big(shotName(sh), p.sf, p.tx) { SessionService.confirmShot(ctx, e, sh); onDone() } } }
            item { Big("Not a ball", p.leather, p.onLeather) { SessionService.notABall(ctx, e); onDone() } }
        } }
    }

    /** first run: three quick questions so detection knows how the watch is worn */
    @Composable
    private fun Setup(p: Palette, onDone: (leftWrist: Boolean, rightHanded: Boolean, rightArm: Boolean) -> Unit) {
        var step by rememberSaveable { mutableIntStateOf(0) }
        var lw by rememberSaveable { mutableStateOf(true) }; var rh by rememberSaveable { mutableStateOf(true) }
        val q = listOf(Triple("Watch is on which wrist?", "Left wrist", "Right wrist"), Triple("How do you bat?", "Right-handed", "Left-handed"), Triple("Which arm do you bowl with?", "Right arm", "Left arm"))[step]
        fun pick(first: Boolean) { when (step) { 0 -> { lw = first; step = 1 }; 1 -> { rh = first; step = 2 }; else -> onDone(lw, rh, first) } }
        BackHandler(step > 0) { step-- }
        Face(p) { u ->
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(u.dp(7)), modifier = Modifier.padding(horizontal = u.dp(27)).offset(y = u.dp(-5))) {
                Row(horizontalArrangement = Arrangement.spacedBy(u.dp(5))) { repeat(3) { Box(Modifier.size(u.dp(if (it == step) 18 else 6), u.dp(6)).clip(CircleShape).background(if (it <= step) p.willow else p.track)) } }
                T(q.first, p.tx, u.sp(18), F.wide, Modifier.padding(horizontal = u.dp(8), vertical = u.dp(3)), lines = 2)
                Column(verticalArrangement = Arrangement.spacedBy(u.dp(7))) { for ((l, f) in listOf(q.second to true, q.third to false)) Box(Modifier.fillMaxWidth().height(u.dp(45)).clip(RoundedCornerShape(50)).background(p.willow).clickable(role = Role.Button) { pick(f) }, contentAlignment = Alignment.Center) { T(l, p.onWillow, u.sp(18), F.semi) } }
            }
        }
    }
}

/** text colour for list headings */
private val LocalInk = compositionLocalOf { Color(0xFFF5F5F7) }
