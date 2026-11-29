package com.ipopulse.app

import com.ipopulse.app.data.Scraper
import org.junit.Test
import java.io.File

/**
 * Runs in CI against the live sources and writes what was parsed to build/probe.txt,
 * so data problems show up in the build log. It never fails the build.
 */
class DataProbeTest {
    private val out = StringBuilder()
    private fun log(s: String) { out.appendLine(s) }

    @Test
    fun probe() {
        val gmp = section("GMP list") { Scraper.gmpList() } ?: emptyList()
        gmp.take(8).forEach { log("  ${it.name} | ${it.type} | gmp=${it.gmp} | ${it.priceLow}-${it.priceHigh} | ${it.openDate}..${it.closeDate} | ${it.statusText} | url=${it.url}") }

        val cal = section("Calendar") { Scraper.calendar() } ?: emptyList()
        cal.take(8).forEach { log("  ${it.name} | ${it.type} | lot=${it.lotSize} | ${it.openDate}..${it.closeDate} | ${it.statusText}") }

        val listed = section("Listed") { Scraper.listed() } ?: emptyList()
        log("  SME rows: ${listed.count { it.type == "SME" }}")
        listed.take(8).forEach { log("  ${it.name} | ${it.type} | ${it.listedDate} | issue=${it.priceHigh} | listed=${it.listingPrice} | gain=${it.listingGainPct} | cmp=${it.cmp}") }

        val target = (gmp + cal).firstOrNull { it.url != null && it.statusText?.contains("Open", true) == true }
            ?: (gmp + cal).firstOrNull { it.url != null }
        if (target != null) detail("Detail (live): ${target.name}", target.id, target.url!!)
        listed.firstOrNull()?.let { detail("Detail (guessed link): ${it.name}", it.id, it.url!!) }

        File("build").mkdirs()
        File("build/probe.txt").writeText(out.toString())
        println(out)
    }

    private fun <T : List<*>> section(name: String, block: () -> T): T? = try {
        val r = block()
        log("== $name: ${r.size} rows")
        r
    } catch (e: Exception) {
        log("== $name FAILED: $e")
        null
    }

    private fun detail(title: String, id: String, url: String) {
        try {
            val d = Scraper.detail(id, url)
            log("== $title")
            log("  url=$url")
            log("  dates open=${d.openDate} close=${d.closeDate} allot=${d.allotmentDate} refund=${d.refundDate} demat=${d.dematDate} listing=${d.listingDate}")
            log("  lot=${d.lotSize} price=${d.priceText} size=${d.issueSize} registrar=${d.registrar}")
            log("  subscription=${d.subscription.size} rows, total=${d.totalSubscription}")
            d.subscription.take(6).forEach { log("    ${it.category}: ${it.times}") }
            log("  gmpHistory=${d.gmpHistory.size} ${d.gmpHistory.take(3)}")
            log("  kpis=${d.kpis}")
            log("  facts=${d.facts}")
            log("  tables=${d.tables.map { "${it.title} (${it.rows.size})" }}")
            log("  about=${d.about?.take(120)}")
        } catch (e: Exception) {
            log("== $title FAILED: $e ($url)")
        }
    }
}
