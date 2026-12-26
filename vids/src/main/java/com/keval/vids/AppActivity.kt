package com.keval.vids

import com.keval.vids.data.Logo
import com.keval.vids.player.asked
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import android.widget.Toast
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import android.provider.MediaStore
import android.app.SearchManager
import android.Manifest
import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.speech.RecognizerIntent
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.keval.music.core.YouTubeLinks
import com.keval.music.core.vids.CarAsk
import com.keval.music.core.vids.CarQueue
import com.keval.music.core.vids.CarVoice
import com.keval.music.core.vids.PlaylistItem
import com.keval.music.core.vids.VidsText
import com.keval.music.core.vids.VoiceAct
import com.keval.music.core.vids.Screens
import com.keval.music.core.vids.Video
import com.keval.vids.ui.AppModel
import com.keval.vids.ui.Host
import com.keval.vids.ui.LayoutQuestion
import com.keval.vids.ui.Nav
import com.keval.vids.ui.Page
import com.keval.vids.ui.Root
import com.keval.vids.ui.SideTheme
import com.keval.vids.ui.TvRoot
import com.keval.vids.ui.VidsTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class AppActivity : ComponentActivity(), Host {
    private val nav by lazy { Nav(if (app.settings.music.value) Nav.MUSIC else 0) }
    private lateinit var model: AppModel
    private val inPip = mutableStateOf(false)
    private val app get() = VidsApp.app
    private var onVoice: ((String) -> Unit)? = null

    /** The TV layout or the touch one: your choice in Settings, or what this device looks like. */
    private val facts by lazy { screenFacts(this) }
    private val isTv: Boolean get() = Screens.isTv(app.settings.layout.value, facts)

    /** Asks once whether to change layout: a remote on the touch one, a finger on the TV one. */
    private val askLayout = mutableStateOf(false)
    private var touched = false

    private val voice = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val said = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        val then = onVoice
        onVoice = null
        if (!said.isNullOrBlank() && then != null) heard(said, then)
    }
    private val notifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        model = AppModel(lifecycleScope) { isTv }
        // Coming back after Android closed the app, or from the list of recent apps, isn't asking again.
        if (savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) handle(intent)
        fastScreen(true)
        setContent {
            val theme by app.settings.theme.flow.collectAsState()
            val layout by app.settings.layout.flow.collectAsState()
            val tv = Screens.isTv(layout, facts)
            LaunchedEffect(tv) {
                // The TV layout is always wide, also on a tablet or phone that shows it by choice.
                requestedOrientation = if (tv) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                hideBars(tv)
            }
            val dark = tv || when (theme) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }
            VidsTheme(dark) {
                if (tv) TvRoot(nav, model, this) else Root(nav, model, this, inPip.value)
                if (tv) com.keval.vids.ui.TvCode()
                if (askLayout.value && !nav.watchOpen) SideTheme(nav.music) { LayoutQuestion(tv, onAnswer = { change ->
                    askLayout.value = false
                    if (change) app.settings.layout.value = if (tv) Screens.TOUCH else Screens.TV
                }) }
            }
        }
        // Sign in on Google's page inside the app when a screen asks; YouTube sync while the app is open.
        lifecycleScope.launch {
            app.account.signInRequests.collect {
                startActivity(Intent(this@AppActivity, com.keval.vids.ui.SignInActivity::class.java))
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    app.account.sync()
                    delay(com.keval.vids.data.YtAccount.EVERY_MS)
                }
            }
        }
        // While Duet is on a TV's screen, a phone on the same Wi-Fi can send it something to play.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                try { combine(app.settings.fromPhone.flow, app.settings.layout.flow) { on, _ -> on && isTv }.collect { if (it) app.receiver.start() else app.receiver.stop() } } finally { app.receiver.stop() }
            }
        }
        // New versions of the app: looked for when it opens and every hour while it's open. While it's closed, News does.
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { delay(2_000); while (true) { app.updater.check(); delay(com.keval.vids.data.Updater.EVERY_MS + 1_000) } } }
        // A video picked in the car or by voice shows its picture here too, when the app is open.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                app.player.picks.collect { n ->
                    if (n != picksSeen && app.player.video.value != null) nav.watchOpen = true
                    picksSeen = n
                }
            }
        }
        // Keep the picture in picture settings in step with what's playing.
        lifecycleScope.launch {
            combine(app.player.playing, app.player.watch, app.player.picture) { p, w, _ -> p to w }.collect { updatePip() }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private var picksSeen = 0

    private fun handle(intent: Intent?) {
        intent ?: return
        if (intent.action == MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH) {
            val query = intent.getStringExtra(SearchManager.QUERY)
            val extras = intent.extras
            playAsked { menus.asked(query, extras) }
            return
        }
        if (intent.action == Intent.ACTION_SEARCH || intent.action == GOOGLE_SEARCH) {
            nav.look(CarVoice.clean(intent.getStringExtra(SearchManager.QUERY), BuildConfig.APP_NAME))
            return
        }
        if (intent.getBooleanExtra(EXTRA_OPEN_UPDATE, false)) {
            nav.watchOpen = false
            if (nav.stack.lastOrNull() != Page.Update) nav.push(Page.Update)
            return
        }
        if (intent.getBooleanExtra(EXTRA_OPEN_WATCH, false) && app.player.video.value != null) {
            nav.watchOpen = true
            return
        }
        val text = intent.dataString ?: intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
        val url = Regex("https?://\\S+").find(text)?.value ?: text
        val id = YouTubeLinks.videoId(url) ?: Regex("(?:v=|/shorts/|youtu\\.be/|/live/)([A-Za-z0-9_-]{11})").find(url)?.groupValues?.get(1)
        val list = Regex("[?&]list=([A-Za-z0-9_-]+)").find(url)?.groupValues?.get(1)
        when {
            id != null -> nav.openVideo(Video(id, ""), startMs = com.keval.music.core.vids.LinkTime.of(url)?.let { it * 1000 })
            list != null -> nav.push(Page.PlaylistOf(PlaylistItem("https://www.youtube.com/playlist?list=$list", "Playlist")))
            Regex("youtube\\.com/(@|channel/|c/|user/)").containsMatchIn(url) -> nav.openChannel(url.substringBefore('?'), "Channel")
        }
    }

    /** What you ask for is looked up on the side of the app you're on. */
    private val menus get() = if (nav.music) app.car else app.videoMenus

    /** "Play ..." from the assistant or the app's own microphone. */
    private fun playAsked(reply: String? = null, find: () -> CarQueue?) {
        lifecycleScope.launch {
            val found = withContext(Dispatchers.IO) { runCatching(find) }
            val q = found.getOrNull()
            if (q != null) { if (q.song) app.player.pickSong(q.videos[q.index], q.videos.takeIf { it.size > 1 }, q.from, title = q.title)
                else app.player.pick(q.videos[q.index], queue = q.videos.takeIf { it.size > 1 }, from = q.from)
                nav.watchOpen = true
            }
            val words = if (q != null) reply else found.exceptionOrNull()?.let { VidsText.problem(it, "Couldn't load this. Check your connection.") } ?: "Couldn't find that. Try other words."
            if (q == null && words != null) say(words)
            // Only the app's own microphone gets an answer out loud: the assistant speaks for itself.
            if (reply != null && words != null && app.settings.speak.value) app.speaker.say(words)
        }
    }

    private fun say(words: String) = Toast.makeText(this, words, Toast.LENGTH_SHORT).show()

    /** Said to the app's microphone: something to do, something to play, or something to look for. */
    @androidx.annotation.VisibleForTesting
    internal fun heard(words: String, look: (String) -> Unit) {
        val player = app.player
        when (val act = CarVoice.act(words, BuildConfig.APP_NAME, playing = player.video.value != null)) {
            VoiceAct.Pause -> { player.exo.pause(); say("Paused") }
            VoiceAct.Resume -> { if (!player.exo.isPlaying) player.toggle(); nav.watchOpen = true }
            VoiceAct.Next -> { player.next(); nav.watchOpen = true }
            VoiceAct.Previous -> { player.back(); nav.watchOpen = true }
            VoiceAct.Restart -> { player.exo.seekTo(0); player.exo.play(); nav.watchOpen = true }
            is VoiceAct.Seek -> {
                val sec = act.seconds.takeIf { it > 0 } ?: app.settings.skipSec.value
                player.seekBy(act.side * sec * 1000L)
                nav.watchOpen = true
                say(if (act.side > 0) "$sec seconds ahead" else "$sec seconds back")
            }
            is VoiceAct.Play -> { (act.ask as? CarAsk.Search)?.let { say("Looking for ${it.query}") }; playAsked(CarVoice.reply(act.ask, BuildConfig.APP_NAME)) { menus.voice(act.ask) } }
            is VoiceAct.Open -> when (act.ask) {
                CarAsk.Liked -> nav.push(if (nav.music) Page.MusicOf(com.keval.music.core.vids.MusicCatalog.LIKED) else Page.Saved("liked"))
                CarAsk.Later -> nav.push(Page.Saved("later"))
                CarAsk.History -> nav.push(if (nav.music) Page.Played else Page.Saved("history"))
                else -> { nav.watchOpen = false; nav.goTab(2) }
            }
            is VoiceAct.Look -> look(act.query)
        }
    }

    /** Asked for in drive mode: nothing opens over the big buttons, it just plays. */
    fun driveAsk(words: String) = heard(words) { q -> playAsked(CarVoice.reply(CarAsk.Search(q), BuildConfig.APP_NAME)) { menus.voice(CarAsk.Search(q)) } }

    /** The microphone or search button on a remote or a keyboard. */
    private fun listen() {
        if (Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).resolveActivity(packageManager) == null) nav.look(null)
        else voiceSearch { nav.look(it) }
    }

    @androidx.annotation.VisibleForTesting
    internal fun look(query: String) = nav.look(query)

    override fun onSearchRequested(): Boolean { listen(); return true }

    // ---- Remote or finger ----

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // Google TV keeps its microphone button for its own assistant; many other boxes pass theirs on to the app.
        if (event.keyCode == KeyEvent.KEYCODE_SEARCH || event.keyCode == KeyEvent.KEYCODE_VOICE_ASSIST || event.keyCode == KeyEvent.KEYCODE_ASSIST) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) listen()
            return true
        }
        val arrow = event.keyCode in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_CENTER
        // Many TV boxes say they're tablets. Someone steering the touch layout with a remote most likely wants the TV one.
        if (arrow && event.action == KeyEvent.ACTION_DOWN && !isTv && !touched && !nav.watchOpen && resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) offerLayout()
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.isFromSource(InputDevice.SOURCE_TOUCHSCREEN) && ev.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER) {
            touched = true
            if (isTv && !nav.watchOpen && ev.actionMasked == MotionEvent.ACTION_UP) offerLayout()
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun offerLayout() {
        if (app.settings.layout.value != Screens.AUTO || app.settings.layoutAsked.value) return
        app.settings.layoutAsked.value = true
        askLayout.value = true
    }

    // ---- Picture in picture ----

    private fun wantsPip(): Boolean =
        !isTv && app.settings.pip.value && nav.watchOpen && app.player.exo.isPlaying && app.player.watch.value != null && !app.player.coverOnly

    private fun pipParams(auto: Boolean): PictureInPictureParams {
        val size = app.player.exo.videoSize
        val ratio = if (size.width > 0 && size.height > 0) {
            val r = size.width.toFloat() / size.height
            when {
                r > 2.39f -> Rational(239, 100)
                r < 1 / 2.39f -> Rational(100, 239)
                else -> Rational(size.width, size.height)
            }
        } else Rational(16, 9)
        val b = PictureInPictureParams.Builder().setAspectRatio(ratio)
        com.keval.vids.ui.PictureAt.rect?.let { b.setSourceRectHint(it) }
        if (Build.VERSION.SDK_INT >= 31) {
            b.setAutoEnterEnabled(auto)
            b.setSeamlessResizeEnabled(true)
        }
        return b.build()
    }

    private fun updatePip() {
        runCatching { setPictureInPictureParams(pipParams(wantsPip())) }
    }

    override fun enterPip() {
        if (isTv || app.player.watch.value == null || app.player.coverOnly) return
        runCatching { enterPictureInPictureMode(pipParams(wantsPip())) }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT < 31 && wantsPip()) enterPip()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPip.value = isInPictureInPictureMode
        if (!isInPictureInPictureMode) {
            // Closing the small window (rather than opening the app) stops the video.
            lifecycleScope.launch {
                delay(400)
                if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) app.player.exo.pause()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        app.screens++
        app.player.onForeground()
    }

    override fun onStop() {
        super.onStop()
        app.screens--
        app.library.saveNow()
        if (app.playerNow != null) app.months.save()
        when {
            // On a TV, leaving the app (Home on the remote) stops the video.
            isTv -> app.player.exo.pause()
            !isInPictureInPictureMode -> app.player.onBackground()
        }
        // A moment later, as the sign-in page is a screen of the app too.
        if (!isChangingConfigurations) window.decorView.postDelayed({
            val me = android.app.ActivityManager.RunningAppProcessInfo().also(android.app.ActivityManager::getMyMemoryState)
            if (app.screens <= 0 && me.importance > android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE && !app.player.playing.value) Logo.show(app, Logo.of(app.settings.logo.value))
        }, 1_500)
    }

    // ---- Host ----

    override fun setFullscreen(on: Boolean, upright: Boolean) {
        if (!on || !upright || isTv) setFullscreen(on) else hideBars(true)
    }

    override fun setFullscreen(on: Boolean) {
        if (isTv) return
        // A screen that is wide by nature (a rear seat screen, a tablet in a dock) never turns. A tablet held upright does.
        val wide = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        if (!on || !wide || !wideByNature()) requestedOrientation = if (on) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        hideBars(on)
    }

    private fun wideByNature(): Boolean {
        @Suppress("DEPRECATION")
        val turned = windowManager.defaultDisplay.rotation.let { it == Surface.ROTATION_90 || it == Surface.ROTATION_270 }
        val wide = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        return wide != turned
    }

    /** Pages move at the screen's full speed; some phones hold apps at 60 otherwise. A video in full screen sets its own pace. */
    private fun fastScreen(on: Boolean) {
        if (isTv) return
        @Suppress("DEPRECATION") val d = windowManager.defaultDisplay
        val now = d.mode ?: return
        val best = d.supportedModes.filter { it.physicalWidth == now.physicalWidth && it.physicalHeight == now.physicalHeight }.maxByOrNull { it.refreshRate } ?: return
        val id = if (on) best.modeId else 0
        if (window.attributes.preferredDisplayModeId != id) window.attributes = window.attributes.also { it.preferredDisplayModeId = id }
    }

    override fun hideBars(hide: Boolean) {
        fastScreen(!hide)
        val c = WindowCompat.getInsetsController(window, window.decorView)
        if (hide) {
            c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            c.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            c.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    override fun lightStatusBar(light: Boolean) {
        val c = WindowCompat.getInsetsController(window, window.decorView)
        c.isAppearanceLightStatusBars = light
        c.isAppearanceLightNavigationBars = light
    }

    override fun voiceSearch(onResult: (String) -> Unit) {
        // It shouldn't hear itself.
        app.speaker.stop()
        onVoice = onResult
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Say a song, a video, or \"next\"")
        when (app.settings.voiceLang.value) {
            1 -> i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
            2 -> i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
            // Where the recogniser can, it follows you from English into Hindi and back.
            else -> if (Build.VERSION.SDK_INT >= 34) i.putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_SWITCH, RecognizerIntent.LANGUAGE_SWITCH_BALANCED)
                .putStringArrayListExtra(RecognizerIntent.EXTRA_LANGUAGE_SWITCH_ALLOWED_LANGUAGES, arrayListOf(java.util.Locale.getDefault().toLanguageTag(), "en-IN", "hi-IN"))
        }
        runCatching { voice.launch(i) }.onFailure {
            onVoice = null
            Toast.makeText(this, "This device has no voice search.", Toast.LENGTH_LONG).show()
        }
    }

    override fun askNotifications() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            !asked
        ) {
            asked = true
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private var asked = false

    companion object {
        const val EXTRA_OPEN_WATCH = "openWatch"
        /** From the notification about a new version. */
        const val EXTRA_OPEN_UPDATE = "openUpdate"
        /** "Search ... on the app", from the assistant. */
        private const val GOOGLE_SEARCH = "com.google.android.gms.actions.SEARCH_ACTION"
    }
}
