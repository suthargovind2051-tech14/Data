package com.keval.vids

import android.accounts.Account
import android.accounts.AccountManager
import android.accounts.AccountManagerCallback
import android.accounts.AccountManagerFuture
import android.accounts.OperationCanceledException
import android.os.Bundle
import android.os.Handler
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowAccountManager
import android.app.Activity
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.net.http.SslError
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import android.webkit.CookieManager
import android.webkit.WebView
import com.keval.music.core.yt.GoogleSignIn
import com.keval.music.core.yt.GoogleSignIn.Route
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.keval.vids.ui.SignInActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val EMAIL = "someone@example.com"
private const val LINK = "https://accounts.google.com/MergeSession?uberauth=abc&continue=x"

/** An Android whose accounts service never answers. */
@Implements(AccountManager::class)
class StuckAccounts : ShadowAccountManager() {
    @Implementation
    override fun getAuthToken(account: Account?, type: String?, options: Bundle?, activity: Activity?, callback: AccountManagerCallback<Bundle>?, handler: Handler?): AccountManagerFuture<Bundle> =
        object : AccountManagerFuture<Bundle> {
            private val gone = CountDownLatch(1)
            override fun cancel(interrupt: Boolean): Boolean { gone.countDown(); return true }
            override fun isCancelled() = gone.count == 0L
            override fun isDone() = isCancelled
            override fun getResult(): Bundle { gone.await(); throw OperationCanceledException() }
            override fun getResult(t: Long, u: TimeUnit?): Bundle = result
        }
}

/** Signing in, from the account list to YouTube. Android, Google and YouTube are stand-ins; no real account is used. */
@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], application = FakeApp::class, qualifiers = "w411dp-h891dp-xhdpi")
class SignInTest {
    /** Whether this device has Google on it, and which layout it shows, decided before the screen opens. */
    private val device = object : ExternalResource() {
        override fun before() {
            val app = RuntimeEnvironment.getApplication() as FakeApp
            shadowOf(app).declareComponentUnbindable(ComponentName(app, com.keval.vids.player.PlaybackService::class.java))
            CookieManager.getInstance().removeAllCookies(null)
            if (!noGoogle) shadowOf(AccountManager.get(app)).apply {
                addAuthenticator("com.google")
                addAccount(Account(EMAIL, "com.google"))
            }
        }
    }
    private val rule = createAndroidComposeRule<SignInActivity>()
    private val name = org.junit.rules.TestName()
    private val noGoogle get() = name.methodName.startsWith("withoutGoogle")
    @get:Rule val rules: RuleChain = RuleChain.outerRule(name).around(device).around(rule)

    private val app get() = RuntimeEnvironment.getApplication() as FakeApp
    private val web: WebView get() = field("web")!!
    private val lastUrl get() = shadowOf(web).lastLoadedUrl.orEmpty()

    @Suppress("UNCHECKED_CAST")
    private fun <T> field(n: String): T? = (SignInActivity::class.java.getDeclaredField(n).apply { isAccessible = true }.get(rule.activity) as androidx.compose.runtime.State<T>).value

    private fun waitFor(what: String, check: () -> Boolean) {
        val end = System.currentTimeMillis() + 20_000
        while (!check()) {
            if (System.currentTimeMillis() > end) throw AssertionError("Timed out waiting for $what")
            Thread.sleep(10)
            rule.mainClock.advanceTimeBy(100)
            shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
        }
    }

    /** Lets [ms] of the app's time go by. */
    private fun pass(ms: Int) = repeat(ms / 100) { var once = false; waitFor("time") { once.also { once = true } } }

    private fun seen(text: String) = rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    private fun shot(n: String) = rule.onAllNodes(isRoot()).onLast().captureRoboImage("build/sign-in/$n.png")
    private fun at(url: String) = rule.runOnUiThread { web.webViewClient.onPageFinished(web, url) }
    private fun cookies(vararg c: String) = c.forEach { CookieManager.getInstance().setCookie("https://www.youtube.com", "$it; Domain=.youtube.com; Path=/; Secure") }

    private fun pickAccount(email: String? = EMAIL) {
        rule.onNodeWithText("Pick an account").performClick()
        val asked = shadowOf(rule.activity).nextStartedActivityForResult
        assertEquals("android", asked.intent.component?.packageName)
        rule.runOnUiThread {
            shadowOf(rule.activity).receiveResult(
                asked.intent, if (email == null) Activity.RESULT_CANCELED else Activity.RESULT_OK,
                email?.let { Intent().putExtra(AccountManager.KEY_ACCOUNT_NAME, it).putExtra(AccountManager.KEY_ACCOUNT_TYPE, "com.google") },
            )
        }
    }

