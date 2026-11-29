package com.ipopulse.app.data

import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

val IST: ZoneId = ZoneId.of("Asia/Kolkata")
fun today(): LocalDate = LocalDate.now(IST)

const val MIN = 60_000L
const val HOUR = 60 * MIN

/** Turns messy text from IPO web pages into dates, numbers and stable ids. */
object TextParse {
    private val months = mapOf(
        "jan" to 1, "feb" to 2, "mar" to 3, "apr" to 4, "may" to 5, "jun" to 6,
        "jul" to 7, "aug" to 8, "sep" to 9, "oct" to 10, "nov" to 11, "dec" to 12,
    )
    private val fullMonths = setOf(
        "january", "february", "march", "april", "may", "june", "july", "august",
        "september", "sept", "october", "november", "december",
    )

    // 18 Nov | 18 Nov 2026 | 18-Nov-2026 | 18th November, 2026
    private val dmy = Regex("""(\d{1,2})(?:st|nd|rd|th)?[\s\-/.]*([A-Za-z]{3,9})\.?(?:[,\s\-/']*(\d{4}))?""")
    // November 18, 2026
    private val mdy = Regex("""([A-Za-z]{3,9})\.?\s+(\d{1,2})(?:st|nd|rd|th)?,?\s+(\d{4})""")
    // 18/11/2026 or 18-11-2026
    private val numeric = Regex("""(\d{1,2})[/\-.](\d{1,2})[/\-.](\d{4})""")

    data class DM(val d: Int, val m: Int, val y: Int?)

    private fun month(word: String): Int? {
        val w = word.lowercase()
        if (w.length != 3 && w !in fullMonths) return null
        return months[w.take(3)]
    }

    fun dates(text: String?): List<DM> {
        if (text.isNullOrBlank()) return emptyList()
        val out = mutableListOf<Pair<Int, DM>>()
        dmy.findAll(text).forEach { m ->
            val mon = month(m.groupValues[2]) ?: return@forEach
            val d = m.groupValues[1].toInt()
            if (d in 1..31) out += m.range.first to DM(d, mon, m.groupValues[3].toIntOrNull())
        }
        if (out.isEmpty()) {
            mdy.findAll(text).forEach { m ->
                val mon = month(m.groupValues[1]) ?: return@forEach
                val d = m.groupValues[2].toInt()
                if (d in 1..31) out += m.range.first to DM(d, mon, m.groupValues[3].toInt())
            }
        }
        if (out.isEmpty()) {
            numeric.findAll(text).forEach { m ->
                val d = m.groupValues[1].toInt()
                val mon = m.groupValues[2].toInt()
                if (d in 1..31 && mon in 1..12) out += m.range.first to DM(d, mon, m.groupValues[3].toInt())
            }
        }
        return out.sortedBy { it.first }.map { it.second }
    }

    fun build(dm: DM, ref: LocalDate = today()): LocalDate? = runCatching {
        if (dm.y != null) {
            LocalDate.of(dm.y, dm.m, dm.d)
        } else {
            var c = LocalDate.of(ref.year, dm.m, dm.d)
            if (c.isAfter(ref.plusDays(60))) c = c.minusYears(1)
            else if (c.isBefore(ref.minusDays(300))) c = c.plusYears(1)
            c
        }
    }.getOrNull()

    fun date(text: String?): LocalDate? = dates(text).firstOrNull()?.let { build(it) }

    /** "18 Nov - 20 Nov" / "26 Nov 2026 – 30 Nov 2026" / "29 Dec – 2 Jan 2027" */
    fun range(text: String?): Pair<LocalDate?, LocalDate?> {
        val ds = dates(text)
        if (ds.isEmpty()) return null to null
        val a = ds[0]
        val b = ds.getOrNull(1)
        var year: Int? = a.y
        if (year == null && b != null && b.y != null) {
            year = if (b.m < a.m) b.y - 1 else b.y
        }
        val start = build(a.copy(y = year))
        var end = b?.let { build(it.copy(y = it.y ?: start?.year)) }
        if (start != null && end != null && end.isBefore(start)) end = end.plusYears(1)
        return start to end
    }

    private val numRe = Regex("""-?\d[\d,]*(?:\.\d+)?""")

