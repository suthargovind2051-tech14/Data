package com.keval.vids.data

import android.content.Context
import android.telephony.TelephonyManager
import java.util.Locale

/**
 * The country to ask YouTube as. YouTube itself goes by where you are, not by the device's
 * language: the mobile network says it best, then the time zone (a TV or a car screen is often
 * left in American English), then the language setting.
 */
fun country(app: Context): String {
    val network = runCatching { app.getSystemService(TelephonyManager::class.java)?.networkCountryIso }.getOrNull()
    val zone = runCatching { android.icu.util.TimeZone.getRegion(java.util.TimeZone.getDefault().id) }.getOrNull()
    return listOf(network, zone, Locale.getDefault().country).firstNotNullOfOrNull { c -> c?.uppercase(Locale.ROOT)?.takeIf { it.length == 2 && it.all { l -> l in 'A'..'Z' } } } ?: "IN"
}