    private fun tokens(answer: String?) {
        val am = AccountManager.get(app)
        if (answer != null) am.setAuthToken(Account(EMAIL, "com.google"), GoogleSignIn.deviceToken, answer)
    }

    @Test fun pickingAnAccountSignsInWithoutTyping() {
        shot("phone-1-choose")
        tokens(LINK)
        pickAccount()
        waitFor("the device's sign-in link") { field<WebView>("web") != null && lastUrl == LINK }
        assertTrue(seen("Signing in to YouTube"))
        // Google's cookies are there, YouTube's own part isn't yet: closing now is what broke the first sync.
        cookies("SID=abc", "SAPISID=sap", "__Secure-3PSID=x")
        at("https://m.youtube.com/?app=m")
        pass(1_600)
        assertFalse("not signed in too early", app.account.state.value.signedIn)
        cookies("LOGIN_INFO=li")
        waitFor("signed in") { app.account.state.value.signedIn }
        assertEquals("Test Person", app.account.state.value.name)
        assertTrue(rule.activity.isFinishing)
        assertNull("YouTube's page is closed, so it can't renew what was kept", field<WebView>("web"))
        waitFor("the first sync") { app.account.state.value.lastSync > 0 && !app.account.state.value.syncing }
        assertNull(app.account.state.value.error)
        assertEquals(120, app.library.data.value.history.size)
    }

    @Test fun googlesPageOpensWithTheEmailWhenTheDeviceMayNot() {
        tokens("https://accounts.google.com/MergeSession?uberauth=WILL_NOT_SIGN_IN")
        pickAccount()
        waitFor("Google's page") { field<WebView>("web") != null && "Email=someone%40example.com" in lastUrl }
        assertTrue(seen("Your email is filled in"))
        shot("phone-2-page")
        // Signed in there, and YouTube finishes.
        cookies("SID=abc", "SAPISID=sap", "__Secure-3PSID=x", "LOGIN_INFO=li")
        at("https://m.youtube.com/?app=m")
        waitFor("signed in") { app.account.state.value.signedIn }
    }

    @Test fun aLinkThatDoesNotCarryOverFallsBackToTheForm() {
        tokens(LINK)
        pickAccount()
        waitFor("the link") { field<WebView>("web") != null && lastUrl == LINK }
        at("https://accounts.google.com/v3/signin/identifier?continue=x")
        waitFor("the form") { "Email=someone%40example.com" in lastUrl }
        // The form is itself such a page: it isn't opened again and again.
        at("https://accounts.google.com/v3/signin/identifier?continue=x")
        assertTrue(seen("Your email is filled in"))
    }

    @Test fun closingTheAccountListChangesNothing() {
        pickAccount(null)
        assertTrue(seen("Pick an account"))
        rule.onNodeWithText("Type an email instead").performClick()
        waitFor("Google's page") { field<WebView>("web") != null && lastUrl.startsWith("https://accounts.google.com/ServiceLogin?") }
        assertFalse("Email=" in lastUrl)
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        waitFor("the choice again") { seen("Pick an account") }
    }

    @Test fun youTubeSayingNoIsExplainedAndNothingPrivateIsCopied() {
        tokens(LINK)
        app.youTube.ended = true
        pickAccount()
        waitFor("the link") { field<WebView>("web") != null && lastUrl == LINK }
        googleCookies()
        cookies("SID=abc", "SAPISID=sapsecret", "__Secure-3PSID=x", "LOGIN_INFO=li")
        everyWay("Google signed you in, but YouTube didn't", "https://m.youtube.com/?app=m")
        assertFalse(app.account.state.value.signedIn)
        shot("phone-3-failed")
        rule.onNodeWithText("Copy details").performClick()
        val copied = app.getSystemService(ClipboardManager::class.java).primaryClip!!.getItemAt(0).text.toString()
        println(copied)
        assertTrue("account/account_menu: 401" in copied)
        assertTrue("LOGIN_INFO yes" in copied)
        listOf(EMAIL, "someone", "sapsecret", "uberauth", "abc").forEach { assertFalse(it, it in copied) }
        app.youTube.ended = false
        rule.onNodeWithText("Try again").performClick()
        waitFor("a fresh start") { seen("Pick an account") }
    }

