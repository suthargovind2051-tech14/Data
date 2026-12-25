package app.cricfy.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.cricfy.Door
import app.cricfy.R
import app.cricfy.app
import app.cricfy.data.Prefs
import app.cricfy.data.Repo
import app.cricfy.data.Session
import app.cricfy.data.Snap
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import kotlin.math.hypot

/** Moves between screens. */
@Stable class Nav(private val c: NavHostController) {
    fun go(route: String) = c.navigate(route) { launchSingleTop = true }
    fun back() { if (!c.popBackStack()) tab("home") }
    /** Takes the place of the screen it's called from. */
    fun swap(route: String) = c.navigate(route) { launchSingleTop = true; c.currentDestination?.id?.let { popUpTo(it) { inclusive = true } } }
    fun tab(route: String) = c.navigate(route) { popUpTo("home") { saveState = true }; launchSingleTop = true; restoreState = true }
    fun home() { c.popBackStack("home", false) }
}
val LocalNav = staticCompositionLocalOf<Nav> { error("no nav") }
val LocalDoor = staticCompositionLocalOf<Door> { Door() }
val LocalPrefs = compositionLocalOf { Prefs() }
/** Changes the theme, spreading from the place that was tapped. */
val LocalThemeSwitch = staticCompositionLocalOf<(String, Offset?) -> Unit> { { _, _ -> } }
@OptIn(ExperimentalSharedTransitionApi::class) private val LocalShared = compositionLocalOf<SharedTransitionScope?> { null }
private val LocalVis = compositionLocalOf<AnimatedVisibilityScope?> { null }

/** The tapped card grows into the next screen. */
@OptIn(ExperimentalSharedTransitionApi::class)
fun Modifier.grow(key: String): Modifier = composed {
    val s = LocalShared.current; val v = LocalVis.current
    if (s == null || v == null || LocalStill.current) this
    else with(s) { sharedBounds(rememberSharedContentState(key), v, boundsTransform = { _, _ -> tween(350, easing = FastOutSlowInEasing) }, resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds, clipInOverlayDuringTransition = OverlayClip(CardShape)) }
}

@Composable fun Root(repo: Repo, door: Door) {
    val prefs by repo.settings.prefs.collectAsStateWithLifecycle(null)
    val p = prefs ?: return
    val app = LocalContext.current.app
    LaunchedEffect(p.sound, p.vibration) { app.feel.soundOn = p.sound; app.feel.vibrationOn = p.vibration; app.feel.warmUp() }
    val session by repo.session.collectAsStateWithLifecycle()
    ThemeStage(p, repo) {
        val still = LocalStill.current
        val stage = remember(still) { Stage(app.feel, still) }
        CompositionLocalProvider(LocalRepo provides repo, LocalStage provides stage, LocalDoor provides door, LocalPrefs provides p) {
            Box(Modifier.fillMaxSize().background(pal.bg)) {
                when (session) {
                    Session.Loading -> Unit
                    Session.Out -> StartFlow()
                    is Session.In -> Main(repo, door)
                }
                MomentLayer(); Messages(repo)
            }
        }
    }
}

/** Takes a picture of the old theme, then opens a growing hole in it from the switch. */
@Composable private fun ThemeStage(p: Prefs, repo: Repo, content: @Composable () -> Unit) {
    val dark = isDark(p.theme); val still = animationsOff()
    val scope = rememberCoroutineScope(); val layer = rememberGraphicsLayer()
    var old by remember { mutableStateOf<Pair<ImageBitmap, Offset>?>(null) }; val open = remember { Animatable(0f) }
    val switch: (String, Offset?) -> Unit = { choice, from ->
        scope.launch {
            if (from != null && !still) { old = runCatching { layer.toImageBitmap() }.getOrNull()?.let { it to from }; open.snapTo(0f) }
            repo.settings.theme(choice)
            if (old != null) { withFrameNanos { }; withFrameNanos { }; open.animateTo(1f, tween(500)); old = null }
        }
    }
    val a = LocalActivity.current
    SideEffect { a?.window?.let { w -> WindowCompat.getInsetsController(w, w.decorView).run { isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark } } }
    CricFyTheme(dark, still) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().drawWithContent { layer.record { this@drawWithContent.drawContent() }; drawLayer(layer) }) { CompositionLocalProvider(LocalThemeSwitch provides switch, content = content) }
            old?.let { (img, at) -> Canvas(Modifier.fillMaxSize()) {
                val r = open.value * maxOf(hypot(at.x, at.y), hypot(size.width - at.x, at.y), hypot(at.x, size.height - at.y), hypot(size.width - at.x, size.height - at.y))
                clipPath(Path().apply { addOval(Rect(at, r)) }, ClipOp.Difference) { drawImage(img) }
            } }
        }
    }
}

