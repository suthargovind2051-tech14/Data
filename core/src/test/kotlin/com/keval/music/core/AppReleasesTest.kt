package com.keval.music.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AppReleasesTest {
    private val text = """{"versionCode":150,"versionName":"1.0.150","notes":["Faster Home"],"url":"https://vibe-music-web.netlify.app/latest/download","minVersionCode":120,"extra":1}"""

    @Test fun readsTheWebsitesFile() {
        val r = AppReleases.parse(text)!!
        assertEquals(150, r.versionCode)
        assertEquals("1.0.150", r.versionName)
        assertEquals(listOf("Faster Home"), r.notes)
        assertEquals(120, r.minVersionCode)
    }

    @Test fun anythingElseIsIgnored() {
        assertNull(AppReleases.parse("<html>Page not found</html>"))
        assertNull(AppReleases.parse("""{"versionCode":0,"versionName":""}"""))
        assertNull(AppReleases.parse(null))
    }

    @Test fun decidesWhatTheAppDoes() {
        val r = AppReleases.parse(text)!!
        assertEquals(UpdateNeed.NONE, AppReleases.need(150, "1.0.150", r), "up to date")
        assertEquals(UpdateNeed.NONE, AppReleases.need(151, "1.0.151", r), "newer than the website (a test build)")
        assertEquals(UpdateNeed.QUIET, AppReleases.need(149, "1.0.149", r), "a newer build, same line: no popup")
        assertEquals(UpdateNeed.REQUIRED, AppReleases.need(119, "1.0.119", r), "below the minimum: must update")
        assertEquals(UpdateNeed.REQUIRED, AppReleases.need(150, "1.0.150", r.copy(blocked = true)), "switched off: everyone stops")
        assertEquals(UpdateNeed.NONE, AppReleases.need(10, "1.0.10", null), "no answer yet: carry on")
    }

    @Test fun onlyBigReleasesBringThePopup() {
        val big = AppRelease(152, "1.1.152")
        assertEquals(UpdateNeed.AVAILABLE, AppReleases.need(150, "1.0.150", big), "1.0 to 1.1: popup")
        assertEquals(UpdateNeed.QUIET, AppReleases.need(151, "1.1.151", big), "1.1.151 to 1.1.152: quiet")
        assertEquals(UpdateNeed.AVAILABLE, AppReleases.need(152, "1.1.152", AppRelease(156, "1.2.156")), "1.1 to 1.2: popup")
        assertEquals(UpdateNeed.AVAILABLE, AppReleases.need(156, "1.9.156", AppRelease(160, "2.0.160")), "1.9 to 2.0: popup")
        assertEquals(UpdateNeed.AVAILABLE, AppReleases.need(151, "1.1.151", big.copy(announce = true)), "announced: popup anyway")
        assertEquals(UpdateNeed.QUIET, AppReleases.need(150, "1.0.150", big.copy(announce = false)), "kept quiet: no popup")
        assertEquals(listOf(1, 2), AppReleases.line("1.2.156"))
        assertEquals(listOf(2, 0), AppReleases.line("2"))
    }

    // ---- Updates through Google Drive ----

    private val doc = """{"versionCode":163,"versionName":"1.5.163","apk":"","apkSha256":"ab","parts":[{"url":"https://drive.usercontent.google.com/download?id=a&export=download&confirm=t","size":3000000,"sha256":"aa"},{"url":"https://drive.usercontent.google.com/download?id=b&export=download&confirm=t","size":12,"sha256":"bb"}],"minVersionCode":0,"blocked":false,"premium":{"enabled":false,"title":"Vibe Music Premium"}}"""

    @Test fun readsTheDriveDoc() {
        // Google's text export starts with a byte order mark and ends with a line break.
        val body = AppReleases.fromDoc("\uFEFF" + doc + "\r\n")!!
        val r = AppReleases.parse(body)!!
        assertEquals(163, r.versionCode)
        assertEquals(2, r.parts.size)
        assertEquals(3_000_012L, r.parts.sumOf { it.size })
        assertEquals("bb", r.parts[1].sha256)
        assertNull(AppReleases.fromDoc("{}"), "the empty Doc before the first release")
        assertNull(AppReleases.fromDoc("<html>Sign in</html>"))
        assertNull(AppReleases.fromDoc(null))
    }

    @Test fun curlyQuotesTypedInDocsStillRead() {
        val typed = doc.replace('"', '\u201C')
        assertEquals(163, AppReleases.parse(AppReleases.fromDoc(typed))!!.versionCode)
    }

    @Test fun picksTheNewerSource() {
        val site = """{"versionCode":162,"versionName":"1.5.162","apk":"https://vibe-music-web.netlify.app/latest/VibeMusic.apk"}"""
        assertEquals(ReleaseSource.DRIVE, AppReleases.pick(site, doc)!!.first, "Drive is newer")
        assertEquals(ReleaseSource.WEBSITE, AppReleases.pick(site.replace("162", "170"), doc)!!.first, "the website is newer")
        assertEquals(ReleaseSource.WEBSITE, AppReleases.pick(doc.replace("\"parts\"", "\"x\""), doc)!!.first, "same version: the website")
        assertEquals(ReleaseSource.WEBSITE, AppReleases.pick(site, "{}")!!.first, "Drive empty")
        assertEquals(ReleaseSource.DRIVE, AppReleases.pick(null, doc)!!.first, "website down")
        assertNull(AppReleases.pick(null, null))
        assertNull(AppReleases.pick("<html>", "{}"))
    }

    @Test fun adminSettingsGoOnTop() {
        val admin = """{"minVersionCode":160,"blocked":true,"message":"Back soon","announce":null,"premium":{"enabled":true,"price":"Rs 49"}}"""
        val r = AppReleases.parse(AppReleases.withAdmin(doc, admin))!!
        assertEquals(160, r.minVersionCode)
        assertEquals(true, r.blocked)
        assertEquals("Back soon", r.message)
        assertNull(r.announce, "unset in the admin panel: the release's own")
        assertEquals(true, r.premium.enabled)
        assertEquals("Rs 49", r.premium.price)
        assertEquals("Vibe Music Premium", r.premium.title, "kept from the release")
        assertEquals(2, r.parts.size, "the rest of the release stays")
        assertEquals(doc, AppReleases.withAdmin(doc, null))
        assertEquals(doc, AppReleases.withAdmin(doc, "not json"))
    }
}