    @Test fun googleRefusingAndAWrongClockAreSaidPlainly() {
        rule.onNodeWithText("Type an email instead").performClick()
        waitFor("Google's page") { field<WebView>("web") != null }
        at("https://accounts.google.com/v3/signin/rejected?rrk=46")
        waitFor("the refusal") { seen("Google didn't allow signing in here") }
        rule.onNodeWithText("Try again").performClick()
        waitFor("a fresh start") { seen("Type an email instead") }
        rule.onNodeWithText("Type an email instead").performClick()
        waitFor("Google's page") { field<Any>("step").toString().contains("Page") }
        rule.runOnUiThread {
            val handler = org.robolectric.util.ReflectionHelpers.callConstructor(android.webkit.SslErrorHandler::class.java)
            val error = org.robolectric.shadow.api.Shadow.newInstanceOf(SslError::class.java)
            org.robolectric.util.ReflectionHelpers.setField(error, "mUrl", "https://accounts.google.com/ServiceLogin")
            error.addError(SslError.SSL_DATE_INVALID)
            web.webViewClient.onReceivedSslError(web, handler, error)
        }
        waitFor("the clock") { seen("date and time look wrong") }
    }

    @Config(qualifiers = "w960dp-h540dp-land-television-mdpi-notouch")
    @Test fun withoutGoogleOnATvThePageOpensAtOnce() {
        waitFor("Google's page") { field<WebView>("web") != null && lastUrl.startsWith("https://accounts.google.com/ServiceLogin?") }
        assertTrue(seen("Move the pointer with the arrows"))
        shot("tv-0-page")
    }

    @Config(qualifiers = "w960dp-h540dp-land-television-mdpi-notouch")
    @Test fun aTvPicksWithTheRemote() {
        waitFor("the choice") { seen("Choose your account") }
        pass(1_500)
        shot("tv-1-choose")
        fun press(k: Key) { rule.onRoot().performKeyInput { pressKey(k) }; rule.waitForIdle() }
        // The remote starts on the first button; right and left move between them.
        rule.onNode(isFocused()).assertTextContains("Pick an account")
        press(Key.DirectionRight)
        rule.onNode(isFocused()).assertTextContains("Type an email")
        press(Key.DirectionLeft)
        press(Key.DirectionCenter)
        val asked = shadowOf(rule.activity).nextStartedActivityForResult
        tokens(LINK)
        rule.runOnUiThread { shadowOf(rule.activity).receiveResult(asked.intent, Activity.RESULT_OK, Intent().putExtra(AccountManager.KEY_ACCOUNT_NAME, EMAIL).putExtra(AccountManager.KEY_ACCOUNT_TYPE, "com.google")) }
        waitFor("the link") { field<WebView>("web") != null && lastUrl == LINK }
        shot("tv-2-working")
        app.youTube.ended = true
        googleCookies()
        cookies("SID=abc", "SAPISID=sap", "__Secure-3PSID=x", "LOGIN_INFO=li")
        everyWay("Google signed you in, but YouTube didn't", "https://m.youtube.com/")
        pass(1_500)
        shot("tv-3-failed")
        rule.onNodeWithText("Show details").performClick()
        waitFor("details") { seen("What happened") }
        shot("tv-4-details")
    }

    @Config(qualifiers = "w1024dp-h600dp-land-mdpi")
    @Test fun aRearScreenPicksByTouch() {
        waitFor("the choice") { seen("Pick an account") }
        shot("rear-1-choose")
        tokens(LINK)
        pickAccount()
        waitFor("the link") { field<WebView>("web") != null && lastUrl == LINK }
        app.youTube.ended = true
        googleCookies()
        cookies("SID=abc", "SAPISID=sap", "__Secure-3PSID=x", "LOGIN_INFO=li")
        everyWay("Google signed you in, but YouTube didn't", "https://m.youtube.com/")
        shot("rear-2-failed")
    }

    private fun formOpened() = waitFor("the form") { field<WebView>("web") != null && "Email=someone%40example.com" in lastUrl }
    private fun toForm() { tokens("nothing useful"); pickAccount(); formOpened() }

    @Test fun beingOfflineAtTheEndTriesAgainWithoutSigningInAgain() {
        toForm()
        app.youTube.offline = true
        cookies("SID=abc", "SAPISID=sap", "__Secure-3PSID=x", "LOGIN_INFO=li")
        at("https://m.youtube.com/")
        waitFor("the reason") { seen("Couldn't check your sign-in") }
        assertTrue(seen("Check the internet connection"))
        assertFalse(app.account.state.value.signedIn)
        app.youTube.offline = false
        rule.onNodeWithText("Try again").performClick()
        waitFor("signed in") { app.account.state.value.signedIn }
    }

