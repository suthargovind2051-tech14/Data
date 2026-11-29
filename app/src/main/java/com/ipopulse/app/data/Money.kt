package com.ipopulse.app.data

import java.time.ZonedDateTime
import kotlin.math.floor

/** Profit and timing maths shown on cards and IPO pages. */
object Money {
    private const val RETAIL_MAX = 200_000.0   // individual (retail) applications up to ₹2 lakh
    private const val SHNI_MAX = 1_000_000.0   // small HNI up to ₹10 lakh

    fun lotCost(v: IpoView): Double? = if (v.lot != null && v.priceHigh != null) v.lot * v.priceHigh else null

    /** Minimum lots for a category, from the IPO's own lot table when available. */
    private fun lotsFromTable(v: IpoView, vararg keys: String): Int? {
        val t = v.detail?.tables?.firstOrNull { it.title.contains("lot", true) && it.headers.any { h -> h.contains("lot", true) } } ?: return null
        val li = t.headers.indexOfFirst { it.equals("lots", true) || it.contains("lot", true) }.takeIf { it >= 0 } ?: return null
        val row = t.rows.firstOrNull { r ->
            val l = r.firstOrNull()?.lowercase() ?: return@firstOrNull false
            keys.any { l.contains(it) } && l.contains("min")
        } ?: return null
        return row.getOrNull(li)?.let { TextParse.int(it) }
    }

    fun retailLots(v: IpoView): Int = lotsFromTable(v, "retail", "individual") ?: if (v.isSme) 2 else 1

    fun shniLots(v: IpoView): Int? = lotsFromTable(v, "s-hni", "shni", "s hni", "small")
        ?: lotCost(v)?.let { floor(RETAIL_MAX / it).toInt() + 1 }

    /** Expected profit at the current GMP for the smallest retail application. */
    fun retailProfit(v: IpoView): Double? {
        val g = v.gmp ?: return null
        val lot = v.lot ?: return null
        return g * lot * retailLots(v)
    }

    fun shniProfit(v: IpoView): Double? {
        val g = v.gmp ?: return null
        val lot = v.lot ?: return null
        val lots = shniLots(v) ?: return null
        return g * lot * lots
    }

    fun listingProfit(v: IpoView): Double? {
        val l = v.ipo.listingPrice ?: return null
        val p = v.priceHigh ?: return null
        val lot = v.lot ?: return null
        return (l - p) * lot * retailLots(v)
    }

    fun currentProfit(v: IpoView): Double? {
        val c = v.ipo.cmp ?: return null
        val p = v.priceHigh ?: return null
        val lot = v.lot ?: return null
        return (c - p) * lot * retailLots(v)
    }

    fun changePct(price: Double?, base: Double?): Double? =
        if (price != null && base != null && base > 0) (price - base) / base * 100 else null
}

/** Bidding opens at 10:00 and closes at 17:00 IST on the issue dates. */
object Countdown {
    fun closesAt(v: IpoView): ZonedDateTime? = v.close?.atTime(17, 0)?.atZone(IST)
    fun opensAt(v: IpoView): ZonedDateTime? = v.open?.atTime(10, 0)?.atZone(IST)

    /** Milliseconds left, or null if already past. */
    fun left(target: ZonedDateTime?, nowMs: Long): Long? {
        val t = target?.toInstant()?.toEpochMilli() ?: return null
        return (t - nowMs).takeIf { it > 0 }
    }

    /** "16:39:53" under a day, otherwise "2d 4h". */
    fun format(ms: Long): String {
        val s = ms / 1000
        val d = s / 86_400
        val h = (s % 86_400) / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (d >= 1) "${d}d ${h}h" else "%02d:%02d:%02d".format(h, m, sec)
    }
}