/** Short messages at the bottom, read aloud too. */
@Composable private fun BoxScope.Messages(repo: Repo) {
    var text by remember { mutableStateOf<String?>(null) }; var n by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { repo.messages.collect { text = it; n++ } }
    LaunchedEffect(n) { if (text != null) { delay(2500L + 45L * (text?.length ?: 0)); text = null } }
    var last by remember { mutableStateOf("") }; text?.let { last = it }
    AnimatedVisibility(text != null, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding().padding(start = 20.dp, end = 20.dp, bottom = 92.dp), enter = fadeIn(tween(150)) + slideInVertically { it / 2 }, exit = fadeOut(tween(150)) + slideOutVertically { it / 2 }) {
        Text(last, Modifier.widthIn(max = 560.dp).clip(ButtonShape).tap(ButtonShape) { text = null }.background(pal.ink).padding(horizontal = 18.dp, vertical = 14.dp).semantics { liveRegion = LiveRegionMode.Polite }, color = pal.bg, style = Type.small.copy(fontSize = Type.button.fontSize, lineHeight = Type.button.lineHeight))
    }
}

private val TABS = listOf("home", "money", "friends", "venues")

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable private fun Main(repo: Repo, door: Door) {
    val c = rememberNavController(); val nav = remember(c) { Nav(c) }; val stage = LocalStage.current
    val entry by c.currentBackStackEntryAsState(); val route = entry?.destination?.route
    val snap by repo.snap.collectAsStateWithLifecycle(); val app = LocalContext.current.app
    val tab = route in TABS

    // Fresh data while the app is open: every 8 seconds on a match, every 30 elsewhere.
    val live = route != null && listOf("match", "review", "pay", "home").any { route.startsWith(it) }
    LifecycleResumeEffect(live) {
        val job = lifecycleScope().launch { while (true) { repo.refresh(); delay(if (live) 8_000 else 30_000) } }
        onPauseOrDispose { job.cancel() }
    }
    LaunchedEffect(Unit) { app.connectPush() }
    Celebrate(repo, snap)
    val to by door.go.collectAsState()
    LaunchedEffect(to, route != null) {
        val t = to; if (t == null || route == null) return@LaunchedEffect
        door.go.value = null; if (t in TABS) nav.tab(t) else nav.go(t)
    }

    CompositionLocalProvider(LocalNav provides nav) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) { SharedTransitionLayout {
                CompositionLocalProvider(LocalShared provides this) {
                    val slide = with(LocalDensity.current) { 12.dp.roundToPx() }
                    NavHost(c, "home", Modifier.fillMaxSize(), enterTransition = { if (targetState.destination.route in TABS && initialState.destination.route in TABS) fadeIn(tween(200)) + slideInHorizontally(tween(200)) { if (TABS.indexOf(targetState.destination.route) > TABS.indexOf(initialState.destination.route)) slide else -slide } else fadeIn(tween(220)) },
                        exitTransition = { fadeOut(tween(160)) }, popEnterTransition = { fadeIn(tween(220)) }, popExitTransition = { fadeOut(tween(160)) }) {
                        fun page(r: String, content: @Composable (NavBackStackEntry) -> Unit) = composable(r, Regex("[?&](\\w+)=").findAll(r).map { m -> navArgument(m.groupValues[1]) { type = NavType.StringType; nullable = true; defaultValue = null } }.toList()) { e -> CompositionLocalProvider(LocalVis provides this) { content(e) } }
                        fun NavBackStackEntry.s(k: String) = arguments?.getString(k)
                        page("home") { HomeScreen() }; page("money") { MoneyScreen() }; page("friends") { FriendsScreen() }; page("venues") { VenuesScreen() }
                        page("match/{id}") { MatchScreen(it.s("id")!!) }
                        page("plan?venue={venue}") { PlanScreen(null, it.s("venue")) }; page("edit/{id}") { PlanScreen(it.s("id"), null) }
                        page("bill/{id}") { BillScreen(it.s("id")!!) }; page("review/{id}") { ReviewScreen(it.s("id")!!) }
                        page("pay/{id}?proof={proof}") { PayScreen(it.s("id")!!, it.s("proof") == "1") }; page("proof") { SharedPictureScreen() }
                        page("friend/{id}") { FriendScreen(it.s("id")!!) }; page("venue/{id}") { VenueScreen(it.s("id")!!) }; page("venueEdit?id={id}") { VenueEditScreen(it.s("id")) }
                        page("activity") { ActivityScreen() }; page("profile") { ProfileScreen() }; page("profileEdit") { ProfileEditScreen() }; page("myqr") { MyQrScreen() }
                        page("reminders") { RemindersScreen() }; page("privacy") { PrivacyScreen { nav.back() } }; page("blocked") { BlockedScreen() }
                    }
                }
            } }
            AnimatedVisibility(tab, enter = fadeIn(tween(200)), exit = fadeOut(tween(100))) { BottomBar(route, snap, nav) }
        }
    }
    if (stage.askNotifications) AskNotifications { stage.askNotifications = false }
}
private fun androidx.lifecycle.compose.LifecycleResumePauseEffectScope.lifecycleScope() = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate)