    @Test fun aSlowYouTubeIsAskedOnceMoreAndASessionThatWorksIsKept() {
        toForm()
        youTubeCookies()
        at("https://music.youtube.com/")
        waitFor("asked for its own part") { field<WebView>("web") == null || lastUrl == GoogleSignIn.page(Route.SITE, EMAIL) }
        // YouTube's part never comes, but YouTube knows the person: that's what counts.
        waitFor("signed in") { app.account.state.value.signedIn }
    }

    private fun googleCookies() = listOf("SID=g1", "SAPISID=g2", "__Secure-3PSID=g3").forEach { CookieManager.getInstance().setCookie("https://accounts.google.com", "$it; Domain=.google.com; Path=/; Secure") }
    private fun youTubeCookies() = cookies("SID=abc", "SAPISID=sap", "__Secure-3PSID=x")
    private val oops = "https://www.youtube.com/oops"
    private fun copied(): String { rule.onNodeWithText("Copy details").performClick(); return app.getSystemService(ClipboardManager::class.java).primaryClip!!.getItemAt(0).text.toString() }

    /** YouTube says no each time: the reason comes once every way was tried. */
    private fun everyWay(reason: String, page: String) {
        waitFor(reason) {
            if (field<WebView>("web") != null && !seen(reason)) at(page)
            seen(reason)
        }
    }

    /** What happened on the owner's phone with 1.0.103: Google passed the person on, and YouTube showed its error page. */
    @Test fun youTubesErrorPageMakesTheAppTakeTheNextWayByItself() {
        toForm()
        assertEquals(GoogleSignIn.page(Route.MUSIC, EMAIL), lastUrl)
        googleCookies()
        at(oops)
        waitFor("the second way") { lastUrl == GoogleSignIn.page(Route.SITE, EMAIL) }
        assertTrue("nothing to do meanwhile", seen("Finishing with YouTube"))
        assertTrue("Google still knows the person", CookieManager.getInstance().getCookie("https://accounts.google.com").contains("SID=g1"))
        at(oops)
        waitFor("the third way") { lastUrl == GoogleSignIn.page(Route.YOUTUBE) }
        youTubeCookies(); cookies("LOGIN_INFO=li")
        at("https://www.youtube.com/")
        waitFor("signed in") { app.account.state.value.signedIn }
        assertEquals("Test Person", app.account.state.value.name)
        waitFor("the first sync") { app.account.state.value.lastSync > 0 && !app.account.state.value.syncing }
        assertNull(app.account.state.value.error)
    }

    @Test fun whenEveryWayFailsItSaysSoAndTheNextTryStartsAnotherWay() {
        toForm()
        googleCookies()
        val seenWays = mutableListOf(lastUrl)
        repeat(3) { at(oops); waitFor("way ${it + 2}") { lastUrl != seenWays.last() }; seenWays += lastUrl }
        assertEquals(4, seenWays.toSet().size)
        at(oops)
        waitFor("the reason") { seen("Google signed you in, but YouTube didn't") }
        val text = copied()
        println(text)
        assertTrue("YouTube showed its sign-in error page. Google: signed in" in text)
        listOf("g1", "g2", "g3", "someone").forEach { assertFalse(it, it in text) }
        rule.onNodeWithText("Try again").performClick()
        waitFor("a fresh start") { seen("Pick an account") }
        pickAccount()
        waitFor("another way first") { lastUrl == GoogleSignIn.page(Route.SITE, EMAIL) && CookieManager.getInstance().getCookie("https://accounts.google.com") == null }
        assertNull("and from nothing", CookieManager.getInstance().getCookie("https://accounts.google.com"))
    }

    @Test fun aSessionCountsEvenWhenThePageNeverSaysItFinished() {
        toForm()
        googleCookies(); youTubeCookies(); cookies("LOGIN_INFO=li")
        waitFor("signed in") { app.account.state.value.signedIn }
    }

    @Test fun aBlockerIsNamed() {
        toForm()
        googleCookies()
        app.youTube.shut += "accounts.youtube.com"
        repeat(4) { val was = lastUrl; at(oops); if (it < 3) waitFor("next") { lastUrl != was } }
        waitFor("the reason") { seen("Something is blocking the sign-in") }
        assertTrue(seen("accounts.youtube.com"))
        shot("phone-5-blocked")
    }

    @Test fun detailsAreThereWhileGooglesPageIsOpen() {
        toForm()
        at("https://accounts.google.com/v3/signin/challenge/pwd?TL=secret")
        val text = copied()
        assertTrue("Way: by YouTube Music" in text)
        assertTrue("Page: accounts.google.com/v3/signin/challenge/pwd" in text)
        assertFalse("secret" in text)
    }

