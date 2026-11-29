package com.ipopulse.app.data

import kotlin.math.abs
import kotlin.math.roundToInt

enum class Tone { GOOD, BAD, NEUTRAL }
enum class Level { STRONG, MODERATE, WEAK, UNKNOWN }

data class Point(val text: String, val tone: Tone)

data class Verdict(
    /** Short label for lists: "Listing gain", "Long term", "Both", "Mixed", "Skip". */
    val tag: String,
    /** One-line view, e.g. "Apply for listing gains only". */
    val headline: String,
    val summary: String,
    val listing: Level,
    val fundamentals: Level,
    val points: List<Point>,
    val highlights: List<Point>,
)

/**
 * Rule-based reading of the public data for one IPO. Every rule is listed in [Verdict.points] so the
 * user can see why. It is a summary of the numbers, not investment advice.
 */
object Insights {

    fun of(v: IpoView): Verdict {
        val d = v.detail
        val listingPts = mutableListOf<Point>()
        val fundPts = mutableListOf<Point>()
        var listingScore = 0
        var listingSignals = 0
        var fundScore = 0
        var fundSignals = 0

        // ---------- Listing: grey market and demand ----------
        v.gmpPct?.let { g ->
            listingSignals++
            when {
                g >= 25 -> { listingScore += 2; listingPts += Point("GMP is ${pct(g)} over the issue price, strong grey-market demand", Tone.GOOD) }
                g >= 10 -> { listingScore += 1; listingPts += Point("GMP is ${pct(g)} over the issue price", Tone.GOOD) }
                g < 0 -> { listingScore -= 2; listingPts += Point("GMP is negative (${pct(g)}), the grey market expects a listing below issue price", Tone.BAD) }
                g <= 3 -> { listingScore -= 1; listingPts += Point("GMP is flat (${pct(g)}), little listing premium expected", Tone.BAD) }
                else -> listingPts += Point("GMP is a modest ${pct(g)}", Tone.NEUTRAL)
            }
        }
        val subs = d?.subscription.orEmpty()
        fun times(vararg keys: String): Double? = subs.firstOrNull { r -> keys.any { r.category.lowercase().startsWith(it) } }
            ?.let { TextParse.numbers(it.times).firstOrNull() }
        val total = times("total") ?: v.subscriptionTimes
        val qib = times("qib")
        val retail = times("retail", "individual", "rii")
        val nii = times("nii", "hni")
        val closed = v.phase == Phase.CLOSED || v.phase == Phase.LISTED
        total?.let { t ->
            listingSignals++
            when {
                t >= 50 -> { listingScore += 2; listingPts += Point("Subscribed ${x(t)} overall, very high demand", Tone.GOOD) }
                t >= 10 -> { listingScore += 1; listingPts += Point("Subscribed ${x(t)} overall", Tone.GOOD) }
                closed && t < 1 -> { listingScore -= 2; listingPts += Point("Undersubscribed at ${x(t)}", Tone.BAD) }
                closed && t < 3 -> { listingScore -= 1; listingPts += Point("Only ${x(t)} subscribed at close", Tone.BAD) }
                else -> listingPts += Point("Subscribed ${x(t)} so far", Tone.NEUTRAL)
            }
        }
        qib?.let { q ->
            when {
                q >= 20 -> { listingScore += 1; listingPts += Point("Institutions (QIB) bid ${x(q)}", Tone.GOOD) }
                closed && q < 1 -> { listingScore -= 1; listingPts += Point("Institutions (QIB) bid only ${x(q)}", Tone.BAD) }
                else -> listingPts += Point("Institutions (QIB) at ${x(q)}", Tone.NEUTRAL)
            }
        }
        if (retail != null && total != null && retail > 0 && qib != null && retail > qib * 3 && retail > 5) {
            listingPts += Point("Demand is mostly retail (${x(retail)}), institutions are cooler", Tone.NEUTRAL)
        }
        if (nii != null && nii >= 50) listingPts += Point("Big investors (NII) bid ${x(nii)}", Tone.GOOD)

        // ---------- Fundamentals ----------
        val fin = financials(d)
        fin?.let { f ->
            f.patLatest?.let { p ->
                fundSignals++
                if (p > 0) { fundScore += 1; fundPts += Point("Profitable: ₹${cr(p)} Cr profit in ${f.latestLabel}", Tone.GOOD) }
                else { fundScore -= 2; fundPts += Point("Loss-making: loss of ₹${cr(abs(p))} Cr in ${f.latestLabel}", Tone.BAD) }
            }
            f.revenueGrowth?.let { g ->
                fundSignals++
                when {
                    g >= 15 -> { fundScore += 1; fundPts += Point("Revenue grew ${pct(g)} year on year", Tone.GOOD) }
                    g < 0 -> { fundScore -= 1; fundPts += Point("Revenue fell ${pct(abs(g), false)} year on year", Tone.BAD) }
                    else -> fundPts += Point("Revenue grew ${pct(g)} year on year", Tone.NEUTRAL)
                }
            }
            f.patGrowth?.let { g ->
                if (f.patPrev != null && f.patPrev > 0 && (f.patLatest ?: 0.0) > 0) {
                    fundSignals++
                    when {
                        g >= 20 -> { fundScore += 1; fundPts += Point("Profit grew ${pct(g)} year on year", Tone.GOOD) }
                        g < 0 -> { fundScore -= 1; fundPts += Point("Profit fell ${pct(abs(g), false)} year on year", Tone.BAD) }
                        else -> fundPts += Point("Profit grew ${pct(g)} year on year", Tone.NEUTRAL)
                    }
                }
            }
            f.debtToNetWorth?.let { de ->
                fundSignals++
                when {
                    de <= 0.5 -> { fundScore += 1; fundPts += Point("Low debt: borrowings are ${"%.2f".format(de)}x net worth", Tone.GOOD) }
                    de > 1.5 -> { fundScore -= 1; fundPts += Point("High debt: borrowings are ${"%.2f".format(de)}x net worth", Tone.BAD) }
                    else -> fundPts += Point("Debt is ${"%.2f".format(de)}x net worth", Tone.NEUTRAL)
                }
            }
        }
        val kpi = d?.kpis.orEmpty()
        fun kpiNum(vararg keys: String): Double? = kpi.entries.firstOrNull { e -> keys.any { e.key.lowercase().contains(it) } }
            ?.let { TextParse.numbers(it.value).firstOrNull() }
        val roe = kpiNum("roe", "return on equity") ?: kpiNum("ronw", "return on net worth")
        roe?.let { r ->
            fundSignals++
            when {
                r >= 15 -> { fundScore += 1; fundPts += Point("Return on equity ${pct(r, false)}, efficient use of capital", Tone.GOOD) }
                r < 8 -> { fundScore -= 1; fundPts += Point("Return on equity only ${pct(r, false)}", Tone.BAD) }
                else -> fundPts += Point("Return on equity ${pct(r, false)}", Tone.NEUTRAL)
            }
        }
        if (fin?.debtToNetWorth == null) {
            kpiNum("debt/equity", "debt to equity", "d/e")?.let { de ->
                fundSignals++
                when {
                    de <= 0.5 -> { fundScore += 1; fundPts += Point("Low debt (debt/equity ${"%.2f".format(de)})", Tone.GOOD) }
                    de > 1.5 -> { fundScore -= 1; fundPts += Point("High debt (debt/equity ${"%.2f".format(de)})", Tone.BAD) }
                    else -> {}
                }
            }
        }
        val pe = kpiNum("p/e", "price/earning", "price to earning")?.takeIf { it > 0 }
        val peerPe = peerMedianPe(d)
        pe?.let { p ->
            fundSignals++
            when {
                peerPe != null && p <= peerPe * 0.9 -> { fundScore += 1; fundPts += Point("Priced at ${"%.1f".format(p)}x earnings, cheaper than peers (${"%.1f".format(peerPe)}x)", Tone.GOOD) }
                peerPe != null && p >= peerPe * 1.3 -> { fundScore -= 1; fundPts += Point("Priced at ${"%.1f".format(p)}x earnings, expensive against peers (${"%.1f".format(peerPe)}x)", Tone.BAD) }
                peerPe == null && p > 60 -> { fundScore -= 1; fundPts += Point("Priced at ${"%.1f".format(p)}x earnings, a rich valuation", Tone.BAD) }
                peerPe != null -> fundPts += Point("Priced at ${"%.1f".format(p)}x earnings, in line with peers (${"%.1f".format(peerPe)}x)", Tone.NEUTRAL)
                else -> fundPts += Point("Priced at ${"%.1f".format(p)}x earnings", Tone.NEUTRAL)
            }
        }
        ofsShare(d)?.let { s ->
            when {
                s >= 75 -> { fundScore -= 1; fundPts += Point("${s.roundToInt()}% of the issue is existing holders selling (OFS); little new money for the company", Tone.BAD) }
                s <= 25 -> fundPts += Point("Mostly fresh issue: ${(100 - s).roundToInt()}% of the money goes to the company", Tone.GOOD)
                else -> fundPts += Point("${s.roundToInt()}% of the issue is an offer for sale by existing holders", Tone.NEUTRAL)
            }
        }
        promoterPost(d)?.let { p ->
            if (p < 50) fundPts += Point("Promoters will hold only ${pct(p, false)} after the IPO", Tone.BAD)
        }
        if (v.isSme) fundPts += Point("SME issue: smaller company, larger lot size and thinner trading after listing", Tone.NEUTRAL)

        val listing = level(listingScore, listingSignals, minSignals = 1)
        val fundamentals = level(fundScore, fundSignals, minSignals = 3)

        val (tag, headline) = when {
            v.phase == Phase.LISTED -> {
                val g = v.ipo.listingGainPct
                (if (fundamentals == Level.STRONG) "Long term" else "Listed") to
                    (if (g != null) "Listed at ${pct(g)}. " else "Already listed. ") + when (fundamentals) {
                        Level.STRONG -> "Fundamentals look strong for holding"
                        Level.MODERATE -> "Fundamentals are mixed"
                        Level.WEAK -> "Fundamentals look weak"
                        Level.UNKNOWN -> "Not enough data on fundamentals"
                    }
            }
            listing == Level.UNKNOWN && fundamentals == Level.UNKNOWN -> "Wait" to "Not enough data yet; check back once subscription opens"
            listing == Level.STRONG && fundamentals != Level.WEAK -> "Both" to "Apply: strong listing demand and sound fundamentals"
            listing == Level.STRONG -> "Listing gain" to "Apply for listing gains only; fundamentals are weak"
            listing == Level.MODERATE && fundamentals == Level.STRONG -> "Long term" to "Apply for the long term; listing demand is moderate"
            listing == Level.WEAK && fundamentals == Level.STRONG -> "Long term" to "Long term only; weak listing demand"
            listing == Level.MODERATE && fundamentals == Level.MODERATE -> "Mixed" to "Mixed signals; apply only if you like the business"
            listing == Level.MODERATE -> "Listing gain" to "Small listing gain possible; fundamentals are weak"
            listing == Level.UNKNOWN && fundamentals == Level.STRONG -> "Long term" to "Fundamentals look strong; wait for GMP and subscription"
            listing == Level.UNKNOWN -> "Wait" to "Wait for GMP and subscription before deciding"
            fundamentals == Level.UNKNOWN && listing == Level.WEAK -> "Skip" to "Weak demand so far; consider skipping"
            listing == Level.WEAK && fundamentals == Level.WEAK -> "Skip" to "Weak demand and weak fundamentals; consider skipping"
            else -> "Mixed" to "Mixed signals; apply only if you like the business"
        }

        val summary = buildString {
            append("Listing outlook: ").append(word(listing)).append(". ")
            append("Fundamentals: ").append(word(fundamentals)).append(".")
        }
        val all = listingPts + fundPts
        // Highlights: the most decisive good and bad points first.
        val highlights = (all.filter { it.tone == Tone.BAD } + all.filter { it.tone == Tone.GOOD }).take(4)
        return Verdict(tag, headline, summary, listing, fundamentals, all, highlights)
    }

