package com.keval.vids

import com.keval.vids.player.voice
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
import com.keval.music.core.vids.PlaylistItem
import com.keval.music.core.vids.Screens
import com.keval.music.core.vids.Video
import com.keval.vids.ui.AppModel
import com.keval.vids.ui.Host
import com.keval.vids.ui.LayoutQuestion
import com.keval.vids.ui.Nav
import com.keval.vids.ui.Page
import com.keval.vids.ui.Root
import com.keval.vids.ui.TvRoot
import com.keval.vids.ui.VidsTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity(), Host {
    private val nav = Nav()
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
        if (!said.isNullOrBlank()) onVoice?.invoke(said)
        onVoice = null
    }
    private val notifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        model = AppModel(lifecycleScope) { isTv }
        handle(intent)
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
                if (askLayout.value && !nav.watchOpen) LayoutQuestion(tv, onAnswer = { change ->
                    askLayout.value = false
                    if (change) app.settings.layout.value = if (tv) Screens.TOUCH else Screens.TV
                })
            }
        }
        // Sign in on Google's page inside the app when a screen asks; YouTube sync while the app is open.
        lifecycleScope.launch {
            app.account.signInRequests.collect {
                startActivity(Intent(this@MainActivity, com.keval.vids.ui.SignInActivity::class.java))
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
        // New versions of the app: looked for when it opens, never while it's in the background.
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { delay(2_500); app.updater.check() } }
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
            app.player.playing.combine(app.player.watch) { p, w -> p to w }.collect { updatePip() }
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
            playFromVoice(intent)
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
            id != null -> nav.openVideo(Video(id, ""))
            list != null -> nav.push(Page.PlaylistOf(PlaylistItem("https://www.youtube.com/playlist?list=$list", "Playlist")))
            Regex("youtube\\.com/(@|channel/|c/|user/)").containsMatchIn(url) -> nav.openChannel(url.substringBefore('?'), "Channel")
        }
    }

    /** "Play ... on the app", from the assistant. */
    private fun playFromVoice(intent: Intent) {
        val query = intent.getStringExtra(SearchManager.QUERY)
        val extras = intent.extras
        lifecycleScope.launch {
            val q = withContext(Dispatchers.IO) { runCatching { app.voice(query, extras) }.getOrNull() }
            if (q != null) app.player.pick(q.videos[q.index], queue = q.videos.takeIf { it.size > 1 }, from = q.from)
            else Toast.makeText(this@MainActivity, "Couldn't find that. Try other words.", Toast.LENGTH_LONG).show()
        }
    }

    // ---- Remote or finger ----

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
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
        !isTv && app.settings.pip.value && nav.watchOpen && app.player.exo.isPlaying && app.player.watch.value != null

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
        if (isTv || app.player.watch.value == null) return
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
        app.player.onForeground()
    }

    override fun onStop() {
        super.onStop()
        app.library.saveNow()
        when {
            // On a TV, leaving the app (Home on the remote) stops the video.
            isTv -> app.player.exo.pause()
            !isInPictureInPictureMode -> app.player.onBackground()
        }
    }

    // ---- Host ----

    override fun setFullscreen(on: Boolean) {
        if (isTv) return
        // A screen that is wide by nature (a rear seat screen, a tablet in a dock) never turns.
        if (!wideByNature()) requestedOrientation = if (on) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        hideBars(on)
    }

    private fun wideByNature(): Boolean {
        @Suppress("DEPRECATION")
        val turned = windowManager.defaultDisplay.rotation.let { it == Surface.ROTATION_90 || it == Surface.ROTATION_270 }
        val wide = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        return wide != turned
    }

    override fun hideBars(hide: Boolean) {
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
        onVoice = onResult
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Search ${BuildConfig.APP_NAME}")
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
    }
}
