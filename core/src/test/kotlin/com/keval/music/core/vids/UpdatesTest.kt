package com.keval.music.core.vids

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UpdatesTest {
    private fun entry(id: String, name: String) =
        """<div class="flip-entry" id="entry-$id" tabindex="0" role="link"><div class="flip-entry-info"><a href="https://drive.google.com/file/d/$id/view?usp=drive_web" target="_blank"><div class="flip-entry-visual"></div><div class="flip-entry-title">$name</div></a></div><div class="flip-entry-last-modified"><div>12/24/26</div></div></div>"""
    private fun page(vararg files: Pair<String, String>) = """<html><body><div class="flip-list-header">Name</div><div class="flip-entries">${files.joinToString("") { entry(it.first, it.second) }}</div></body></html>"""

    private val a = "a".repeat(64)
    private val b = "b".repeat(64)
    private fun release(code: Int = 103, size: Long = 30, extra: String = "") =
        """{"versionCode":$code,"versionName":"1.0.$code","date":"2026-12-25","size":$size,"sha256":"${a.uppercase()}","notes":["One","Two"],$extra"parts":[{"name":"Unskip-1.0.$code.apk.part1","size":20,"sha256":"$a"},{"id":"given-id-000","size":10,"sha256":"$b"}]}"""

    @Test fun readsTheFolder() {
        val files = Updates.files(page("id_one-1234" to "Unskip-1.0.102.json", "id_two-1234" to "Tom &amp; Jerry&#39;s.txt"))!!
        assertEquals(listOf(FolderFile("id_one-1234", "Unskip-1.0.102.json"), FolderFile("id_two-1234", "Tom & Jerry's.txt")), files)
        assertEquals(emptyList(), Updates.files(page()), "an empty folder")
        assertNull(Updates.files("<html><title>Sign in - Google Accounts</title></html>"), "not shared")
    }

    @Test fun newestFirstByNumberNotBySpelling() {
        val names = listOf("Unskip-1.0.99.json", "Unskip-1.0.102.json", "Unskip-1.1.json", "Unskip-1.0.102.apk.part1", "Vibe-9.0.1.json", "Unskip-1.0.x.json")
        // After the new name: every name it had counts. Old versions find theirs because tools/release.py writes one for each.
        val both = listOf("Unskip-1.0.107.json", "Vidzee-1.0.108.json", "Unskip-1.0.108.json", "Vidzee-1.0.109.json").map { FolderFile("i", it) }
        assertEquals("Vidzee-1.0.109.json", Updates.releases("Vidzee", both).first().name)
        assertEquals("Vidzee-1.0.109.json", Updates.releases("Duet", both).first().name)
        assertEquals("Duet-1.0.117.json", Updates.releases("Duet", both + FolderFile("i", "Vidzy-1.0.116.json") + FolderFile("j", "Duet-1.0.117.json")).first().name)
        assertEquals("Vidzy-1.0.110.json", Updates.releases("Duet", both + FolderFile("i", "Vidzy-1.0.110.json")).first().name)
        assertEquals(listOf("Unskip-1.1.json", "Unskip-1.0.102.json", "Unskip-1.0.99.json"), Updates.releases("Unskip", names.map { FolderFile("i", it) }).map { it.name })
    }

    @Test fun findsPiecesByNameOrId() {
        val files = listOf(FolderFile("drive-id-1111", "Unskip-1.0.103.apk.part1"))
        val u = Updates.parse("\uFEFF" + release(), files)!!
        assertEquals(103, u.versionCode)
        assertEquals(a, u.sha256)
        assertEquals(listOf("drive-id-1111", "given-id-000"), u.parts.map { it.id })
        assertNull(Updates.parse(release(), emptyList()), "a piece that isn't uploaded yet")
        assertNull(Updates.parse(release(size = 31), files), "sizes that don't add up")
        assertNull(Updates.parse(release().replace(b, "short"), files), "no checksum")
        assertNull(Updates.parse(release().replace("given-id-000", "x&y=../../bad"), files), "an id that isn't one")
        assertNull(Updates.parse("<html>Quota exceeded</html>", files))
    }

    @Test fun readsTheSigningCertificate() {
        val apk = System.getenv("SIGNED_APK")?.let(::File)?.takeIf { it.exists() } ?: return
        assertEquals(setOf("bcaadc863ba78169731af72dd92224a715343a62400609a9667d3b51ea927d1f"), Updates.certificates(apk))
    }

    @Test fun somethingElseHasNoCertificate() {
        val f = File.createTempFile("not", ".apk").apply { writeText("PK nothing here") }
        assertEquals(emptySet(), Updates.certificates(f))
        assertNotNull(Updates.sha256(f)); f.delete()
    }

    @Test fun whoGetsTheTvView() {
        fun tv(f: ScreenFacts) = Screens.isTv(Screens.AUTO, f)
        assertTrue(tv(ScreenFacts(tvMode = true, tvFeature = true)), "Android TV")
        assertTrue(tv(ScreenFacts(tvFeature = true, touchClaimed = true)), "a Fire TV that also claims touch")
        assertTrue(tv(ScreenFacts()), "a box with plain Android and no touch")
        assertTrue(tv(ScreenFacts(touchClaimed = true)), "a box that claims a touchscreen nobody can see")
        assertFalse(tv(ScreenFacts(tvFeature = true, touchPanel = true, touchClaimed = true)), "a rear seat screen that says it's a TV")
        assertFalse(tv(ScreenFacts(touchPanel = true, touchClaimed = true, phone = true, battery = true, wide = false)), "a phone")
        assertFalse(tv(ScreenFacts(touchPanel = true, touchClaimed = true, battery = true)), "a tablet on its side")
        assertFalse(tv(ScreenFacts(carOrPc = true)), "a car or a computer")
        assertFalse(tv(ScreenFacts(wide = false)), "an upright screen")
        assertTrue(Screens.isTv(Screens.TV, ScreenFacts(touchPanel = true, phone = true)), "your choice wins")
        assertFalse(Screens.isTv(Screens.TOUCH, ScreenFacts(tvMode = true)), "your choice wins")
    }
}
