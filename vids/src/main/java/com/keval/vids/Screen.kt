package com.keval.vids

import android.app.UiModeManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.BatteryManager
import android.view.InputDevice
import com.keval.music.core.vids.ScreenFacts

private val TV_FEATURES = listOf(PackageManager.FEATURE_LEANBACK, "android.software.leanback_only", "android.hardware.type.television", "com.google.android.tv", "amazon.hardware.fire_tv")

/** What this device is, for choosing between the TV view and the touch one. */
fun screenFacts(c: Context): ScreenFacts {
    val pm = c.packageManager
    val conf = c.resources.configuration
    val mode = (c.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager)?.currentModeType ?: Configuration.UI_MODE_TYPE_NORMAL
    // What Android sees plugged in, not what the maker says: cheap boxes claim a touchscreen they don't have.
    val panel = runCatching {
        InputDevice.getDeviceIds().toList().mapNotNull { InputDevice.getDevice(it) }
            .any { d -> !d.isVirtual && d.sources and InputDevice.SOURCE_TOUCHSCREEN == InputDevice.SOURCE_TOUCHSCREEN }
    }.getOrDefault(false)
    val battery = runCatching {
        c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let { it.getBooleanExtra(BatteryManager.EXTRA_PRESENT, true) }
    }.getOrNull() ?: true
    return ScreenFacts(
        tvMode = mode == Configuration.UI_MODE_TYPE_TELEVISION || conf.uiMode and Configuration.UI_MODE_TYPE_MASK == Configuration.UI_MODE_TYPE_TELEVISION,
        tvFeature = TV_FEATURES.any { pm.hasSystemFeature(it) },
        touchPanel = panel,
        touchClaimed = pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN) && conf.touchscreen != Configuration.TOUCHSCREEN_NOTOUCH,
        phone = pm.hasSystemFeature(PackageManager.FEATURE_TELEPHONY),
        battery = battery,
        carOrPc = mode == Configuration.UI_MODE_TYPE_CAR || pm.hasSystemFeature("android.hardware.type.automotive") || pm.hasSystemFeature("android.hardware.type.pc") || pm.hasSystemFeature("org.chromium.arc"),
        wide = conf.orientation == Configuration.ORIENTATION_LANDSCAPE,
    )
}
