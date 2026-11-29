package com.ipopulse.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.jsoup.Connection
import org.jsoup.Jsoup
import org.jsoup.nodes.Document

/** Outcome of one automatic lookup. */
sealed interface CheckOutcome {
    data class Allotted(val shares: Int?) : CheckOutcome
    data object NotAllotted : CheckOutcome
    /** The registrar has the company but no application for this PAN (or results not published yet). */
    data object NoRecord : CheckOutcome
    /** The registrar doesn't list this IPO yet: results aren't out. */
    data object NotPublished : CheckOutcome
    data class Failed(val reason: String) : CheckOutcome
}

/**
 * Registrars whose public allotment pages have no captcha. Each lookup is the same request
 * the registrar's own page sends when you search by PAN.
 */
interface Checker {
    fun check(ipoName: String, pan: String): CheckOutcome
}

private const val UA =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

/** Picks the registrar's company entry that matches the IPO name. */
internal fun <T> matchCompany(ipoName: String, options: List<Pair<String, T>>): T? {
    val want = TextParse.key(ipoName)
    if (want.isBlank()) return null
    options.firstOrNull { TextParse.key(it.first) == want }?.let { return it.second }
    options.firstOrNull { val k = TextParse.key(it.first); k.isNotBlank() && (k.startsWith(want) || want.startsWith(k)) }?.let { return it.second }
    // Same first two words is a strong enough match for registrar spellings like "B. D. Industries".
    val words = ipoName.lowercase().split(Regex("[^a-z0-9]+")).filter { it.length > 1 }.take(2).joinToString("")
    if (words.length >= 6) options.firstOrNull { TextParse.key(it.first).startsWith(words) }?.let { return it.second }
    return null
}

/** Reads a result page/JSON into an outcome without guessing: unknown shapes become Failed. */
internal fun readResult(text: String): CheckOutcome {
    val t = text.lowercase().replace(Regex("\\s+"), " ")
    if (Regex("""no (allotment )?record|record not found|no data found|not found any|could not find any application""").containsMatchIn(t)) return CheckOutcome.NoRecord
    if (Regex("""not allot+ed|non[- ]allot+ed|allot+ed\s*(shares|securities|qty|quantity)?\s*[:\-]?\s*0\b""").containsMatchIn(t)) return CheckOutcome.NotAllotted
    Regex("""(shares|securities|qty|quantity)\s*allot+ed\s*[:\-]?\s*([1-9][\d,]*)""").find(t)?.let {
        return CheckOutcome.Allotted(it.groupValues[2].replace(",", "").toIntOrNull())
    }
    Regex("""allot+ed\s*(shares|securities|qty|quantity)?\s*[:\-]?\s*([1-9][\d,]*)""").find(t)?.let {
        return CheckOutcome.Allotted(it.groupValues[2].replace(",", "").toIntOrNull())
    }
    return CheckOutcome.Failed("Unrecognised response")
}

/** Reads an allotment results table (header with "allot") from a registrar page. */
internal fun readTable(doc: Document): CheckOutcome? {
    for (table in doc.select("table")) {
        val rows = table.select("tr")
        if (rows.size < 2) continue
        val head = rows.first()!!.children().map { it.text().lowercase() }
        val ai = head.indexOfFirst { it.contains("allot") }
        if (ai < 0) continue
        val vals = rows.drop(1).mapNotNull { r -> r.children().getOrNull(ai)?.text()?.replace(",", "")?.trim()?.toIntOrNull() }
        if (vals.isEmpty()) continue
        val total = vals.sum()
        return if (total > 0) CheckOutcome.Allotted(total) else CheckOutcome.NotAllotted
    }
    // Label/value layout: "Shares Allotted | 55"
    for (row in doc.select("tr")) {
        val cells = row.children()
        if (cells.size == 2 && cells[0].text().contains("allot", true)) {
            val n = cells[1].text().replace(",", "").trim().toIntOrNull() ?: continue
            return if (n > 0) CheckOutcome.Allotted(n) else CheckOutcome.NotAllotted
        }
    }
    return null
}

object SkylineChecker : Checker {
    private const val PAGE = "https://www.skylinerta.com/ipo.php"
    private const val POST = "https://www.skylinerta.com/display_application.php"

    override fun check(ipoName: String, pan: String): CheckOutcome {
        val s = Jsoup.newSession().userAgent(UA).timeout(25_000).referrer(PAGE)
        val page = s.newRequest().url(PAGE).get()
        val options = page.select("select[name=company] option").filter { it.attr("value").isNotBlank() }
            .map { it.text().trim() to it.attr("value") }
        val id = matchCompany(ipoName, options) ?: return CheckOutcome.NotPublished
        val step = s.newRequest().url(POST).data("company", id).method(Connection.Method.POST).execute().parse()
        val token = step.selectFirst("input[name=csrf_token]")?.attr("value")
            ?: page.selectFirst("input[name=csrf_token]")?.attr("value")
            ?: return CheckOutcome.Failed("No form token")
        val res = s.newRequest().url(POST)
            .data("client_id", "").data("application_no", "").data("pan", pan)
            .data("csrf_token", token).data("company", id).data("action", "search")
            .method(Connection.Method.POST).execute().parse()
        return readTable(res) ?: readResult(res.body().text())
    }
}

