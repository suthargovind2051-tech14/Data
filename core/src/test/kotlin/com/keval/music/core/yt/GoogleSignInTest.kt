package com.keval.music.core.yt

import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GoogleSignInTest {
    private val google = "SID=abc; SAPISID=sap; __Secure-3PSID=x"

    @Test fun startsOnGooglesPageWithTheEmailFilledIn() {
        assertTrue(GoogleSignIn.page().startsWith("https://accounts.google.com/ServiceLogin?"))
        assertFalse("Email=" in GoogleSignIn.page())
        assertFalse("Email=" in GoogleSignIn.page(" "))
        val p = GoogleSignIn.page("a.b+c@example.com")
        assertTrue("&Email=a.b%2Bc%40example.com&login_hint=a.b%2Bc%40example.com" in p)
        assertTrue("continue=https%3A%2F%2Fwww.youtube.com%2Fsignin%3Faction_handle_signin%3Dtrue%26app%3Dm" in p)
        assertTrue(GoogleSignIn.deviceToken.startsWith("weblogin:service=youtube&continue=https%3A%2F%2Fwww.youtube.com%2F"))
    }

    @Test fun theEmailCannotCarryAScript() {
        assertTrue("'a.o\\'b+c@example.com'" in GoogleSignIn.fillEmail("a.o'b+c@example.com"))
        val bad = GoogleSignIn.fillEmail("x');alert(1);//\\@example.com")
        assertTrue("'x\\'alert1@example.com'" in bad, bad)
    }

    @Test fun onlyGooglesOwnLinkCountsAsTheDevicesSignIn() {
        val ok = "https://accounts.google.com/MergeSession?args=continue%3Dx&uberauth=abc&source=AndroidWebLogin"
        assertEquals(ok, GoogleSignIn.deviceLink(ok))
        listOf(
            null, "", "ya29.token", "http://accounts.google.com/MergeSession?x", "https://accounts.google.com.example.org/x", "https://me@accounts.google.com/x",
            "https://example.org/?u=https://accounts.google.com/", "https://accounts.google.com/MergeSession?uberauth=WILL_NOT_SIGN_IN", "https://accounts.google.com/MergeSession?uberauth=WILL_NOT_LOGIN",
        ).forEach { assertNull(GoogleSignIn.deviceLink(it), "$it") }
    }

    @Test fun knowsWhereThePageIs() {
        fun at(u: String) = GoogleSignIn.place(u)
        assertEquals(GoogleSignIn.Place.GOOGLE, at("https://accounts.google.com/v3/signin/identifier?continue=https://www.youtube.com/"))
        assertEquals(GoogleSignIn.Place.GOOGLE, at("https://accounts.youtube.com/accounts/SetSID?x=1"), "only passes you on")
        assertEquals(GoogleSignIn.Place.GOOGLE, at("https://accounts.google.co.in/accounts/SetSID"))
        assertEquals(GoogleSignIn.Place.REFUSED, at("https://accounts.google.com/v3/signin/rejected?rrk=46"))
        assertEquals(GoogleSignIn.Place.YOUTUBE, at("https://m.youtube.com/?app=m#x"))
        assertEquals(GoogleSignIn.Place.YOUTUBE, at("https://www.youtube.com/signin?a=b|c"))
        assertEquals(GoogleSignIn.Place.OTHER, at("https://notyoutube.com/"))
        assertEquals(GoogleSignIn.Place.OTHER, at("about:blank"))
        assertTrue(GoogleSignIn.asksWho("https://accounts.google.com/v3/signin/identifier?x"))
        assertFalse(GoogleSignIn.asksWho("https://accounts.google.com/v3/signin/challenge/pwd?x"))
    }

    @Test fun waitsForYouTubesOwnPartOfTheSession() {
        assertTrue(YtAuth.signedIn(google))
        assertFalse(GoogleSignIn.complete(google), "Google's cookies alone are too early")
        assertTrue(GoogleSignIn.complete("$google; LOGIN_INFO=li"))
        assertFalse(GoogleSignIn.complete(null))
        assertEquals("SAPISID yes, SID yes, __Secure-3PSID yes, __Secure-3PSIDTS no, LOGIN_INFO no", GoogleSignIn.parts(google))
    }

    @Test fun reportsHoldNothingPrivate() {
        assertEquals("accounts.google.com/v3/signin/challenge/pwd", GoogleSignIn.plain("https://accounts.google.com/v3/signin/challenge/pwd?TL=secret&Email=a@b.com"))
        val c = GoogleSignIn.clean("java.io.IOException: a.person@example.com at https://accounts.google.com/x?token=1 key AbCdEfGhIjKlMnOpQrStUvWxYz0123456789 end")
        assertEquals("java.io.IOException: (email) at (link) key (hidden) end", c)
    }

    @Test fun aWrongClockIsPutRightAndAskedAgain() {
        val server = MockWebServer()
        val menu = """{"activeAccountHeaderRenderer":{"accountName":{"simpleText":"Me"}}}"""
        server.enqueue(MockResponse().setResponseCode(401).setHeader("Date", "Tue, 14 Nov 2023 22:13:20 GMT").setBody("{}"))
        server.enqueue(MockResponse().setHeader("Date", "Tue, 14 Nov 2023 22:13:21 GMT").setBody(menu))
        server.enqueue(MockResponse().setResponseCode(401).setHeader("Date", "Tue, 14 Nov 2023 22:13:22 GMT").setBody("{}"))
        server.start()
        try {
            // The device thinks it's three days earlier; 1700000000 is the real time.
            val web = YtWeb(OkHttpClient(), YtSite.YOUTUBE, { google }, clock = { 1_700_000_000_000 - 259_200_000 }, base = server.url("/").toString().trimEnd('/'))
            assertEquals("Me", web.account().name)
            assertTrue(server.takeRequest().getHeader("Authorization")!!.startsWith("SAPISIDHASH 1699740800_"))
            assertTrue(server.takeRequest().getHeader("Authorization")!!.startsWith("SAPISIDHASH 1700000000_"))
            // Turned away with the right time: that's a real refusal, asked once.
            val e = assertFailsWith<YtWebException> { web.account() }
            assertTrue(e.signedOut)
            assertEquals("account/account_menu: 401", e.detail)
            assertEquals(3, server.requestCount)
        } finally { server.shutdown() }
    }

    @Test fun anAccountWithoutAChannelIsStillSignedIn() {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("""{"responseContext":{"mainAppWebResponseContext":{"loggedOut":false}}}"""))
        server.enqueue(MockResponse().setBody("""{"responseContext":{"mainAppWebResponseContext":{"loggedOut":true}}}"""))
        server.enqueue(MockResponse().setBody("{}"))
        server.start()
        try {
            val web = YtWeb(OkHttpClient(), YtSite.YOUTUBE, { google }, base = server.url("/").toString().trimEnd('/'))
            assertEquals("", web.account().name)
            assertEquals("account/account_menu: 200, YouTube sees a visitor", assertFailsWith<YtWebException> { web.account() }.detail)
            assertTrue(assertFailsWith<YtWebException> { web.account() }.signedOut)
        } finally { server.shutdown() }
    }
}
