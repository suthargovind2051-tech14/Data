package com.cricketcoach.app.data

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import com.cricketcoach.app.R

/** the home screen icon. Android keeps the choice, so there is nothing to store. */
enum class AppIcon(val label: String, val icon: Int, val art: Int, private val alias: String, private val byDefault: Boolean = false) {
    ONTIME("On time", R.mipmap.ic_ontime, R.mipmap.ic_ontime_art, "IconOnTime", true), SWING("Swing", R.mipmap.ic_swing, R.mipmap.ic_swing_art, "IconSwing"), GOLD("Gold", R.mipmap.ic_gold, R.mipmap.ic_gold_art, "IconGold");

    private fun name(ctx: Context) = ComponentName(ctx.packageName, "com.cricketcoach.app.$alias")
    private fun state(ctx: Context) = ctx.packageManager.getComponentEnabledSetting(name(ctx))
    fun isOn(ctx: Context) = when (state(ctx)) { PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> byDefault; PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true; else -> false }

    companion object {
        /** the one that was picked, else the default */
        fun current(ctx: Context) = entries.firstOrNull { it.state(ctx) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED } ?: entries.firstOrNull { it.isOn(ctx) } ?: ONTIME
        /** switches the new one on before the old one off, so the app never disappears */
        fun choose(ctx: Context, icon: AppIcon) {
            (listOf(icon) + entries.filter { it != icon }).forEach { if (it.isOn(ctx) != (it == icon)) ctx.packageManager.setComponentEnabledSetting(it.name(ctx), if (it == icon) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP) }
        }
        /** an update can bring a new default next to an earlier choice: keep the choice, show one icon */
        fun tidy(ctx: Context) { if (entries.count { it.isOn(ctx) } != 1) choose(ctx, current(ctx)) }
    }
}
