package app.cricfy.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

/** The rules that the app shares with the server. No Android here, so they are easy to test. */

/** Section 4: decisions that the owner can change. */
object Decisions {
    const val MIN_AGE = 18
    const val UNDO_SECONDS = 10
    const val LATE_OUT_HOURS = 2L
    const val MAX_FIELD_PLAYERS = 14
    const val QR_GALLERY_LIMIT = 2000
}

val IST: ZoneId = ZoneId.of("Asia/Kolkata")
fun Instant.ist(): ZonedDateTime = atZone(IST)

// ---------- money ----------

/** Whole rupees, half rounds up. */
fun boxTotal(ratePerHour: Int, minutes: Int): Int = ((ratePerHour.toLong() * minutes + 30) / 60).toInt()

/** `problem` above 0: rupees still to assign. Below 0: rupees too many. */
data class Split(val shares: List<Int>, val problem: Int)

/** People must already be in paying order. `fixed` holds the shares typed by hand. */
fun split(total: Int, fixed: List<Int?>): Split {
    val free = fixed.count { it == null }
    val rest = total - fixed.sumOf { it ?: 0 }
    if (rest < 0 || (free == 0 && rest != 0)) return Split(fixed.map { it ?: 0 }, rest)
    val base = if (free > 0) rest / free else 0
    var extra = if (free > 0) rest % free else 0
    return Split(fixed.map { it ?: if (extra-- > 0) base + 1 else base }, 0)
}

/** ₹4,500 and ₹1,00,000: Indian grouping, no decimals. */
fun rupees(n: Int): String {
    val s = kotlin.math.abs(n.toLong()).toString()
    val head = s.dropLast(3)
    val grouped = if (head.isEmpty()) s else head.reversed().chunked(2).joinToString(",").reversed() + "," + s.takeLast(3)
    return (if (n < 0) "−₹" else "₹") + grouped
}

// ---------- dates and times ----------

private val DAYS = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
private val DAYS_LONG = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

fun dayShort(d: LocalDate) = DAYS[d.dayOfWeek.value - 1]
fun dayLong(d: LocalDate) = DAYS_LONG[d.dayOfWeek.value - 1]
fun dayNames(): List<String> = DAYS
fun dayNamesLong(): List<String> = DAYS_LONG
fun monthShort(d: LocalDate) = MONTHS[d.monthValue - 1]

fun fmtDate(d: LocalDate) = "${dayShort(d)} ${d.dayOfMonth} ${monthShort(d)}"
fun fmtDate(t: Instant) = fmtDate(t.ist().toLocalDate())
fun fmtTime(t: Instant): String = t.ist().run { "${if (hour % 12 == 0) 12 else hour % 12}:${minute.toString().padStart(2, '0')} ${if (hour < 12) "AM" else "PM"}" }

/** "7:00 to 10:00 PM", or "10:00 PM to 1:00 AM". */
fun fmtRange(a: Instant, b: Instant): String {
    val x = fmtTime(a); val y = fmtTime(b)
    return if (x.takeLast(2) == y.takeLast(2) && ChronoUnit.HOURS.between(a, b) < 12) "${x.dropLast(3)} to $y" else "$x to $y"
}

fun minutesBetween(a: Instant, b: Instant) = ChronoUnit.MINUTES.between(a, b).toInt()

/** The end is on the next day when it's at or before the start. */
fun matchTimes(day: LocalDate, startMinute: Int, endMinute: Int): Pair<Instant, Instant> {
    val zero = day.atStartOfDay(IST)
    return zero.plusMinutes(startMinute.toLong()).toInstant() to
        zero.plusMinutes(endMinute.toLong() + if (endMinute <= startMinute) 1440 else 0).toInstant()
}

// ---------- what people type ----------

private val NAME = Regex("^[\\p{L}\\p{M} .'’-]{2,40}$")
private val USERNAME = Regex("^[a-z][a-z0-9_]{2,19}$")
private val UPI = Regex("^[A-Za-z0-9._-]{2,256}@[A-Za-z][A-Za-z0-9]{1,63}$")
private val PHONE = Regex("^[6-9][0-9]{9}$")

fun cleanName(s: String): String? = s.trim().replace(Regex("\\s+"), " ").takeIf { NAME.matches(it) && it.any(Char::isLetter) }
fun cleanUsername(s: String): String? = s.trim().lowercase().takeIf { USERNAME.matches(it) }
fun cleanUpi(s: String): String? = s.filterNot(Char::isWhitespace).takeIf { UPI.matches(it) }
fun cleanAge(s: String): Int? = s.trim().toIntOrNull()?.takeIf { it in Decisions.MIN_AGE..100 }

/** Strips +91, 91 or 0 from a pasted number. Returns what belongs in the 10-digit box. */
fun phoneDigits(s: String): String {
    var d = s.filter { it.isDigit() || it == '+' }
    if (d.startsWith("+91")) d = d.drop(3)
    d = d.replace("+", "")
    if (d.length == 12 && d.startsWith("91")) d = d.drop(2)
    if (d.length == 11 && d.startsWith("0")) d = d.drop(1)
    return d.take(10)
}
fun cleanPhone(s: String): String? = phoneDigits(s).takeIf { PHONE.matches(it) }?.let { "+91$it" }
fun showPhone(p: String): String = p.removePrefix("+91").let { "+91 ${it.take(5)} ${it.drop(5)}" }

fun isMapLink(s: String): Boolean {
    val u = runCatching { java.net.URI(s.trim()) }.getOrNull() ?: return false
    if (u.scheme != "https" || u.userInfo != null || u.port != -1) return false
    val maps = u.path == "/maps" || u.path.orEmpty().startsWith("/maps/")
    return u.host == "maps.app.goo.gl" || u.host == "maps.google.com" || (u.host in setOf("goo.gl", "www.google.com", "google.com") && maps)
}

// ---------- UPI ----------

private fun enc(s: String) = buildString {
    for (b in s.toByteArray()) {
        val c = b.toInt().toChar()
        if (c.code in 1..127 && (c.isLetterOrDigit() || c in "-._~")) append(c) else append("%%%02X".format(b.toInt() and 0xff))
    }
}

/** Section 14.1. `amount` null gives a QR with no amount, for "My QR". */
fun upiLink(upiId: String, name: String, amount: Int?, note: String?): String = buildString {
    append("upi://pay?pa=").append(upiId.split("@").joinToString("@") { enc(it) }).append("&pn=").append(enc(name))
    if (amount != null) append("&am=$amount.00")
    append("&cu=INR")
    val tn = note?.replace(Regex("[^A-Za-z0-9 ]"), "")?.replace(Regex(" +"), " ")?.take(50)?.trim()
    if (!tn.isNullOrEmpty()) append("&tn=").append(enc(tn))
}
fun payNote(venue: String, start: Instant) = "$venue ${start.ist().dayOfMonth} ${monthShort(start.ist().toLocalDate())}"

// ---------- a stable colour from the username ----------

fun stableHash(s: String): Int = s.lowercase().fold(17) { h, c -> h * 31 + c.code } and 0x7fffffff
fun initials(name: String): String {
    val w = name.trim().split(Regex("[\\s.]+")).filter { it.isNotEmpty() && it[0].isLetter() }
    val pick = when { w.isEmpty() -> name.take(1); w.size == 1 -> w[0].take(1); else -> w.first().take(1) + w.last().take(1) }
    return pick.uppercase()
}
