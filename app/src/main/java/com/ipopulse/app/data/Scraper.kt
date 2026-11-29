package com.ipopulse.app.data

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.time.LocalDate

object Sources {
    const val GMP = "https://ipowatch.in/ipo-grey-market-premium-latest-ipo-gmp/"
    const val CALENDAR = "https://ipowatch.in/upcoming-ipo-calendar-ipo-list/"
    const val LISTED = "https://www.ipomarket.in/ipo/listed"
}

/**
 * Reads public IPO pages. Parsing is driven by column/row *labels* (not positions),
 * so small layout changes on the source site don't break the app.
 */
object Scraper {
    private const val UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    fun fetch(url: String): Document = Jsoup.connect(url)
        .userAgent(UA)
        .referrer("https://www.google.com/")
        .header("Accept-Language", "en-IN,en;q=0.9")
        .timeout(25_000)
        .maxBodySize(0)
        .followRedirects(true)
        .get()

    // ---------- generic table reading ----------

    data class Row(val cells: List<String>, val links: List<String?>) {
        fun at(i: Int): String? = if (i in cells.indices) cells[i] else null
        fun linkAt(i: Int): String? = (if (i in links.indices) links[i] else null) ?: links.firstOrNull { it != null }
    }

    data class Grid(val title: String, val headers: List<String>, val rows: List<Row>) {
        fun col(vararg keys: String, not: String? = null): Int {
            for (k in keys) {
                val i = headers.indexOfFirst { h ->
                    val l = h.lowercase()
                    l.contains(k) && (not == null || !l.contains(not))
                }
                if (i >= 0) return i
            }
            return -1
        }

        fun has(k: String): Boolean = headers.any { it.lowercase().contains(k) }
    }

    private fun clean(s: String) = TextParse.clean(s)

    fun grids(doc: Document): List<Grid> = doc.select("table").mapNotNull { t -> gridOf(t) }

    private fun gridOf(t: Element): Grid? {
        val trs = t.select("tr").filter { tr -> tr.parents().firstOrNull { it.tagName() == "table" } === t }
        if (trs.isEmpty()) return null
        val first = trs.first()
        val firstCells = first.children().filter { it.tagName() == "td" || it.tagName() == "th" }
        val firstIsHeader = first.select("th").isNotEmpty() ||
            first.parent()?.tagName() == "thead" ||
            firstCells.size > 2
        val headers = if (firstIsHeader) firstCells.map { clean(it.text()) } else emptyList()
        val body = if (firstIsHeader) trs.drop(1) else trs
        val rows = body.mapNotNull { tr ->
            val cells = tr.children().filter { it.tagName() == "td" || it.tagName() == "th" }
            if (cells.isEmpty()) null
            else Row(
                cells.map { clean(it.text()) },
                cells.map { c -> c.selectFirst("a[href]")?.absUrl("href")?.takeIf { it.isNotBlank() } },
            )
        }
        val caption = t.selectFirst("caption")?.text()?.let { clean(it) }
        return Grid(caption ?: headingFor(t), headers, rows)
    }

    private val headingTags = setOf("h1", "h2", "h3", "h4", "h5")

    private fun headingFor(t: Element): String {
        var el: Element? = t
        repeat(6) {
            val cur = el ?: return ""
            var sib = cur.previousElementSibling()
            var hops = 0
            while (sib != null && hops < 8) {
                if (sib.tagName() in headingTags) return clean(sib.text())
                val inner = sib.select("h1,h2,h3,h4,h5").lastOrNull()
                if (inner != null) return clean(inner.text())
                sib = sib.previousElementSibling()
                hops++
            }
            el = cur.parent()
        }
        return ""
    }

    private val smeRe = Regex("""\bsme\b|emerge""", RegexOption.IGNORE_CASE)
    private fun typeOf(t: String): String = if (smeRe.containsMatchIn(t)) "SME" else "Mainboard"

    // ---------- list pages ----------

