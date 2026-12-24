package com.keval.vids

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.view.Display
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.keval.vids.ui.AppModel
import com.keval.vids.ui.Host
import com.keval.vids.ui.LocalInCar
import com.keval.vids.ui.Nav
import com.keval.vids.ui.Root
import com.keval.vids.ui.Type
import com.keval.vids.ui.V
import com.keval.vids.ui.VidsTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The app on the car's own screen while the car is parked. Android Auto opens it (Android 15 and
 * newer) and closes it when the car moves: that check is Android Auto's alone, and nothing here
 * looks for a way round it. The sound then goes on through [com.keval.vids.player.PlaybackService],
 * as in any music app. Signing in, permissions and other apps belong to the phone.
 */
class CarActivity : ComponentActivity(), Host {
    private val nav = Nav()
    private val app get() = VidsApp.app
    /** A few words over the page, for what the car's screen can't do. */
    private val note = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Opened on the phone itself by some launcher: that has its own screen.
        if (!onCarScreen()) {
            startActivity(Intent(this, MainActivity::class.java))
            finish()
            return
        }
        enableEdgeToEdge()
        val model = AppModel(lifecycleScope)
        // What's playing goes on here with its picture, from the same moment.
        nav.watchOpen = app.player.video.value != null
        setContent {
            VidsTheme(dark = true) {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    CompositionLocalProvider(LocalInCar provides true, LocalConfiguration provides sized(LocalConfiguration.current, maxWidth.value.toInt(), maxHeight.value.toInt())) {
                        Root(nav, model, this@CarActivity, inPip = false)
                        note.value?.let { words ->
                            LaunchedEffect(words) { delay(5_000); note.value = null }
                            Text(
                                words, style = Type.body, color = V.onInk,
                                modifier = Modifier.align(Alignment.BottomCenter).padding(20.dp).clip(RoundedCornerShape(12.dp)).background(V.on).padding(horizontal = 18.dp, vertical = 12.dp),
                            )
                        }
                    }
                }
            }
        }
        lifecycleScope.launch { app.account.signInRequests.collect { say("Open ${BuildConfig.APP_NAME} on your phone to sign in.") } }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) { app.account.syncIfStale(); delay(com.keval.vids.data.YtAccount.EVERY_MS) }
            }
        }
        // Something picked from Android Auto's lists or by voice while this is open.
        lifecycleScope.launch {
            var seen = app.player.picks.value
            app.player.picks.collect { n -> if (n != seen && app.player.video.value != null) nav.watchOpen = true; seen = n }
        }
    }

    /** Laid out for the space really given: Android Auto keeps margins on some wide and upright screens. */
    @Composable
    private fun sized(c: Configuration, w: Int, h: Int) = remember(c, w, h) {
        Configuration(c).apply { screenWidthDp = w; screenHeightDp = h; orientation = if (w > h) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT }
    }

    private fun onCarScreen(): Boolean {
        @Suppress("DEPRECATION")
        val d = if (Build.VERSION.SDK_INT >= 30) runCatching { display }.getOrNull() else windowManager.defaultDisplay
        return d != null && d.displayId != Display.DEFAULT_DISPLAY
    }

    fun say(words: String) { note.value = words }

    // The picture shows only while Android Auto lets this screen run: gone at the first sign of leaving, not once it's left.
    override fun onResume() {
        super.onResume()
        if (!isFinishing) app.player.onCarScreen(true, minOf(resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels))
    }

    override fun onPause() {
        app.player.onCarScreen(false)
        super.onPause()
    }

    override fun onStop() {
        super.onStop()
        app.library.saveNow()
    }

    // ---- Host ----

    override fun setFullscreen(on: Boolean) = Unit
    override fun hideBars(hide: Boolean) = Unit
    override fun enterPip() = Unit
    override fun askNotifications() = Unit
    override fun lightStatusBar(light: Boolean) = Unit
    override fun voiceSearch(onResult: (String) -> Unit) = say("Voice search is on your phone. Here you can type.")

    companion object {
        private fun name(c: Context) = ComponentName(c, CarActivity::class.java)

        /** Android Auto runs parked apps from Android 15 on. */
        val possible: Boolean get() = Build.VERSION.SDK_INT >= 35

        /** Whether Android Auto may list the app among those for a parked car. */
        fun isOffered(c: Context): Boolean = c.packageManager.getComponentEnabledSetting(name(c)) != PackageManager.COMPONENT_ENABLED_STATE_DISABLED

        fun offer(c: Context, on: Boolean) = c.packageManager.setComponentEnabledSetting(
            name(c), if (on) PackageManager.COMPONENT_ENABLED_STATE_DEFAULT else PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP,
        )
    }
}