    @Test fun googleAskingAgainDuringTheNextWayIsShown() {
        toForm()
        googleCookies()
        at(oops)
        waitFor("the second way") { seen("Finishing with YouTube") }
        at("https://accounts.google.com/v3/signin/challenge/dp?x=1")
        waitFor("Google's page") { seen("Google wants you to confirm") }
    }

    @Test fun ifGoogleDoesNotKnowThePersonItAsksOnceMoreOnly() {
        toForm()
        at(oops)
        waitFor("the form again") { lastUrl == GoogleSignIn.page(Route.SITE, EMAIL) }
        assertTrue(seen("Google wants you to confirm"))
        at(oops)
        waitFor("the reason") { seen("YouTube didn't") }
    }

    @Config(qualifiers = "w960dp-h540dp-land-television-mdpi-notouch")
    @Test fun onATvBackOffersToGoOnOrShowTheDetails() {
        waitFor("the choice") { seen("Choose your account") }
        rule.onNodeWithText("Type an email").performClick()
        waitFor("Google's page") { field<WebView>("web") != null }
        fun back() { rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; pass(500) }
        pass(500)
        back()
        assertTrue(seen("Stop signing in?"))
        shot("tv-5-back")
        rule.onNodeWithText("Show details").performClick()
        waitFor("details") { seen("What happened") }
        back()
        assertFalse(seen("What happened"))
        assertFalse(rule.activity.isFinishing)
        back()
        rule.onNodeWithText("Stop").performClick()
        waitFor("closing") { rule.activity.isFinishing }
    }

    @Test fun googlesPageNotOpeningOrStoppingIsExplained() {
        toForm()
        val old = web
        rule.runOnUiThread {
            assertTrue(old.webViewClient.onRenderProcessGone(old, object : android.webkit.RenderProcessGoneDetail() {
                override fun didCrash() = false
                override fun rendererPriorityAtExit() = 0
            }))
        }
        waitFor("the reason") { seen("Google's page stopped") }
        rule.onNodeWithText("Try again").performClick()
        waitFor("a fresh start") { seen("Pick an account") }
        pickAccount(); formOpened()
        assertTrue("a new page, not the broken one", web !== old)
        rule.runOnUiThread { rule.activity.notOpened("net::ERR_INTERNET_DISCONNECTED (-2)") }
        waitFor("the reason") { seen("Couldn't open Google's page") }
        // The failed page still "finishes" loading; the message stays.
        at("https://accounts.google.com/ServiceLogin?x")
        assertTrue(seen("Couldn't open Google's page"))
    }

    @Test fun aDeviceThatSaysNoEndsOnTheForm() {
        shadowOf(AccountManager.get(app)).setAuthenticationErrorOnNextResponse(true)
        pickAccount()
        formOpened()
        assertTrue(seen("Your email is filled in"))
    }

    @Config(shadows = [StuckAccounts::class])
    @Test fun aDeviceThatNeverAnswersEndsOnTheForm() {
        pickAccount()
        waitFor("asking") { seen("Asking Google to sign in $EMAIL") }
        shot("phone-4-asking")
        formOpened()
    }

    @Test fun leavingHalfwayKeepsNothing() {
        toForm()
        cookies("SID=abc", "SAPISID=sap", "__Secure-3PSID=x")
        at("https://m.youtube.com/")
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.DESTROYED)
        shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(30))
        assertFalse(app.account.state.value.signedIn)
    }

    @Test fun linksIntoOtherAppsDoNotEndTheSignIn() {
        toForm()
        fun left(u: String) = web.webViewClient.shouldOverrideUrlLoading(web, object : android.webkit.WebResourceRequest {
            override fun getUrl() = android.net.Uri.parse(u)
            override fun isForMainFrame() = true
            override fun isRedirect() = true
            override fun hasGesture() = false
            override fun getMethod() = "GET"
            override fun getRequestHeaders() = emptyMap<String, String>()
        })
        rule.runOnUiThread {
            assertTrue(left("intent://m.youtube.com/#Intent;scheme=vnd.youtube;end"))
            assertTrue(left("vnd.youtube:abc"))
            assertFalse(left("https://accounts.google.com/v3/signin/challenge/pwd"))
        }
        assertTrue(seen("Your email is filled in"))
        // Google's way back can end at the store page; the next way is taken then.
        googleCookies()
        rule.runOnUiThread { assertTrue(left("https://play.google.com/store/apps/details?id=x")) }
        waitFor("the next way") { lastUrl == GoogleSignIn.page(Route.SITE, EMAIL) }
    }
}