    fun gmpList(): List<Ipo> {
        val doc = fetch(Sources.GMP)
        val now = System.currentTimeMillis()
        return grids(doc)
            .filter { it.has("gmp") && (it.has("name") || it.has("ipo") || it.has("company")) && !it.has("kpi") }
            .flatMap { g ->
                val ni = g.col("ipo name", "company", "name").let { if (it < 0) 0 else it }
                val gi = g.col("gmp")
                val pi = g.col("price")
                val di = g.col("date", not = "updat")
                val ti = g.col("type")
                val si = g.col("status")
                val ui = g.col("updat")
                val tr = g.col("trend")
                val li = g.col("lot")
                val su = g.col("subscri")
                g.rows.mapNotNull { r ->
                    val raw = r.at(ni) ?: return@mapNotNull null
                    val name = TextParse.cleanName(raw)
                    if (name.isBlank() || name.length > 120) return@mapNotNull null
                    val id = TextParse.key(name)
                    if (id.isBlank()) return@mapNotNull null
                    val (o, c) = TextParse.range(r.at(di))
                    val (pl, ph) = TextParse.prices(r.at(pi))
                    val typeText = r.at(ti).orEmpty()
                    Ipo(
                        id = id,
                        name = name,
                        url = r.linkAt(ni),
                        type = typeOf("$typeText ${g.title}"),
                        exchange = typeText.ifBlank { null },
                        gmp = TextParse.gmp(r.at(gi)),
                        gmpText = r.at(gi),
                        gmpTrend = r.at(tr),
                        priceLow = pl,
                        priceHigh = ph,
                        priceText = r.at(pi),
                        openDate = o?.toString(),
                        closeDate = c?.toString(),
                        statusText = r.at(si),
                        lotSize = TextParse.int(r.at(li)),
                        subscriptionText = r.at(su),
                        gmpUpdated = r.at(ui),
                        firstSeen = now,
                        lastSeen = now,
                    )
                }
            }
    }

    fun calendar(): List<Ipo> {
        val doc = fetch(Sources.CALENDAR)
        val now = System.currentTimeMillis()
        return grids(doc)
            .filter { (it.has("company") || it.has("ipo")) && it.has("date") && !it.has("gmp") }
            .flatMap { g ->
                val ni = g.col("company", "ipo name", "name", "ipo").let { if (it < 0) 0 else it }
                val di = g.col("date")
                val pi = g.col("price")
                val li = g.col("lot")
                val su = g.col("subscri")
                val si = g.col("status")
                val ti = g.col("type", "exchange")
                g.rows.mapNotNull { r ->
                    val raw = r.at(ni) ?: return@mapNotNull null
                    val name = TextParse.cleanName(raw)
                    if (name.isBlank() || name.length > 120) return@mapNotNull null
                    val id = TextParse.key(name)
                    if (id.isBlank()) return@mapNotNull null
                    val (o, c) = TextParse.range(r.at(di))
                    val (pl, ph) = TextParse.prices(r.at(pi))
                    Ipo(
                        id = id,
                        name = name,
                        url = r.linkAt(ni),
                        type = typeOf("${r.at(ti).orEmpty()} ${g.title}"),
                        priceLow = pl,
                        priceHigh = ph,
                        priceText = r.at(pi),
                        openDate = o?.toString(),
                        closeDate = c?.toString(),
                        statusText = r.at(si),
                        lotSize = TextParse.int(r.at(li)),
                        subscriptionText = r.at(su),
                        firstSeen = now,
                        lastSeen = now,
                    )
                }
            }
    }

    /** Drops an avatar-initials prefix such as "TI Tonbo Imaging" or "KU Kusumgar". */
    fun stripInitials(name: String): String {
        val w = name.trim().split(" ").filter { it.isNotBlank() }
        if (w.size < 2) return name.trim()
        val first = w[0]
        if (first.length !in 1..3 || first.any { !it.isUpperCase() }) return name.trim()
        val rest = w.drop(1)
        val initials = rest.take(first.length).joinToString("") { it.take(1).uppercase() }
        val firstTwo = rest[0].take(first.length).uppercase()
        return if (initials == first || firstTwo == first) rest.joinToString(" ") else name.trim()
    }

