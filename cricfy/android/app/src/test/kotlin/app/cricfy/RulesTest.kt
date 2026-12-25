package app.cricfy

import app.cricfy.core.*
import app.cricfy.data.serverBase
import app.cricfy.ui.qrMatrix
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import kotlin.random.Random

class RulesTest {
    @Serializable data class Case(val total: Int, val fixed: List<Int?>, val shares: List<Int>, val problem: Int)

    /** The same 200 examples that the server's own test wrote. */
    @Test fun splitMatchesTheServer() {
        val l = Json.decodeFromString<List<Case>>(javaClass.getResource("/split.json")!!.readText())
        assertEquals(200, l.size)
        l.forEach { c -> val r = split(c.total, c.fixed); assertEquals("$c", c.shares, r.shares); assertEquals("$c", c.problem, r.problem) }
    }
    @Test fun splitAlwaysAddsUp() { val r = Random(7)
        for (n in 1..30) repeat(1000) { val t = r.nextInt(1, 1_000_001); val s = split(t, List(n) { null }).shares; assertEquals(t, s.sum()); assertTrue(s.max() - s.min() <= 1) } }
    @Test fun exampleA() { assertEquals(4500, boxTotal(1500, 180)); assertEquals(List(10) { 450 }, split(4500, List(10) { null }).shares) }
    @Test fun oneShareByHand() { val s = split(4500, listOf(null, 200) + List(8) { null }); assertEquals(4500, s.shares.sum()); assertEquals(200, s.shares[1]); assertEquals(150, split(4500, listOf(4350)).problem); assertEquals(-150, split(4500, listOf(4650)).problem) }

    @Test fun moneyAndTimes() {
        assertEquals("₹450", rupees(450)); assertEquals("₹4,500", rupees(4500)); assertEquals("₹1,00,000", rupees(100000)); assertEquals("₹10,00,000", rupees(1000000))
        val (a, b) = matchTimes(LocalDate.of(2027, 1, 2), 22 * 60, 60); assertEquals(180, minutesBetween(a, b)); assertEquals("10:00 PM to 1:00 AM", fmtRange(a, b)); assertEquals("Sat 2 Jan", fmtDate(a)); assertEquals("Sunday", dayLong(b.ist().toLocalDate()))
        val (c, d) = matchTimes(LocalDate.of(2027, 1, 2), 19 * 60, 22 * 60); assertEquals("7:00 to 10:00 PM", fmtRange(c, d))
    }
    @Test fun phoneNumbers() { for (s in listOf("+91 98765 43210", "098765 43210", "98765-43210", "919876543210")) assertEquals("+919876543210", cleanPhone(s)); assertNull(cleanPhone("5876543210")); assertNull(cleanPhone("98765")); assertEquals("+91 98765 43210", showPhone("+919876543210")) }
    @Test fun otherFields() {
        assertNull(cleanUpi("rahul")); assertEquals("rahul.7@okbank", cleanUpi(" rahul.7 @okbank ")); assertNull(cleanAge("17")); assertEquals(18, cleanAge("18")); assertNull(cleanAge("101"))
        assertEquals("rahul_7", cleanUsername("Rahul_7")); assertNull(cleanUsername("7rahul")); assertNull(cleanUsername("ab")); assertEquals("राहुल शाह", cleanName("राहुल  शाह")); assertNull(cleanName("R")); assertNull(cleanName("R2D2"))
    }
    @Test fun mapLinks() { for (s in listOf("https://maps.app.goo.gl/x", "https://goo.gl/maps/x", "https://www.google.com/maps/place/x", "https://maps.google.com/?q=1")) assertTrue(s, isMapLink(s)); for (s in listOf("http://maps.app.goo.gl/x", "https://evil.com/maps", "https://google.com.evil.com/maps", "https://www.google.com/search", "https://goo.gl/x", "https://u@maps.google.com/", "nonsense")) assertFalse(s, isMapLink(s)) }

    @Test fun upiLinkAsInTheSpec() {
        val l = upiLink("arjun@exampleupi", "Arjun", 450, "Green Galaxy 2 Jan"); assertEquals("upi://pay?pa=arjun@exampleupi&pn=Arjun&am=450.00&cu=INR&tn=Green%20Galaxy%202%20Jan", l)
        assertEquals("upi://pay?pa=a@b1&pn=%E0%A4%B0%E0%A4%BE&cu=INR", upiLink("a@b1", "रा", null, null)); assertTrue(upiLink("a@b1", "A&B", 1, "x".repeat(80) + "&am=9").let { it.contains("pn=A%26B") && it.endsWith("x".repeat(50)) })
    }
    /** Reads the QR back, the way a UPI app does. */
    @Test fun qrReadsBack() {
        val link = upiLink("arjun@exampleupi", "Arjun Mehta", 1450, "Green Galaxy 2 Jan"); val m = qrMatrix(link); val k = 6; val n = (m.width + 8) * k
        val px = IntArray(n * n) { i -> val x = i % n / k - 4; val y = i / n / k - 4; if (x in 0 until m.width && y in 0 until m.height && m.get(x, y) == 1.toByte()) 0xFF000000.toInt() else -1 }
        assertEquals(link, QRCodeReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(n, n, px)))).text)
    }
    @Test fun serverAddresses() { for (s in listOf("example.com", "https://example.com/", "https://example.com/v1", "https://example.com/v1/health")) assertEquals("https://example.com/v1/", serverBase(s, false)); assertEquals("https://x.supabase.co/functions/v1/api/v1/", serverBase("https://x.supabase.co/functions/v1/api", false)); assertNull(serverBase("http://example.com", false)); assertNull(serverBase("  ", false)) }
    @Test fun names() { assertEquals("AM", initials("Arjun Mehta")); assertEquals("R", initials("rahul")); assertEquals(stableHash("Rahul"), stableHash("rahul")); assertTrue(Instant.EPOCH < Instant.now()) }
}
