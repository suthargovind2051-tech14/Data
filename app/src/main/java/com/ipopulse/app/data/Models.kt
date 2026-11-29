package com.ipopulse.app.data

import kotlinx.serialization.Serializable
import java.time.LocalDate

enum class Phase { UPCOMING, OPEN, CLOSED, LISTED }

/** One row from the IPO list / GMP pages. */
@Serializable
data class Ipo(
    val id: String,
    val name: String,
    val url: String? = null,
    val type: String = "Mainboard",
    val exchange: String? = null,
    val gmp: Double? = null,
    val gmpText: String? = null,
    val gmpTrend: String? = null,
    val priceLow: Double? = null,
    val priceHigh: Double? = null,
    val priceText: String? = null,
    val openDate: String? = null,
    val closeDate: String? = null,
    val statusText: String? = null,
    val lotSize: Int? = null,
    val subscriptionText: String? = null,
    val gmpUpdated: String? = null,
    val listedDate: String? = null,
    val listingPrice: Double? = null,
    val listingGainPct: Double? = null,
    val cmp: Double? = null,
    val returnPct: Double? = null,
    val firstSeen: Long = 0L,
    val lastSeen: Long = 0L,
)

@Serializable
data class DataTable(val title: String, val headers: List<String>, val rows: List<List<String>>)

@Serializable
data class GmpPoint(val label: String, val gmp: Double)

@Serializable
data class SubRow(
    val category: String,
    val times: String,
    val offered: String? = null,
    val bid: String? = null,
    val amount: String? = null,
)

/** Everything read from an IPO's own detail page. */
@Serializable
data class IpoDetail(
    val id: String,
    val fetchedAt: Long,
    val facts: Map<String, String> = emptyMap(),
    val openDate: String? = null,
    val closeDate: String? = null,
    val allotmentDate: String? = null,
    val refundDate: String? = null,
    val dematDate: String? = null,
    val listingDate: String? = null,
    val lotSize: Int? = null,
    val issueSize: String? = null,
    val priceText: String? = null,
    val registrar: String? = null,
    val subscription: List<SubRow> = emptyList(),
    val totalSubscription: String? = null,
    val gmpHistory: List<GmpPoint> = emptyList(),
    val kpis: Map<String, String> = emptyMap(),
    val tables: List<DataTable> = emptyList(),
    val about: String? = null,
)

@Serializable
data class PanCard(val id: String, val pan: String, val name: String)

object AllotStatus {
    const val ALLOTTED = "ALLOTTED"
    const val NOT_ALLOTTED = "NOT_ALLOTTED"
    const val NOT_APPLIED = "NOT_APPLIED"
    /** The registrar found no application for this PAN. */
    const val NO_RECORD = "NO_RECORD"

    /** Stored values may carry a share count: "ALLOTTED:55". */
    fun base(s: String?): String? = s?.substringBefore(':')
    fun shares(s: String?): Int? = s?.substringAfter(':', "")?.toIntOrNull()
    fun allotted(n: Int?): String = if (n != null) "$ALLOTTED:$n" else ALLOTTED
}

/** List row + detail page merged into what the screens show. */
class IpoView(val ipo: Ipo, val detail: IpoDetail?) {
    val id: String get() = ipo.id
    val name: String get() = ipo.name
    val isSme: Boolean = ipo.type.equals("SME", ignoreCase = true)

    val open: LocalDate? = Fmt.parseIso(detail?.openDate) ?: Fmt.parseIso(ipo.openDate)
    val close: LocalDate? = Fmt.parseIso(detail?.closeDate) ?: Fmt.parseIso(ipo.closeDate)

    private val allotActual: LocalDate? = Fmt.parseIso(detail?.allotmentDate)
    val allotment: LocalDate? = allotActual ?: close?.let { Biz.nextWorkingDay(it) }
    val allotmentEstimated: Boolean = allotActual == null && allotment != null

    val refund: LocalDate? = Fmt.parseIso(detail?.refundDate)
    val demat: LocalDate? = Fmt.parseIso(detail?.dematDate)

    private val listActual: LocalDate? = Fmt.parseIso(detail?.listingDate) ?: Fmt.parseIso(ipo.listedDate)
    val listing: LocalDate? = listActual ?: allotment?.let { Biz.addWorkingDays(it, 2) }
    val listingEstimated: Boolean = listActual == null && listing != null

    private val detailPrices = TextParse.prices(detail?.priceText)
    val priceLow: Double? = ipo.priceLow ?: detailPrices.first
    val priceHigh: Double? = ipo.priceHigh ?: detailPrices.second
    val priceLabel: String = when {
        priceHigh == null -> "TBA"
        priceLow != null && priceLow != priceHigh -> "₹${Fmt.num(priceLow)}–${Fmt.num(priceHigh)}"
        else -> Fmt.rupee(priceHigh)
    }

    val lot: Int? = detail?.lotSize ?: ipo.lotSize
    val minInvest: Double? = if (lot != null && priceHigh != null) lot * priceHigh else null

    val gmp: Double? = ipo.gmp ?: detail?.gmpHistory?.lastOrNull()?.gmp
    val gmpPct: Double? = if (gmp != null && priceHigh != null && priceHigh > 0) gmp / priceHigh * 100 else null
    val estListing: Double? = if (gmp != null && priceHigh != null) priceHigh + gmp else null

    val subscription: String? = detail?.totalSubscription
        ?: ipo.subscriptionText?.takeIf { s -> s.any { it.isDigit() } }
    val subscriptionTimes: Double? = TextParse.numbers(subscription).firstOrNull()

    val registrar: Registrar? = Registrars.match(detail?.registrar)

    val phase: Phase = computePhase()

    private fun computePhase(): Phase {
        val t = today()
        val s = ipo.statusText?.lowercase() ?: ""
        if (s.contains("listed") && !s.contains("not listed")) return Phase.LISTED
        if (ipo.listingPrice != null || ipo.listedDate != null) return Phase.LISTED
        if (listActual != null && !t.isBefore(listActual)) return Phase.LISTED
        if (open != null && close != null) {
            return when {
                t.isBefore(open) -> Phase.UPCOMING
                !t.isAfter(close) -> Phase.OPEN
                listing != null && t.isAfter(listing) -> Phase.LISTED
                else -> Phase.CLOSED
            }
        }
        return when {
            s.contains("open") || s.contains("live") -> Phase.OPEN
            s.contains("close") || s.contains("allot") -> Phase.CLOSED
            open != null && t.isBefore(open) -> Phase.UPCOMING
            close != null && t.isAfter(close) -> Phase.CLOSED
            else -> Phase.UPCOMING
        }
    }
}