object MaashitlaChecker : Checker {
    private const val DIRECTORY = "https://api.maashitla.com/api/company-directory"
    private const val CHECK = "https://pnjbvxj6md.execute-api.ap-south-1.amazonaws.com/prod/check/"

    private fun get(url: String): String = Jsoup.connect(url).userAgent(UA).ignoreContentType(true)
        .referrer("https://maashitla.com/allotment-status/public-issues")
        .header("Accept", "application/json").timeout(25_000).execute().body()

    override fun check(ipoName: String, pan: String): CheckOutcome {
        val dir = Json.parseToJsonElement(get(DIRECTORY)).jsonObject["companies"]?.jsonArray ?: JsonArray(emptyList())
        val options = dir.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val name = (o["company_name"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
            val slug = (o["company_slug"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
            name to slug
        }
        val slug = matchCompany(ipoName, options) ?: return CheckOutcome.NotPublished
        val body = get("$CHECK$slug?pan=$pan").trim()
        if (body.isBlank() || body == "{}" || body == "[]" || body == "null") return CheckOutcome.NoRecord
        return readJson(body)
    }

    /** Looks for an allotted-shares number anywhere in the JSON. */
    private fun readJson(body: String): CheckOutcome {
        val pairs = mutableListOf<Pair<String, String>>()
        fun walk(e: JsonElement, key: String) {
            when (e) {
                is JsonObject -> e.forEach { (k, v) -> walk(v, k) }
                is JsonArray -> e.forEach { walk(it, key) }
                is JsonPrimitive -> pairs += key to e.content
                else -> {}
            }
        }
        runCatching { walk(Json.parseToJsonElement(body), "") }
        if (pairs.isEmpty()) return CheckOutcome.NoRecord
        val nums = pairs.filter { it.first.contains("allot", true) && !it.first.contains("date", true) }
            .mapNotNull { it.second.replace(",", "").trim().toDoubleOrNull()?.toInt() }
        if (nums.isNotEmpty()) return if (nums.sum() > 0) CheckOutcome.Allotted(nums.sum()) else CheckOutcome.NotAllotted
        return readResult(body)
    }
}

/** Runs automatic checks for every saved PAN on IPOs whose allotment is out. */
object AutoAllotment {
    val running = MutableStateFlow<Set<String>>(emptySet())

    fun checkerFor(r: Registrar?): Checker? = when (r?.key) {
        "skyline" -> SkylineChecker
        "maashitla" -> MaashitlaChecker
        else -> null
    }

    fun isAutomatic(v: IpoView): Boolean = checkerFor(v.registrar) != null

    /** IPOs where a check makes sense now: allotment day has come, listing not long past. */
    fun due(views: List<IpoView>): List<IpoView> {
        val t = today()
        return views.filter { v ->
            val a = v.allotment ?: return@filter false
            !a.isAfter(t) && (v.phase == Phase.CLOSED || (v.listing?.let { !it.isBefore(t.minusDays(3)) } ?: false))
        }
    }

    /**
     * Checks every saved PAN that has no final result yet. Returns, per IPO, the PANs that got a
     * final result in this run, so the caller can notify.
     */
    suspend fun run(onlyIpo: String? = null): Map<IpoView, List<Pair<PanCard, String>>> = withContext(Dispatchers.IO) {
        val pans = PanStore.pans.value
        if (pans.isEmpty()) return@withContext emptyMap()
        val found = mutableMapOf<IpoView, List<Pair<PanCard, String>>>()
        for (v in due(Repo.currentViews()).filter { onlyIpo == null || it.id == onlyIpo }) {
            val checker = checkerFor(v.registrar) ?: continue
            running.update { it + v.id }
            try {
                val fresh = mutableListOf<Pair<PanCard, String>>()
                for (p in pans) {
                    val prev = Repo.result(v.id, p.id)
                    if (prev != null && AllotStatus.base(prev) != AllotStatus.NO_RECORD) continue
                    val outcome = runCatching { checker.check(v.name, p.pan) }.getOrElse { CheckOutcome.Failed(it.message ?: "error") }
                    val status = when (outcome) {
                        is CheckOutcome.Allotted -> AllotStatus.allotted(outcome.shares)
                        CheckOutcome.NotAllotted -> AllotStatus.NOT_ALLOTTED
                        CheckOutcome.NoRecord -> AllotStatus.NO_RECORD
                        CheckOutcome.NotPublished, is CheckOutcome.Failed -> null
                    } ?: continue
                    if (status != prev) {
                        Repo.setResult(v.id, p.id, status, auto = true)
                        if (AllotStatus.base(status) != AllotStatus.NO_RECORD) fresh += p to status
                    }
                }
                if (fresh.isNotEmpty()) found[v] = fresh
            } finally {
                running.update { it - v.id }
            }
        }
        found
    }

    /** Called after each background refresh: check, then notify about new results. */
    suspend fun runAndNotify(ctx: Context) {
        val found = run()
        found.forEach { (v, list) -> com.ipopulse.app.work.Alerts.allotmentResult(ctx, v, list) }
    }
}