    fun ipowatchUrlFor(name: String): String {
        val slug = name.lowercase().replace("&", "").replace(Regex("[^a-z0-9]+"), "-").trim('-')
        return "https://ipowatch.in/$slug-ipo-details/"
    }

    /** Recently listed IPOs with listing price, listing gain and current price. */
    fun listed(): List<Ipo> {
        val doc = fetch(Sources.LISTED)
        val now = System.currentTimeMillis()
        return grids(doc)
            .filter { it.has("listing") && (it.has("company") || it.has("ipo")) }
            .flatMap { g ->
                val ni = g.col("company", "ipo", "name").let { if (it < 0) 0 else it }
                val di = g.col("listed date", "listing date", "date")
                val pi = g.col("ipo price", "issue price", "price")
                val lp = g.col("listing price")
                val lg = g.col("listing gain", "gain")
                val ci = g.col("cmp", "current")
                val ri = g.col("return")
                val sme = smeRe.containsMatchIn(g.title)
                g.rows.mapNotNull { r ->
                    val raw = r.at(ni) ?: return@mapNotNull null
                    val name = TextParse.cleanName(stripInitials(TextParse.dedupe(raw)))
                    if (name.isBlank() || name.length > 120) return@mapNotNull null
                    val id = TextParse.key(name)
                    if (id.isBlank()) return@mapNotNull null
                    val price = TextParse.prices(r.at(pi)).second
                    Ipo(
                        id = id,
                        name = name.replace(Regex("""\s+(Limited|Ltd\.?)$""", RegexOption.IGNORE_CASE), ""),
                        url = ipowatchUrlFor(name.replace(Regex("""\s+(Limited|Ltd\.?)$""", RegexOption.IGNORE_CASE), "")),
                        type = if (sme) "SME" else "Mainboard",
                        priceLow = price,
                        priceHigh = price,
                        priceText = r.at(pi),
                        statusText = "Listed",
                        listedDate = TextParse.date(r.at(di))?.toString(),
                        listingPrice = TextParse.prices(r.at(lp)).second,
                        listingGainPct = TextParse.numbers(r.at(lg)).firstOrNull(),
                        cmp = TextParse.prices(r.at(ci)).second,
                        returnPct = TextParse.numbers(r.at(ri)).firstOrNull(),
                        firstSeen = now,
                        lastSeen = now,
                    )
                }
            }
    }

    // ---------- detail page ----------

    fun detail(id: String, url: String): IpoDetail = parseDetail(id, fetch(url))

    private val timesRe = Regex("""\d+(\.\d+)?\s*x\b|times""", RegexOption.IGNORE_CASE)

