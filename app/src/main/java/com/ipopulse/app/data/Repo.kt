package com.ipopulse.app.data

import android.content.Context
import android.content.SharedPreferences
import com.ipopulse.app.work.Alerts
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException

/** Single source of truth: cached on disk, refreshed from the web, observed by the UI. */
object Repo {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private lateinit var app: Context
    private lateinit var dir: File
    private lateinit var prefs: SharedPreferences
    private val loaded = CompletableDeferred<Unit>()
    private val ioLock = Mutex()
    private val refreshLock = Mutex()

    private val _ipos = MutableStateFlow<Map<String, Ipo>>(emptyMap())
    private val _details = MutableStateFlow<Map<String, IpoDetail>>(emptyMap())

    val refreshing = MutableStateFlow(false)
    val lastUpdated = MutableStateFlow(0L)
    val lastError = MutableStateFlow<String?>(null)
    val applied = MutableStateFlow<Set<String>>(emptySet())
    val results = MutableStateFlow<Map<String, String>>(emptyMap())
    val detailLoading = MutableStateFlow<Set<String>>(emptySet())

    val views: StateFlow<List<IpoView>> = combine(_ipos, _details) { i, d ->
        i.values.map { IpoView(it, d[it.id]) }
    }.flowOn(Dispatchers.Default).stateIn(scope, SharingStarted.Eagerly, emptyList())

    @Synchronized
    fun init(ctx: Context) {
        if (::app.isInitialized) return
        app = ctx.applicationContext
        dir = File(app.filesDir, "cache").apply { mkdirs() }
        prefs = app.getSharedPreferences("ipo_state", Context.MODE_PRIVATE)
        lastUpdated.value = prefs.getLong("last", 0L)
        applied.value = prefs.getStringSet("applied", emptySet())?.toSet() ?: emptySet()
        results.value = runCatching {
            json.decodeFromString<Map<String, String>>(prefs.getString("results", "{}") ?: "{}")
        }.getOrDefault(emptyMap())
        scope.launch(Dispatchers.IO) {
            runCatching {
                val f = File(dir, "ipos.json")
                if (f.exists()) _ipos.value = json.decodeFromString<List<Ipo>>(f.readText()).associateBy { it.id }
            }
            runCatching {
                val f = File(dir, "details.json")
                if (f.exists()) _details.value = json.decodeFromString<List<IpoDetail>>(f.readText()).associateBy { it.id }
            }
            loaded.complete(Unit)
        }
    }

    fun currentViews(): List<IpoView> {
        val d = _details.value
        return _ipos.value.values.map { IpoView(it, d[it.id]) }
    }

    // ---------- refresh ----------

    suspend fun refreshIfStale(maxAgeMs: Long) {
        if (!::app.isInitialized) return
        if (System.currentTimeMillis() - lastUpdated.value > maxAgeMs) refresh()
    }