    private fun level(score: Int, signals: Int, minSignals: Int): Level = when {
        signals < minSignals -> Level.UNKNOWN
        score >= 3 -> Level.STRONG
        score >= 1 -> Level.MODERATE
        else -> Level.WEAK
    }

    fun word(l: Level): String = when (l) {
        Level.STRONG -> "strong"
        Level.MODERATE -> "moderate"
        Level.WEAK -> "weak"
        Level.UNKNOWN -> "not enough data"
    }

    private fun pct(d: Double, signed: Boolean = true): String =
        (if (signed && d > 0) "+" else "") + (if (abs(d) >= 10) d.roundToInt().toString() else "%.1f".format(d)) + "%"

    private fun x(d: Double): String = (if (d >= 10) d.roundToInt().toString() else "%.2f".format(d)) + "x"

    private fun cr(d: Double): String = if (abs(d) >= 100) "%,.0f".format(d) else "%.1f".format(d)

    // ---------- table readers ----------

    data class Fin(
        val latestLabel: String,
        val revenueGrowth: Double?,
        val patLatest: Double?,
        val patPrev: Double?,
        val patGrowth: Double?,
        val debtToNetWorth: Double?,
    )

    /** Reads the "Company Financials" table, using full financial years (March columns) for growth. */
    fun financials(d: IpoDetail?): Fin? {
        val t = d?.tables?.firstOrNull { it.title.contains("financial", true) && it.headers.size >= 3 } ?: return null
        val cols = t.headers.indices.drop(1)
        // Prefer full-year columns (31 MAR ...); fall back to all columns.
        fun year(c: Int): Int = Regex("""(19|20)\d{2}""").findAll(t.headers[c]).lastOrNull()?.value?.toIntOrNull() ?: 0
        // Newest first, whatever order the table uses.
        val yearCols = cols.filter { t.headers[it].contains("mar", true) }.ifEmpty { cols }.sortedByDescending { year(it) }
        if (yearCols.isEmpty()) return null
        fun row(vararg keys: String): List<String>? = t.rows.firstOrNull { r -> r.isNotEmpty() && keys.any { r[0].lowercase().contains(it) } }
        fun num(r: List<String>?, c: Int): Double? = r?.getOrNull(c)?.let { TextParse.numbers(it).firstOrNull() }
        val rev = row("revenue", "total income")
        val pat = row("profit after tax", "pat", "net profit")
        val worth = row("net worth")
        val debt = row("borrowing", "debt")
        val c0 = yearCols[0]
        val c1 = yearCols.getOrNull(1)
        fun growth(r: List<String>?): Double? {
            val a = num(r, c0) ?: return null
            val b = c1?.let { num(r, it) } ?: return null
            if (b == 0.0) return null
            return (a - b) / abs(b) * 100
        }
        val patNow = num(pat, c0)
        val patPrev = c1?.let { num(pat, it) }
        val nw = num(worth, c0)
        val dt = num(debt, c0)
        return Fin(
            latestLabel = "FY " + (year(c0).takeIf { it > 0 }?.toString() ?: t.headers[c0]),
            revenueGrowth = growth(rev),
            patLatest = patNow,
            patPrev = patPrev,
            patGrowth = growth(pat),
            debtToNetWorth = if (nw != null && dt != null && nw > 0) dt / nw else null,
        )
    }

