package com.keval.vids.data

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import com.keval.vids.R

/**
 * The logos to choose from. Each is an entry of its own in the manifest (an activity-alias), and
 * the one that's switched on is what the home screen shows. [alias] of the first is the name the
 * app's only activity had up to 1.0.117, so an icon already on a home screen stays where it is.
 */
enum class Logo(val title: String, val mark: Int, internal val alias: String) {
    TWO("Two as one", R.drawable.brand_mark, "MainActivity"),
    LAYERS("Layers", R.drawable.brand_mark_layers, "LogoLayers"),
    TWINS("Glass twins", R.drawable.brand_mark_twins, "LogoTwins"),
    DAWN("Dawn", R.drawable.brand_mark_dawn, "LogoDawn");

    companion object {
        fun of(n: Int) = entries.getOrElse(n) { TWO }

        /**
         * Puts the chosen logo on the home screen. Android may drop the app from the recent apps
         * when its entry changes, so this waits until you've left the app and nothing plays.
         */
        fun show(context: Context, chosen: Logo) {
            val pm = context.packageManager
            fun name(l: Logo) = ComponentName(context.packageName, "com.keval.vids.${l.alias}")
            fun on(l: Logo) = when (pm.getComponentEnabledSetting(name(l))) {
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> l == TWO
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                else -> false
            }
            // The new one first, so there's never a moment without any.
            for (l in listOf(chosen) + (entries - chosen)) {
                val want = l == chosen
                if (on(l) != want) runCatching {
                    pm.setComponentEnabledSetting(name(l), if (want) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
                }.onFailure { return }
            }
        }
    }
}
