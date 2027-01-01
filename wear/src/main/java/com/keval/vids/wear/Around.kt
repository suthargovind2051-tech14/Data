package com.keval.vids.wear

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withTimeoutOrNull

/** What's around the watch: earbuds, internet, how loud it is. A stand-in in tests. */
interface Around {
    /** Called when the watch goes over to another connection. */
    var moved: () -> Unit
    val buds: StateFlow<Boolean>
    val online: StateFlow<Boolean>
    val volume: StateFlow<Int>
    val volumeMax: Int
    fun volume(step: Int)
    /** Wi-Fi for a video, when there is one: waits a moment for it. [releaseWifi] when it's no longer needed. */
    suspend fun wifi()
    fun releaseWifi()
}

class RealAround(context: Context) : Around {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val net = context.getSystemService(ConnectivityManager::class.java)
    override val buds = MutableStateFlow(false)
    override val online = MutableStateFlow(false)
    override val volume = MutableStateFlow(audio.getStreamVolume(AudioManager.STREAM_MUSIC))
    @Volatile override var moved: () -> Unit = {}
    override val volumeMax: Int = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)

    init {
        look()
        audio.registerAudioDeviceCallback(object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>?) = look()
            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>?) = look()
        }, null)
        online.value = net.getNetworkCapabilities(net.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        runCatching {
            net.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) { moved(); online.value = true }
                override fun onLost(network: Network) { online.value = false }
            })
        }
    }

    private fun look() {
        buds.value = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type in OUTSIDE }
        volume.value = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
    }

    override fun volume(step: Int) {
        runCatching {
            if (step == 1 || step == -1) audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (step > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, 0)
            else audio.setStreamVolume(AudioManager.STREAM_MUSIC, (audio.getStreamVolume(AudioManager.STREAM_MUSIC) + step).coerceIn(0, volumeMax), 0)
        }
        volume.value = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
    }

    private var asked: ConnectivityManager.NetworkCallback? = null

    override suspend fun wifi() {
        if (asked != null) return
        if (net.getNetworkCapabilities(net.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) return
        val got = CompletableDeferred<Unit>()
        val cb = object : ConnectivityManager.NetworkCallback() {
            // YouTube's links only work from the address they were asked for from, so everything goes the same way.
            override fun onAvailable(network: Network) { net.bindProcessToNetwork(network); moved(); online.value = true; got.complete(Unit) }
            override fun onLost(network: Network) { net.bindProcessToNetwork(null); moved(); online.value = net.activeNetwork != null }
            override fun onUnavailable() { got.complete(Unit) }
        }
        asked = cb
        val want = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build()
        runCatching { net.requestNetwork(want, cb, WAIT_MS.toInt()) }.onFailure { asked = null; return }
        withTimeoutOrNull(WAIT_MS + 1_000) { got.await() }
    }

    override fun releaseWifi() {
        asked?.let { runCatching { net.unregisterNetworkCallback(it) }; net.bindProcessToNetwork(null); moved() }
        asked = null
    }

    private companion object {
        const val WAIT_MS = 6_000L
        val OUTSIDE = setOf(
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER,
            AudioDeviceInfo.TYPE_HEARING_AID, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET,
        )
    }
}
