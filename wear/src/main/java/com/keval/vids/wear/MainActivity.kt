package com.keval.vids.wear

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognizerIntent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import androidx.wear.ambient.AmbientLifecycleObserver

class MainActivity : ComponentActivity(), Host {
    private val app get() = application as WatchApp
    private val nav = Nav()
    private var dim by mutableStateOf(false)
    private var seen by mutableStateOf(false)
    private var got: (String) -> Unit = {}
    private val ear = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }?.let(got)
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        // Stays on screen, dimmed, with your wrist down.
        runCatching {
            lifecycle.addObserver(AmbientLifecycleObserver(this, object : AmbientLifecycleObserver.AmbientLifecycleCallback {
                override fun onEnterAmbient(ambientDetails: AmbientLifecycleObserver.AmbientDetails) { dim = true }
                override fun onExitAmbient() { dim = false }
            }))
        }
        if (state == null) told(intent)
        setContent { App(app.deck, nav, this, dim, seen) }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); told(intent) }

    /** Opened from the tile or the watch face, for something to do. */
    private fun told(i: Intent) {
        val what = i.getStringExtra(Face.DO) ?: return
        i.removeExtra(Face.DO)
        lifecycleScope.launch {
            val d = app.deck
            // Whether the phone is there decides where it plays.
            if (d.state.value.video == null) d.glance()
            val there = when (what) {
                Face.PLAY -> d.resume()
                Face.LIKED -> { d.liked(); true }
                Face.MIX -> { d.mix(); d.canMix }
                else -> d.state.value.video != null || d.music()
            }
            nav.home(d.state.value.let { it.video != null && !it.song }); if (there) nav.go(Page.Now)
        }
    }

    override fun onStart() { super.onStart(); seen = true; app.deck.opened() }
    override fun onStop() { seen = false; app.deck.closed(); super.onStop() }

    override fun listen(got: (String) -> Unit) {
        this.got = got
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_PROMPT, "Say a song or singer")
        try { ear.launch(i) } catch (e: ActivityNotFoundException) { say("This watch has no voice typing") }
    }

    /** The watch's own page to connect earbuds, which closes by itself once they are. */
    override fun connectBuds() = go(
        Intent(Settings.ACTION_BLUETOOTH_SETTINGS).putExtra("EXTRA_CONNECTION_ONLY", true).putExtra("EXTRA_CLOSE_ON_CONNECT", true).putExtra("android.bluetooth.devicepicker.extra.FILTER_TYPE", 1),
        Intent(Settings.ACTION_SETTINGS),
    )
    override fun joinWifi() = go(Intent("com.google.android.clockwork.settings.connectivity.wifi.ADD_NETWORK_SETTINGS"), Intent(Settings.ACTION_WIFI_SETTINGS), Intent(Settings.ACTION_SETTINGS))
    private fun go(vararg ways: Intent) { if (ways.none { i -> runCatching { startActivity(i) }.isSuccess }) say("Open the watch's settings for this") }
    private fun say(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()

    override fun awake(on: Boolean) { if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    override fun leave() { moveTaskToBack(true) }
}