/** Rahul sees the same moment the next time he opens the app: once for each new friend he had asked. */
@Composable private fun Celebrate(repo: Repo, snap: Snap) {
    val stage = LocalStage.current
    LaunchedEffect(snap.friends) {
        snap.friends.sent.forEach { repo.once("asked:${it.id}") }
        val new = snap.friends.friends.firstOrNull { repo.wasSeen("asked:${it.id}") && repo.once("met:${it.id}") }
        val me = snap.me; if (new != null && me != null) stage.newFriend(me, new)
    }
}

@Composable private fun BottomBar(route: String?, snap: Snap, nav: Nav) {
    val p = pal; val d = LocalDensity.current
    // Labels here stop growing at 130%, so that five places still fit. The names are read aloud in full.
    CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale.coerceAtMost(1.3f))) {
        Row(Modifier.fillMaxWidth().background(p.surface).navigationBarsPadding().padding(horizontal = 4.dp).heightIn(min = 68.dp), Arrangement.Center, Alignment.CenterVertically) {
            Row(Modifier.widthIn(max = 600.dp), verticalAlignment = Alignment.CenterVertically) {
                val owe = snap.matches.count { it.myDue?.needsPaying == true }
                TabItem(tr(R.string.tab_matches), Ic.ball, Ic.ballOn, route == "home", 0) { nav.tab("home") }
                TabItem(tr(R.string.tab_money), Ic.money, Ic.moneyOn, route == "money", owe) { nav.tab("money") }
                Box(Modifier.weight(1f), Alignment.Center) { val l = tr(R.string.plan_a_match); Box(Modifier.size(56.dp).tap(CircleShape) { nav.go("plan") }.background(p.primary).semantics { contentDescription = l }, Alignment.Center) { Ico(Ic.plus, null, size = 28.dp, tint = p.onPrimary) } }
                TabItem(tr(R.string.tab_friends), Ic.friends, Ic.friendsOn, route == "friends", snap.friends.received.size) { nav.tab("friends") }
                TabItem(tr(R.string.tab_venues), Ic.venue, Ic.venueOn, route == "venues", 0) { nav.tab("venues") }
            }
        }
    }
}
@Composable private fun RowScope.TabItem(label: String, icon: ImageVector, on: ImageVector, active: Boolean, badge: Int, onClick: () -> Unit) {
    val fill by animateFloatAsState(if (active) 1f else 0f, tween(200), label = "tab"); val c = if (active) pal.primary else pal.ink2; val sel = tr(R.string.selected)
    Column(Modifier.weight(1f).heightIn(min = 60.dp).tap(ButtonShape, role = Role.Tab, onClick = onClick).semantics { if (active) stateDescription = sel }, Arrangement.Center, Alignment.CenterHorizontally) {
        Box { Ico(icon, null, Modifier.graphicsLayer { alpha = 1 - fill }, tint = c); Ico(on, null, Modifier.graphicsLayer { alpha = fill }, tint = c); if (badge > 0) Badge(badge, Modifier.align(Alignment.TopEnd).offset(10.dp, (-5).dp)) }
        Text(label, color = c, style = Type.small, maxLines = 1, softWrap = false)
    }
}
@Composable fun Badge(n: Int, modifier: Modifier = Modifier) = Box(modifier.defaultMinSize(18.dp, 18.dp).clip(CircleShape).background(pal.no).padding(horizontal = 4.dp), Alignment.Center) { Text(if (n > 99) "99+" else "$n", color = pal.onNo, style = Type.small.copy(lineHeight = Type.small.fontSize * 1.1f), textAlign = TextAlign.Center, maxLines = 1) }

/** The reason first, then Android's own question. */
@Composable private fun AskNotifications(done: () -> Unit) {
    val repo = LocalRepo.current; val scope = rememberCoroutineScope(); val c = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { done() }
    var skip by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { if (Build.VERSION.SDK_INT < 33 || c.app.notifier.allowed() || repo.settings.prefs.first().askedNotifications) done() else skip = false }
    if (skip) return
    fun close(then: () -> Unit) { scope.launch { repo.settings.askedNotifications(); then() } }
    Sheet({ close(done) }, tr(R.string.ask_title)) {
        Text(tr(R.string.ask_text), color = pal.ink2)
        Btn(tr(R.string.ask_yes), { close { if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS) } }, Modifier.fillMaxWidth(), icon = Ic.bell); Btn(tr(R.string.not_now), { close(done) }, Modifier.fillMaxWidth(), Kind.Soft)
    }
}

/** The time, kept fresh. Screens redraw when a match starts or ends. */
@Composable fun rememberNow(every: Duration = Duration.ofSeconds(15)): Instant {
    val t by produceState(Instant.now(), every) { while (true) { value = Instant.now(); delay(every.toMillis() - System.currentTimeMillis() % every.toMillis() + 5) } }
    return t
}
@Composable fun announce(): (String) -> Unit { val v = LocalView.current; return { @Suppress("DEPRECATION") v.announceForAccessibility(it) } }
