package com.keval.music.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/**
 * The newest Vibe Music, as published on the website (latest/version.json). The app checks it
 * when it opens: a newer version brings up a popup with its notes and a link to download it,
 * and [minVersionCode] or [blocked] stop older apps from being used at all until they update.
 */
@Serializable
data class AppRelease(
    val versionCode: Int,
    val versionName: String,
    /** A few short lines on what's new. */
    val notes: List<String> = emptyList(),
    /** Where to get it: the website's download page. */
    val url: String = "",
    /** The APK itself, downloaded by the app when Update is tapped. */
    val apk: String = "",
    /** How big the download is, in MB (0: not given). */
    val sizeMb: Double = 0.0,
    /** The APK's SHA-256, checked after the download (left out: not checked). */
    val apkSha256: String = "",
    /**
     * The APK in pieces on Google Drive, downloaded in order and joined (Drive takes files only a
     * few MB at a time). When there are parts they are used instead of [apk].
     */
    val parts: List<ApkPart> = emptyList(),
    /** Versions below this can't be used any more (they show only the way to update). */
    val minVersionCode: Int = 0,
    /** Every version stops until it updates (the switch to turn the app off). */
    val blocked: Boolean = false,
    /** What a stopped app says, instead of the usual line. */
    val message: String = "",
    /**
     * Popup or not, whatever the version number says: true shows it even for a small build,
     * false never does. Left out, only a bigger release line (1.1 to 1.2) brings the popup.
     */
    val announce: Boolean? = null,
    /** Vibe Music Premium: off unless the website switches it on. */
    val premium: PremiumPlan = PremiumPlan(),
)

/** One piece of the APK: where it is, its exact size and its SHA-256. */
@Serializable
data class ApkPart(val url: String = "", val size: Long = 0, val sha256: String = "")

/** Where the release the app uses was read. */
enum class ReleaseSource {
    /** The website's latest/version.json, with the admin panel's settings already on it. */
    WEBSITE,
    /** The public Google Doc on Drive, which holds the release as plain JSON. */
    DRIVE,
}

/** What this copy of the app has to do about [AppRelease]. */
enum class UpdateNeed {
    /** Up to date. */
    NONE,
    /** A newer build of the same release line: only "Update available" in the profile menu. */
    QUIET,
    /** A bigger release (or one announced): the popup, and the profile menu. */
    AVAILABLE,
    /** This version was stopped: only the way to update. */
    REQUIRED,
}

object AppReleases {
    private val json = Json { ignoreUnknownKeys = true }

    /** The release in [text], or null when it isn't one (an error page, a broken file). */
    fun parse(text: String?): AppRelease? =
        text?.let { runCatching { json.decodeFromString(AppRelease.serializer(), it) }.getOrNull() }
            ?.takeIf { it.versionCode > 0 && it.versionName.isNotBlank() }

    /**
     * The release JSON in a Google Doc's plain text export: from the first { to the last }, so a
     * byte order mark, a heading or blank lines around it don't matter. Curly quotes (what Docs
     * types when someone edits it by hand) are made straight when the text doesn't read as is.
     */
    fun fromDoc(text: String?): String? {
        val t = text ?: return null
        val a = t.indexOf('{')
        val b = t.lastIndexOf('}')
        if (a < 0 || b <= a) return null
        val body = t.substring(a, b + 1)
        if (parse(body) != null) return body
        val straight = body.replace('\u201C', '"').replace('\u201D', '"').replace('\u00A0', ' ')
        return straight.takeIf { parse(it) != null }
    }

    /**
     * The newer of the two answers (the website's and the Drive Doc's), or null when neither is a
     * release. The same version on both: the website's, which comes as one file.
     */
    fun pick(website: String?, drive: String?): Pair<ReleaseSource, String>? {
        val w = parse(website)
        val d = parse(drive)
        return when {
            d != null && (w == null || d.versionCode > w.versionCode) -> ReleaseSource.DRIVE to drive!!
            w != null -> ReleaseSource.WEBSITE to website!!
            else -> null
        }
    }

    /**
     * [release] with the admin panel's settings ([admin], the JSON saved in Firestore config/app)
     * on top, the way the website's version.json does it: the minimum version, stopping the app,
     * its message and the popup switch when they are set, and Premium merged key by key.
     */
    fun withAdmin(release: String, admin: String?): String {
        if (admin.isNullOrBlank()) return release
        val r = runCatching { json.parseToJsonElement(release).jsonObject }.getOrNull() ?: return release
        val a = runCatching { json.parseToJsonElement(admin).jsonObject }.getOrNull() ?: return release
        val out = r.toMutableMap()
        for (key in listOf("minVersionCode", "blocked", "message", "announce")) {
            val v = a[key]
            if (v != null && v !is JsonNull) out[key] = v
        }
        val premium = ((r["premium"] as? JsonObject).orEmpty() + (a["premium"] as? JsonObject).orEmpty())
        if (premium.isNotEmpty()) out["premium"] = JsonObject(premium)
        return JsonObject(out).toString()
    }

    /**
     * [current] is this app's build number and [currentName] its version name ("1.1.150"): the
     * first two numbers are the release line, the last the build.
     */
    fun need(current: Int, currentName: String, release: AppRelease?): UpdateNeed = when {
        release == null -> UpdateNeed.NONE
        release.blocked || current < release.minVersionCode -> UpdateNeed.REQUIRED
        current >= release.versionCode -> UpdateNeed.NONE
        release.announce == true -> UpdateNeed.AVAILABLE
        release.announce == false -> UpdateNeed.QUIET
        compareLines(line(release.versionName), line(currentName)) > 0 -> UpdateNeed.AVAILABLE
        else -> UpdateNeed.QUIET
    }

    /** "1.2.156" to [1, 2]: the release line (missing parts count as 0). */
    fun line(name: String): List<Int> = name.trim().split('.').take(2).map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }.let { it + List(2 - it.size) { 0 } }

    private fun compareLines(a: List<Int>, b: List<Int>): Int = a.zip(b).map { (x, y) -> x.compareTo(y) }.firstOrNull { it != 0 } ?: 0
}
