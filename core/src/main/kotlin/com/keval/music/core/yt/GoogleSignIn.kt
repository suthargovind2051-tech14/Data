package com.keval.music.core.yt

import java.net.URI
import java.net.URLEncoder

/**
 * The addresses and rules behind the in-app Google sign-in: where it starts, how it carries an
 * account already on the device, when YouTube has really finished, and what a problem report may say.
 */
object GoogleSignIn {
    /** The addresses that pass a Google sign-in on to YouTube. A blocker that stops one of them stops the sign-in. */
    val HOSTS = listOf("accounts.google.com", "accounts.youtube.com", "www.youtube.com")

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    /** YouTube's own step after Google's: it starts YouTube's session, and only works once Google has told YouTube who you are. */
    private const val HANDLE = "https://www.youtube.com/signin?action_handle_signin=true&app=desktop&hl=en&next=https%3A%2F%2Fwww.youtube.com%2F"

    /**
     * The ways from Google to YouTube. They all end in the same session, but Google and YouTube
     * pass it on differently in each. After you've confirmed on Google's page once, the others need
     * nothing more from you, so when one ends on an error page the app goes on to the next by itself.
     */
    enum class Route(val label: String) {
        /** What most free YouTube apps use: back to YouTube Music's own page, with no step of YouTube's in between. */
        MUSIC("by YouTube Music"),
        /** The address behind "Sign in" on youtube.com (read from the site on 24 December 2026). */
        SITE("by youtube.com's own link"),
        /** YouTube starts the sign-in itself. */
        YOUTUBE("started by YouTube"),
        /** Straight back to YouTube's home. */
        HOME("by YouTube's home"),
    }

    /** Where [route] starts, with [email] filled in on Google's page when it's known. */
    fun page(route: Route, email: String? = null): String {
        val who = email?.takeIf { it.isNotBlank() }?.let { "&Email=${enc(it)}&login_hint=${enc(it)}" }.orEmpty()
        return when (route) {
            Route.MUSIC -> "https://accounts.google.com/ServiceLogin?continue=${enc("https://music.youtube.com/")}&hl=en$who"
            Route.SITE -> "https://accounts.google.com/ServiceLogin?service=youtube&uilel=3&passive=true&continue=${enc(HANDLE)}&hl=en$who"
            Route.YOUTUBE -> "https://www.youtube.com/signin"
            Route.HOME -> "https://accounts.google.com/ServiceLogin?continue=${enc("https://www.youtube.com/")}&hl=en$who"
        }
    }

    /** The ways to try, in order. Each new attempt starts with another one, so trying again never repeats a dead end. */
    fun routes(attempt: Int): List<Route> {
        // YOUTUBE can't carry the email, so it never comes first.
        val first = listOf(Route.MUSIC, Route.SITE, Route.HOME)
        val i = Math.floorMod(attempt, first.size)
        val order = first.drop(i) + first.take(i)
        return listOf(order[0], order[1], Route.YOUTUBE, order[2])
    }

    /** Puts [email] in the email box of Google's page when it's empty, once the page has drawn it. It reads nothing else. */
    fun fillEmail(email: String): String {
        val safe = email.filter { it.isLetterOrDigit() || it in "@._+-%'" }.replace("'", "\\'")
        return "(function(){var n=0;(function f(){var b=document.querySelector('#identifierId,input[type=email]');" +
            "if(!b){if(n++<20)setTimeout(f,250);return;}if(b.value)return;" +
            "Object.getOwnPropertyDescriptor(HTMLInputElement.prototype,'value').set.call(b,'$safe');" +
            "b.dispatchEvent(new Event('input',{bubbles:true}));b.dispatchEvent(new Event('change',{bubbles:true}));})();})();"
    }

    /** What Android is asked for to sign a web page in with an account on the device (Android's own way for browsers). */
    val deviceToken: String = "weblogin:service=youtube&continue=${enc("https://www.youtube.com/")}"

    /** Android's answer to [deviceToken] when it's really a sign-in link of Google's, not a refusal in its place. */
    fun deviceLink(answer: String?): String? {
        val a = answer?.trim().orEmpty()
        if (listOf("WILL_NOT_SIGN_IN", "WILL_NOT_LOGIN").any { it in a.uppercase() }) return null
        val u = runCatching { URI(a) }.getOrNull() ?: return null
        val host = u.host?.lowercase() ?: return null
        return a.takeIf { u.scheme == "https" && u.userInfo == null && (host == "accounts.google.com" || host == "accounts.youtube.com") }
    }

    /** OOPS is YouTube's "There was an issue signing you into YouTube" page. */
    enum class Place { GOOGLE, REFUSED, YOUTUBE, OOPS, OTHER }

    /** Which part of the sign-in a page is. YouTube's accounts pages only pass you on, so they aren't YouTube yet. */
    fun place(url: String?): Place {
        val u = runCatching { URI(url.orEmpty().substringBefore('?').substringBefore('#')) }.getOrNull() ?: return Place.OTHER
        val host = u.host?.lowercase() ?: return Place.OTHER
        if (u.scheme != "https") return Place.OTHER
        return when {
            host == "accounts.google.com" || host.startsWith("accounts.google.") || host == "accounts.youtube.com" ->
                if (u.path.orEmpty().contains("/rejected") || u.path.orEmpty().contains("/deniedsigninrejected")) Place.REFUSED else Place.GOOGLE
            host == "youtube.com" || host.endsWith(".youtube.com") -> if (u.path.orEmpty().trimEnd('/') in setOf("/oops", "/error")) Place.OOPS else Place.YOUTUBE
            else -> Place.OTHER
        }
    }

    /** Google is asking who you are from the start (the device's sign-in didn't carry over). */
    fun asksWho(url: String?): Boolean {
        val path = runCatching { URI(url.orEmpty().substringBefore('?').substringBefore('#')).path }.getOrNull().orEmpty()
        return place(url) == Place.GOOGLE && (path.endsWith("/identifier") || path.endsWith("/ServiceLogin") || path.endsWith("/webloginsignin"))
    }

    /** YouTube's own part of the session is there too, not only Google's: closing sooner leaves YouTube seeing a visitor. */
    fun complete(cookies: String?): Boolean = YtAuth.signedIn(cookies) && YtAuth.cookie(cookies!!, "LOGIN_INFO") != null

    /** Which parts of the session are there, by name only (never their contents). */
    fun parts(cookies: String?): String = listOf("SAPISID", "SID", "__Secure-3PSID", "__Secure-3PSIDTS", "LOGIN_INFO")
        .joinToString(", ") { n -> n + if (cookies != null && YtAuth.cookie(cookies, n) != null) " yes" else " no" }

    /** A page for a report: the site and the page's own name, without what follows it. */
    fun plain(url: String?): String {
        val u = runCatching { URI(url.orEmpty().substringBefore('?').substringBefore('#')) }.getOrNull() ?: return "a page"
        return (u.host ?: "a page") + u.path.orEmpty().split('/').take(6).joinToString("/") { clean(it) }
    }

    private val EMAIL = Regex("[A-Za-z0-9._%+-]+(@|%40)[A-Za-z0-9.-]+")
    private val LINK = Regex("https?://\\S+")
    private val LONG = Regex("[A-Za-z0-9_\\-+=%]{28,}")

    /** Takes emails, links and anything that could be a key out of a message before it goes in a report. */
    fun clean(s: String?): String = s.orEmpty().replace(LINK, "(link)").replace(EMAIL, "(email)").replace(LONG, "(hidden)").replace(Regex("\\s+"), " ").trim().take(200)
}