    fun numbers(text: String?): List<Double> {
        if (text.isNullOrBlank()) return emptyList()
        val t = text.replace("₹", "").replace("Rs.", "").replace("−", "-")
        return numRe.findAll(t).mapNotNull { it.value.replace(",", "").toDoubleOrNull() }.toList()
    }

    fun gmp(text: String?): Double? {
        if (text.isNullOrBlank()) return null
        val t = text.trim()
        if (t.all { it == '-' || it == '–' || it == '—' || it.isWhitespace() }) return null
        return numbers(t).firstOrNull()
    }

    fun prices(text: String?): Pair<Double?, Double?> {
        val n = numbers(text).map { abs(it) }.filter { it > 0 }
        return n.firstOrNull() to n.lastOrNull()
    }

    fun int(text: String?): Int? = numbers(text).firstOrNull()?.toInt()?.takeIf { it > 0 }

    fun clean(s: String): String = s.replace(' ', ' ').replace(Regex("\\s+"), " ").trim()

    /** Some tables print the name twice ("Foo Ltd Foo Ltd"). */
    fun dedupe(s: String): String {
        val w = clean(s).split(" ")
        if (w.size >= 2 && w.size % 2 == 0) {
            val h = w.size / 2
            if (w.subList(0, h) == w.subList(h, w.size)) return w.subList(0, h).joinToString(" ")
        }
        return clean(s)
    }

    fun cleanName(s: String): String =
        dedupe(s).replace(Regex("""\s+IPO\b.*$""", RegexOption.IGNORE_CASE), "").trim()

    private val stop = setOf("ipo", "limited", "ltd", "pvt", "private", "the", "sme", "nse", "bse", "emerge")

    /** Stable id used to merge the same IPO across pages. */
    fun key(s: String): String = cleanName(s).lowercase().replace("&", " ")
        .split(Regex("[^a-z0-9]+")).filter { it.isNotBlank() && it !in stop }.joinToString("")
}

object Fmt {
    private val inr = NumberFormat.getNumberInstance(Locale.forLanguageTag("en-IN")).apply {
        maximumFractionDigits = 2
    }
    private val dm = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
    private val dmy = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
    private val dow = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)

    fun num(d: Double): String = inr.format(d)
    fun rupee(d: Double?): String = if (d == null) "—" else "₹" + inr.format(d)
    fun signedRupee(d: Double?): String = when {
        d == null -> "—"
        d > 0 -> "+₹" + inr.format(d)
        d < 0 -> "-₹" + inr.format(-d)
        else -> "₹0"
    }
    fun pct(d: Double?): String =
        if (d == null) "" else (if (d > 0) "+" else "") + String.format(Locale.US, "%.1f%%", d)

    fun d(x: LocalDate?): String = x?.format(dm) ?: "—"
    fun dy(x: LocalDate?): String = x?.format(dmy) ?: "—"
    /** One date format across the app: "Tue 1 Dec", with the year only when it isn't this year. */
    fun dw(x: LocalDate?): String = when {
        x == null -> "—"
        x.year == today().year -> x.format(dow)
        else -> x.format(dmy)
    }

    fun rel(x: LocalDate?): String {
        if (x == null) return ""
        val n = ChronoUnit.DAYS.between(today(), x)
        return when {
            n == 0L -> "today"
            n == 1L -> "tomorrow"
            n == -1L -> "yesterday"
            n > 0 -> "in $n days"
            else -> "${-n} days ago"
        }
    }

    fun ago(ms: Long): String {
        if (ms <= 0) return "never"
        val m = (System.currentTimeMillis() - ms) / MIN
        return when {
            m < 1 -> "just now"
            m < 60 -> "$m min ago"
            m < 1440 -> "${m / 60} h ago"
            else -> "${m / 1440} d ago"
        }
    }

    fun parseIso(s: String?): LocalDate? = s?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
}

object Biz {
    fun nextWorkingDay(d: LocalDate): LocalDate {
        var x = d.plusDays(1)
        while (x.dayOfWeek == DayOfWeek.SATURDAY || x.dayOfWeek == DayOfWeek.SUNDAY) x = x.plusDays(1)
        return x
    }

    fun addWorkingDays(d: LocalDate, n: Int): LocalDate {
        var x = d
        repeat(n) { x = nextWorkingDay(x) }
        return x
    }
}
