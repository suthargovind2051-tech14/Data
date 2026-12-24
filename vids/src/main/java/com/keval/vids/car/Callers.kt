package com.keval.vids.car

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Process
import androidx.media3.session.MediaSession

/**
 * Who may look through your library: this app, the system, Android Auto and Google's assistant
 * and watch apps. Other apps on the phone can play and pause, but not read your history.
 */
object Callers {
    private val NAMES = setOf(
        "com.google.android.projection.gearhead", // Android Auto
        "com.google.android.googlequicksearchbox", // Google and its assistant
        "com.google.android.apps.bard", // Gemini
        "com.google.android.apps.googleassistant",
        "com.google.android.carassistant",
        "com.google.android.wearable.app",
        "com.google.android.apps.wearables.maestro.companion",
        "com.google.android.mediasimulator",
    )

    /** Android Auto's own link, there for as long as the phone is connected to the car. */
    fun isCar(who: MediaSession.ControllerInfo): Boolean = who.packageName == "com.google.android.projection.gearhead" || who.packageName == "com.google.android.mediasimulator"

    fun mayBrowse(context: Context, who: MediaSession.ControllerInfo): Boolean =
        who.uid == Process.myUid() || who.uid == Process.SYSTEM_UID || who.isTrusted || known(context, who.packageName)

    /** One of the names above, really that app: part of the system, or installed by Google Play. */
    private fun known(context: Context, name: String): Boolean {
        val pm = context.packageManager
        val info = runCatching { pm.getApplicationInfo(name, 0) }.getOrNull() ?: return false
        val system = info.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
        if (name !in NAMES) return system && (name.startsWith("com.android.") || name.startsWith("android") || "car" in name.split('.'))
        @Suppress("DEPRECATION")
        return system || runCatching { pm.getInstallerPackageName(name) }.getOrNull() == "com.android.vending"
    }
}