    suspend fun refresh(force: Boolean = false): Result<Int> {
        if (!::app.isInitialized) return Result.failure(IllegalStateException("Not initialised"))
        loaded.await()
        if (!refreshLock.tryLock()) return Result.success(0)
        refreshing.value = true
        return try {
            withContext(Dispatchers.IO) {
                val now0 = System.currentTimeMillis()
                val errors = mutableListOf<String>()
                val (g, c, l) = coroutineScope {
                    val a = async { runCatching { Scraper.gmpList() } }
                    val b = async { runCatching { Scraper.calendar() } }
                    val d = async {
                        // The listed-IPO page changes slowly; read it at most every 3 hours.
                        if (force || now0 - prefs.getLong("listed_at", 0L) > 3 * HOUR) runCatching { Scraper.listed() }
                        else Result.success(emptyList())
                    }
                    Triple(a.await(), b.await(), d.await())
                }
                if (l.isSuccess && l.getOrDefault(emptyList()).isNotEmpty()) prefs.edit().putLong("listed_at", now0).apply()
                g.exceptionOrNull()?.let { errors += "GMP page: ${it.message ?: it.javaClass.simpleName}" }
                c.exceptionOrNull()?.let { errors += "IPO calendar: ${it.message ?: it.javaClass.simpleName}" }
                // Listed first so the live GMP/calendar rows win when both have an IPO.
                val fresh = l.getOrDefault(emptyList()) + g.getOrDefault(emptyList()) + c.getOrDefault(emptyList())
                if (fresh.isEmpty()) {
                    throw IOException(errors.joinToString("; ").ifBlank { "No IPO data found on the source pages" })
                }
                merge(fresh)
                save() // show the fresh list right away, even before the detail pages arrive

                val now = System.currentTimeMillis()
                val targets = currentViews().filter { needsDetail(it, now, force) }.take(40)
                val sem = Semaphore(5)
                val got = coroutineScope {
                    targets.map { v ->
                        async {
                            sem.withPermit {
                                val url = v.ipo.url ?: return@withPermit null
                                runCatching { Scraper.detail(v.id, url) }
                                    .onFailure { failedAt[v.id] = System.currentTimeMillis() }
                                    .getOrNull()
                            }
                        }
                    }.awaitAll()
                }.filterNotNull()
                if (got.isNotEmpty()) _details.update { m -> m + got.associateBy { it.id } }

                save()
                lastUpdated.value = now
                prefs.edit().putLong("last", now).apply()
                // One source failing is fine as long as we got data from the other.
                lastError.value = null
                runCatching { AutoAllotment.runAndNotify(app) }
                runCatching { Alerts.evaluate(app) }
                Result.success(fresh.size)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            lastError.value = e.message ?: e.javaClass.simpleName
            Result.failure(e)
        } finally {
            refreshing.value = false
            refreshLock.unlock()
        }
    }

    suspend fun refreshDetail(id: String, maxAgeMs: Long = 5 * MIN) {
        if (!::app.isInitialized) return
        loaded.await()
        val ipo = _ipos.value[id] ?: return
        val url = ipo.url ?: return
        val existing = _details.value[id]
        if (existing != null && System.currentTimeMillis() - existing.fetchedAt < maxAgeMs) return
        if (id in detailLoading.value) return
        detailLoading.update { it + id }
        try {
            val d = withContext(Dispatchers.IO) { runCatching { Scraper.detail(id, url) }.getOrNull() }
            if (d != null) {
                _details.update { it + (id to d) }
                save()
            }
        } finally {
            detailLoading.update { it - id }
        }
    }

    private val failedAt = java.util.concurrent.ConcurrentHashMap<String, Long>()

    private fun needsDetail(v: IpoView, now: Long, force: Boolean): Boolean {
        if (v.ipo.url == null) return false
        val failed = failedAt[v.id]
        if (failed != null && now - failed < 12 * HOUR) return false
        val age = now - (v.detail?.fetchedAt ?: 0L)
        val t = today()
        val maxAge = when (v.phase) {
            Phase.OPEN -> 10 * MIN
            Phase.UPCOMING -> 3 * HOUR
            Phase.CLOSED -> 30 * MIN
            Phase.LISTED -> {
                val l = v.listing
                when {
                    l != null && !l.isBefore(t.minusDays(3)) -> 6 * HOUR
                    v.detail == null && l != null && l.isAfter(t.minusDays(30)) -> 0L
                    else -> Long.MAX_VALUE
                }
            }
        }
        if (maxAge == Long.MAX_VALUE) return false
        return if (force) age > 2 * MIN else age > maxAge
    }

    private fun merge(fresh: List<Ipo>) {
        _ipos.update { cur ->
            val m = cur.toMutableMap()
            fresh.forEach { n ->
                val o = m[n.id]
                m[n.id] = if (o == null) n else mergeIpo(o, n)
            }
            m
        }
    }

    private fun mergeIpo(o: Ipo, n: Ipo): Ipo = n.copy(
        name = if (n.name.length >= o.name.length) n.name else o.name,
        // Rows from the listed-IPO page only carry a guessed link; never replace a real one.
        url = if (o.url != null && n.listingPrice != null && n.openDate == null && n.gmp == null) o.url else (n.url ?: o.url),
        type = if (n.exchange != null || o.exchange == null) n.type else o.type,
        exchange = n.exchange ?: o.exchange,
        gmp = n.gmp ?: o.gmp,
        gmpText = n.gmpText ?: o.gmpText,
        gmpTrend = n.gmpTrend ?: o.gmpTrend,
        priceLow = n.priceLow ?: o.priceLow,
        priceHigh = n.priceHigh ?: o.priceHigh,
        priceText = if (n.priceLow != null) n.priceText else (o.priceText ?: n.priceText),
        openDate = n.openDate ?: o.openDate,
        closeDate = n.closeDate ?: o.closeDate,
        statusText = n.statusText ?: o.statusText,
        lotSize = n.lotSize ?: o.lotSize,
        subscriptionText = n.subscriptionText?.takeIf { s -> s.any { it.isDigit() } } ?: o.subscriptionText,
        gmpUpdated = n.gmpUpdated ?: o.gmpUpdated,
        listedDate = n.listedDate ?: o.listedDate,
        listingPrice = n.listingPrice ?: o.listingPrice,
        listingGainPct = n.listingGainPct ?: o.listingGainPct,
        cmp = n.cmp ?: o.cmp,
        returnPct = n.returnPct ?: o.returnPct,
        firstSeen = if (o.firstSeen > 0) minOf(o.firstSeen, n.firstSeen) else n.firstSeen,
        lastSeen = maxOf(o.lastSeen, n.lastSeen),
    )

    private suspend fun save() = ioLock.withLock {
        withContext(Dispatchers.IO) {
            val keepAfter = System.currentTimeMillis() - 400L * 24 * HOUR
            val ipos = _ipos.value.values.filter { it.lastSeen == 0L || it.lastSeen > keepAfter }
            val ids = ipos.map { it.id }.toHashSet()
            val t = today()
            val views = currentViews().associateBy { it.id }
            val details = _details.value.values.filter { it.id in ids }.map { d ->
                val l = views[d.id]?.listing
                // Slim down old listed IPOs to keep the cache small and fast.
                if (l != null && l.isBefore(t.minusDays(45))) d.copy(tables = emptyList(), about = null) else d
            }
            writeAtomic(File(dir, "ipos.json"), json.encodeToString(ipos))
            writeAtomic(File(dir, "details.json"), json.encodeToString(details))
        }
    }

    private fun writeAtomic(f: File, s: String) {
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(s)
        if (!tmp.renameTo(f)) {
            f.delete()
            tmp.renameTo(f)
        }
    }

    // ---------- user state ----------

    fun setApplied(id: String, on: Boolean) {
        applied.update { if (on) it + id else it - id }
        prefs.edit().putStringSet("applied", applied.value).apply()
    }

    fun key(ipoId: String, panId: String) = "$ipoId|$panId"

    fun result(ipoId: String, panId: String): String? = results.value[key(ipoId, panId)]

    fun mergeResults(incoming: Map<String, String>) {
        if (incoming.isEmpty()) return
        results.update { it + incoming }
        prefs.edit().putString("results", json.encodeToString(results.value)).apply()
    }

    fun setResult(ipoId: String, panId: String, status: String?, auto: Boolean = false) {
        results.update { m -> if (status == null) m - key(ipoId, panId) else m + (key(ipoId, panId) to status) }
        prefs.edit().putString("results", json.encodeToString(results.value)).apply()
        val base = AllotStatus.base(status)
        if (base == AllotStatus.ALLOTTED || base == AllotStatus.NOT_ALLOTTED) {
            if (ipoId !in applied.value) setApplied(ipoId, true)
        }
    }
}