    fun parseDetail(id: String, doc: Document): IpoDetail {
        val gs = grids(doc)
        val kv = LinkedHashMap<String, String>()
        fun addKv(k: String, v: String) {
            val kk = k.trim().trimEnd(':').trim()
            if (kk.isNotBlank() && kk.length <= 60 && v.isNotBlank() && !kv.containsKey(kk)) kv[kk] = v
        }
        gs.forEach { g ->
            if (g.headers.size <= 2) {
                if (g.headers.size == 2) addKv(g.headers[0], g.headers[1])
                g.rows.forEach { r -> if (r.cells.size == 2) addKv(r.cells[0], r.cells[1]) }
            }
        }
        // "<li><strong>Label:</strong> value</li>" style facts
        for (e in doc.select("li, p")) {
            val s = e.selectFirst("strong, b") ?: continue
            val label = clean(s.text()).trimEnd(':').trim()
            val full = clean(e.text())
            if (label.length in 3..40 && full.length > label.length + 1 && full.length < 160 && full.startsWith(label)) {
                addKv(label, full.removePrefix(label).trim().trimStart(':', '-', '–').trim())
            }
        }

        fun findAll(vararg keys: String): List<String> =
            keys.flatMap { k -> kv.entries.filter { it.key.lowercase().contains(k) }.map { it.value } }

        fun find(vararg keys: String): String? = findAll(*keys).firstOrNull()
        fun findDate(vararg keys: String): LocalDate? = findAll(*keys).firstNotNullOfOrNull { TextParse.date(it) }

        val bodyText = clean(doc.body()?.text() ?: "")
        fun textDate(vararg labels: String): LocalDate? {
            for (l in labels) {
                var i = bodyText.indexOf(l, ignoreCase = true)
                var guard = 0
                while (i >= 0 && guard++ < 5) {
                    val from = i + l.length
                    val d = TextParse.date(bodyText.substring(from, minOf(bodyText.length, from + 40)))
                    if (d != null) return d
                    i = bodyText.indexOf(l, from, ignoreCase = true)
                }
            }
            return null
        }

        val ipoDate = TextParse.range(find("ipo date", "issue date", "bidding date"))
        val open = findDate("ipo open", "opening date", "open date", "issue open", "opens")
            ?: ipoDate.first ?: textDate("IPO Open", "Opening Date")
        val close = findDate("ipo close", "closing date", "close date", "issue close", "closes")
            ?: ipoDate.second ?: textDate("IPO Close", "Closing Date")
        val allot = findDate("basis of allotment", "allotment date", "finalization of allotment", "allotment")
            ?: textDate("Basis of Allotment", "Allotment Date")
        val refund = findDate("refund") ?: textDate("Refunds", "Initiation of Refund")
        val demat = findDate("demat", "credit of shares", "credit to demat") ?: textDate("Demat Credit", "Credit of Shares")
        val listing = findDate("listing date", "listing on", "listing") ?: textDate("Listing Date")

        val factSpec = listOf(
            "Price Band" to arrayOf("price band", "issue price"),
            "Lot Size" to arrayOf("lot size", "market lot"),
            "Min Investment" to arrayOf("min investment", "minimum investment"),
            "Issue Size" to arrayOf("total issue size", "issue size"),
            "Fresh Issue" to arrayOf("fresh issue"),
            "Offer for Sale" to arrayOf("offer for sale"),
            "Face Value" to arrayOf("face value"),
            "Issue Type" to arrayOf("issue type"),
            "Sale Type" to arrayOf("sale type"),
            "Listing At" to arrayOf("listing at", "listing exchange"),
            "Retail Quota" to arrayOf("retail portion", "retail quota"),
            "Employee Discount" to arrayOf("employee discount"),
            "Total Bid Amount" to arrayOf("total subscription amount"),
        )
        val facts = LinkedHashMap<String, String>()
        factSpec.forEach { (label, keys) -> find(*keys)?.let { facts[label] = it } }

        // Subscription
        val subGrid = gs.firstOrNull { it.has("categor") && it.has("subscri") }
            ?: gs.firstOrNull { g -> g.has("categor") && g.headers.any { h -> h.contains("(x)") || h.lowercase().contains("times") } }
        val subs = subGrid?.let { g ->
            val ci = g.col("categor").coerceAtLeast(0)
            val xi = g.col("subscri", "times", "(x)")
            val oi = g.col("offered")
            val bi = g.col("bid")
            val ai = g.col("amount")
            g.rows.mapNotNull { r ->
                val cat = r.at(ci)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val x = r.at(xi)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                SubRow(cat, x, r.at(oi), r.at(bi), r.at(ai))
            }
        } ?: emptyList()
        val total = subs.firstOrNull { it.category.lowercase().startsWith("total") }?.times
            ?: findAll("subscription").firstOrNull { timesRe.containsMatchIn(it) }

        // GMP history
        val navTitles = listOf("upcoming", "latest", "recent", "mainboard ipo", "sme ipo", "current ipo", "ongoing", "trending")
        val gmpCandidates = gs.filter { g ->
            g.has("gmp") && g.has("date") && g.rows.size >= 2 && !g.has("ipo name") && !g.has("company") &&
                navTitles.none { g.title.lowercase().contains(it) }
        }
        val gmpGrid = gmpCandidates.firstOrNull { it.has("trend") || it.title.lowercase().contains("gmp") }
            ?: gmpCandidates.firstOrNull()
        val hist = gmpGrid?.let { g ->
            val di = g.col("date")
            val gi = g.col("gmp")
            val pts = g.rows.mapNotNull { r ->
                val v = TextParse.gmp(r.at(gi)) ?: return@mapNotNull null
                val raw = r.at(di).orEmpty()
                Triple(TextParse.date(raw), raw, v)
            }
            val sorted = if (pts.all { it.first != null }) pts.sortedBy { it.first } else pts.reversed()
            sorted.map { (d, raw, v) -> GmpPoint(if (d != null) Fmt.d(d) else raw.take(12), v) }
        } ?: emptyList()

        // Valuation / KPIs
        val kpis = LinkedHashMap<String, String>()
        gs.filter { it.has("kpi") }.forEach { g ->
            g.rows.forEach { r -> if (r.cells.size >= 2 && r.cells[0].isNotBlank()) kpis.putIfAbsent(r.cells[0], r.cells[1]) }
        }
        if (kpis.isEmpty()) {
            val kk = listOf("p/e", "roe", "roce", "eps", "ronw", "market cap", "debt/equity", "nav", "margin", "p/b", "price to book")
            kv.forEach { (k, v) -> if (kk.any { k.lowercase().contains(it) }) kpis.putIfAbsent(k, v) }
        }
        find("market cap", "market capitalisation", "market capitalization")?.let { kpis.putIfAbsent("Market Cap", it) }

        // Registrar
        val regText = find("registrar")
        var registrar: Registrar? = Registrars.match(regText)
        if (registrar == null) {
            var i = bodyText.indexOf("Registrar", ignoreCase = true)
            var guard = 0
            while (i >= 0 && registrar == null && guard++ < 10) {
                registrar = Registrars.match(bodyText.substring(i, minOf(bodyText.length, i + 220)))
                i = bodyText.indexOf("Registrar", i + 9, ignoreCase = true)
            }
        }

        // Remaining tables, shown under "More data"
        val skip = navTitles + "allotment status"
        val tables = gs.filter { g ->
            g !== subGrid && g !== gmpGrid && g.rows.isNotEmpty() && g.rows.size <= 80 &&
                (g.headers.size >= 2 || g.rows.any { it.cells.size >= 2 }) &&
                skip.none { g.title.lowercase().contains(it) } && !g.has("ipo name")
        }.take(16).map { g ->
            DataTable(g.title.ifBlank { g.headers.firstOrNull() ?: "Details" }, g.headers, g.rows.map { it.cells })
        }

        val about = doc.select("p").map { clean(it.text()) }.firstOrNull { t ->
            t.length in 120..1200 && (t.contains("incorporated", true) || t.contains("engaged in", true) || t.contains("is a company", true))
        }

        return IpoDetail(
            id = id,
            fetchedAt = System.currentTimeMillis(),
            facts = facts,
            openDate = open?.toString(),
            closeDate = close?.toString(),
            allotmentDate = allot?.toString(),
            refundDate = refund?.toString(),
            dematDate = demat?.toString(),
            listingDate = listing?.toString(),
            lotSize = TextParse.int(find("lot size", "market lot")),
            issueSize = find("total issue size", "issue size"),
            priceText = find("price band", "issue price"),
            registrar = registrar?.name ?: regText,
            subscription = subs,
            totalSubscription = total,
            gmpHistory = hist,
            kpis = kpis,
            tables = tables,
            about = about,
        )
    }
}