    private fun peerMedianPe(d: IpoDetail?): Double? {
        val t = d?.tables?.firstOrNull { it.title.contains("peer", true) } ?: return null
        val c = t.headers.indexOfFirst { it.contains("p/e", true) || it.contains("pe ", true) }
        if (c < 0) return null
        val pes = t.rows.mapNotNull { r -> r.getOrNull(c)?.let { TextParse.numbers(it).firstOrNull() } }.filter { it in 1.0..500.0 }.sorted()
        if (pes.isEmpty()) return null
        return pes[pes.size / 2]
    }

    private fun ofsShare(d: IpoDetail?): Double? {
        val f = d?.facts ?: return null
        val fresh = f["Fresh Issue"]?.let { TextParse.numbers(it).firstOrNull() } ?: 0.0
        val ofs = f["Offer for Sale"]?.let { TextParse.numbers(it).firstOrNull() } ?: 0.0
        val sum = fresh + ofs
        if (sum <= 0) return null
        return ofs / sum * 100
    }

    private fun promoterPost(d: IpoDetail?): Double? {
        val t = d?.tables?.firstOrNull { it.title.contains("promoter", true) || it.title.contains("holding", true) } ?: return null
        val c = t.headers.indexOfFirst { it.contains("post", true) }.takeIf { it >= 0 } ?: return null
        val r = t.rows.firstOrNull { it.isNotEmpty() && it[0].contains("promoter", true) } ?: return null
        return r.getOrNull(c)?.let { TextParse.numbers(it).firstOrNull() }
    }
}
