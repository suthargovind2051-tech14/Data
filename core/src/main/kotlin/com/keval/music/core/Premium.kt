package com.keval.music.core

import kotlinx.serialization.Serializable

/**
 * Vibe Music Premium, as the website sets it (the "premium" part of latest/version.json). Off
 * until [enabled] is switched on; then the [features] listed need Premium, and people without
 * it are asked to subscribe when they open the app and when they use one of them.
 */
@Serializable
data class PremiumPlan(
    /** The switch: false and everything is free, as today. */
    val enabled: Boolean = false,
    /** Which features need Premium ([PremiumFeatures] keys). */
    val features: List<String> = PremiumFeatures.ALL,
    val title: String = "Vibe Music Premium",
    /** "₹99 a month", shown as written. */
    val price: String = "",
    /** A line under the title (left out: a standard one). */
    val message: String = "",
    /**
     * Where Subscribe goes: a payment page, a payment link or a upi:// link. {uid} and {email}
     * are filled in with the person's account, so a payment can be matched to them. Left out:
     * the website's Premium page.
     */
    val payUrl: String = "",
    /** Ask people without Premium each time they open the app (not only when they tap a feature). */
    val askOnOpen: Boolean = true,
    /**
     * Premium for some people only: their keys ([PremiumFeatures.personKey]). They get the locks
     * and the popup even while [enabled] is off; everyone else stays free.
     */
    val lockedFor: List<String> = emptyList(),
)

/** The features Premium can cover, by the keys the website uses. */
object PremiumFeatures {
    const val DOWNLOAD = "download"
    const val ROOM_CREATE = "room_create"
    const val SHARED_PLAYLIST = "shared_playlist"
    const val COPY_PLAYLIST = "copy_playlist"
    const val IMPORT = "import_playlists"
    const val STATS = "listening_stats"

    val ALL = listOf(DOWNLOAD, ROOM_CREATE, SHARED_PLAYLIST, COPY_PLAYLIST, IMPORT, STATS)

    /** How each one is described to people. */
    fun label(key: String): String = when (key) {
        DOWNLOAD -> "Download songs to play offline"
        ROOM_CREATE -> "Start Jam rooms"
        SHARED_PLAYLIST -> "Make playlists with friends"
        COPY_PLAYLIST -> "Save copies of friends' playlists"
        IMPORT -> "Import playlists from other apps"
        STATS -> "Your listening stats"
        else -> key
    }

    /** Premium is switched on for this person: for everyone, or for them by name ([PremiumPlan.lockedFor]). */
    fun appliesTo(plan: PremiumPlan?, uid: String?): Boolean =
        plan != null && (plan.enabled || (uid != null && personKey(uid) in plan.lockedFor))

    /** True when [feature] needs Premium for this person and they don't have it. */
    fun locked(plan: PremiumPlan?, feature: String, premium: Boolean, uid: String? = null): Boolean =
        appliesTo(plan, uid) && !premium && feature in plan!!.features

    /**
     * A person's key for [PremiumPlan.lockedFor]: from their account id, so the website's file
     * names no one (tools/premium/grant.py prints it).
     */
    fun personKey(uid: String): String =
        java.security.MessageDigest.getInstance("SHA-256").digest("vibe-person:$uid".toByteArray())
            .joinToString("") { "%02x".format(it) }.take(16)

    /** A phone's key, from its Android ID: Premium is linked to one phone (and one account). */
    fun deviceKey(androidId: String): String =
        java.security.MessageDigest.getInstance("SHA-256").digest("vibe-device:$androidId".toByteArray())
            .joinToString("") { "%02x".format(it) }.take(16)

    /** [PremiumPlan.payUrl] for this person ({uid} and {email} filled in), or [fallback]. */
    fun payLink(plan: PremiumPlan, uid: String?, email: String?, fallback: String): String {
        val url = plan.payUrl.trim().ifBlank { return fallback }
        fun enc(v: String?) = java.net.URLEncoder.encode(v.orEmpty(), "UTF-8").replace("+", "%20")
        return url.replace("{uid}", enc(uid)).replace("{email}", enc(email))
    }
}

/**
 * Someone's Premium, as the owner set it (premium/{uid} in the database): for their account, and
 * when [device] is set, only on that phone ([PremiumFeatures.deviceKey]).
 */
data class PremiumGrant(val active: Boolean, val until: Long = 0, val device: String = "") {
    /** On, and not past [until] (0: no end). */
    fun isOn(now: Long): Boolean = active && (until == 0L || now < until)

    /** On for this account on the phone with [deviceKey]. */
    fun isOn(now: Long, deviceKey: String): Boolean = isOn(now) && (device.isBlank() || device == deviceKey)

    /** On, but linked to another phone. */
    fun onOtherPhone(now: Long, deviceKey: String): Boolean = isOn(now) && device.isNotBlank() && device != deviceKey
}
