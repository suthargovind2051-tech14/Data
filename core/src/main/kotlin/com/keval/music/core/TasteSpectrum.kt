package com.keval.music.core

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Vibe Music's taste algorithm: Taste Spectrum.
 *
 * It borrows the method of MUSIC (MUltiple SIgnal Classification), which finds the directions of
 * several radio signals arriving at an antenna array at once by splitting what the antennas hear
 * into a "signal" subspace and a "noise" subspace. Here the antennas are the traits of songs, the
 * snapshots are the songs you listened to, and the signals are your tastes:
 *
 * 1. Each song becomes a fingerprint: a vector of [DIM] numbers made from what kind of song it is
 *    (singers, language, mood, version, length: [SongFeatures]), each trait spread over two slots.
 * 2. Your listening becomes the snapshot matrix A: one row per song you heard, scaled by how you
 *    heard it ([TasteSignals]: finished, replayed, searched for, liked, added to a playlist) and
 *    by how long ago (half as much every [HALF_LIFE_DAYS] days).
 * 3. As in the MUSIC tutorial: A = QR by modified Gram-Schmidt, then the one-sided Jacobi SVD of R
 *    gives the singular values (how strong each taste is) and the right singular vectors (which
 *    traits go together in it).
 * 4. The number of tastes is not known in advance: the strongest directions that together hold
 *    [ENERGY] of the listening are your tastes (at most [MAX_DIRECTIONS]); the rest is noise.
 * 5. Every new song is scored by how much of its fingerprint lies in your taste subspace
 *    ([Model.fit], 0..1), which is the MUSIC pseudo-spectrum 1 / (energy in the noise subspace)
 *    brought to a 0..1 scale ([Model.spectrum] is the raw one). Unlike scoring each trait on its
 *    own, this sees combinations: someone who loves romantic Arijit Singh and gym rap isn't sold
 *    romantic rap.
 * 6. Songs you skipped make a second, "avoid" subspace the same way; a song that sits in it and
 *    not in your tastes sinks.
 * 7. Suggestions are dealt across your tastes in proportion to their strength (MUSIC finds several
 *    sources at once; so do we), with a few near-taste discoveries mixed in.
 */
object TasteSpectrum {
    /** Length of a song's fingerprint. */
    const val DIM = 64
    /** Share of the listening energy that counts as taste (the rest is noise). */
    const val ENERGY = 0.80
    const val MAX_DIRECTIONS = 6
    /** Fewer songs than this: not enough to tell tastes from noise (the old ranking is used). */
    const val MIN_SNAPSHOTS = 6
    const val HALF_LIFE_DAYS = 30.0
    private const val MAX_SNAPSHOTS = 400
    private const val SWEEPS = 12
    private const val DAY = 86_400_000L
    /** How much each kind of trait counts in a fingerprint. */
    private val TRAIT_WEIGHT = mapOf("artist" to 1.0, "mood" to 0.9, "lang" to 0.8, "ver" to 0.6, "src" to 0.4, "len" to 0.3)

    // ---- Fingerprints -------------------------------------------------------------------------

    fun embed(t: Track): DoubleArray = embedTraits(SongFeatures.of(t))

    /** A unit vector for [traits]: each trait adds its weight to two slots, with a sign, by hashing. */
    fun embedTraits(traits: Collection<String>): DoubleArray {
        val v = DoubleArray(DIM)
        for (f in traits) {
            val w = (TRAIT_WEIGHT[f.substringBefore(':')] ?: 0.5) / sqrt(2.0)
            val h1 = fnv(f)
            val h2 = fnv("$f#2")
            v[(h1 ushr 1).toInt() % DIM] += if (h1 and 1L == 0L) w else -w
            v[(h2 ushr 1).toInt() % DIM] += if (h2 and 1L == 0L) w else -w
        }
        return v.also { normalize(it) }
    }

    /** FNV-1a, 32 bits (the same on every phone and in tests). */
    private fun fnv(s: String): Long {
        var h = 0x811C9DC5L
        for (b in s.toByteArray(Charsets.UTF_8)) {
            h = h xor (b.toLong() and 0xFF)
            h = (h * 0x01000193L) and 0xFFFFFFFFL
        }
        return h
    }

    // ---- The model ----------------------------------------------------------------------------

    /** One of your tastes: its axis in fingerprint space, how strong it is, and what it's made of. */
    class Direction(val axis: DoubleArray, val strength: Double, val share: Double, val traits: List<String>) {
        /** "Arijit Singh · Romantic". */
        val label: String get() = traits.take(2).joinToString(" · ").ifBlank { "Your mix" }
    }

    class Model(
        val directions: List<Direction>,
        /** The skip side: what you turn down. */
        private val avoid: List<DoubleArray>,
        val snapshots: Int,
    ) {
        /** How much of [t] lies in your tastes, 0..1 (the MUSIC pseudo-spectrum on a 0..1 scale). */
        fun fit(t: Track): Double = fit(embed(t))

        fun fit(f: DoubleArray): Double {
            val n2 = dot(f, f).takeIf { it > 1e-12 } ?: return 0.0
            return (directions.sumOf { dot(it.axis, f).pow(2) } / n2).coerceIn(0.0, 1.0)
        }

        /** MUSIC's pseudo-spectrum: 1 / (share of the song in the noise subspace). Peaks on your taste. */
        fun spectrum(t: Track): Double = 1.0 / (1.0 - fit(t) + 0.02)

        /** How much of [t] lies in what you skip, 0..1. */
        fun avoidance(t: Track): Double {
            if (avoid.isEmpty()) return 0.0
            val f = embed(t)
            val n2 = dot(f, f).takeIf { it > 1e-12 } ?: return 0.0
            return (avoid.sumOf { dot(it, f).pow(2) } / n2).coerceIn(0.0, 1.0)
        }

        /** Which taste [t] belongs to (its index in [directions]), or -1 when it's in none of them. */
        fun directionOf(t: Track): Int = directionOf(embed(t))

        fun directionOf(f: DoubleArray): Int {
            var best = -1
            var top = 0.12
            directions.forEachIndexed { i, d -> val p = dot(d.axis, f).pow(2); if (p > top) { top = p; best = i } }
            return best
        }

        /** One number for ranking: fits your tastes, and not what you skip. */
        fun score(t: Track): Double {
            val f = fit(t)
            return f - 0.6 * avoidance(t) * (1 - f)
        }
    }

    /**
     * Your tastes from what you listened to ([events]), what you did with songs ([actions]) and
     * songs you liked elsewhere ([elsewhere], newest first). Null until there's enough to go on.
     */
    fun build(
        events: List<PlayEvent>,
        now: Long,
        actions: List<TasteAction> = emptyList(),
        elsewhere: List<Track> = emptyList(),
    ): Model? {
        val liked = ArrayList<Pair<Track, Double>>()
        val skipped = ArrayList<Pair<Track, Double>>()
        for ((e, g) in TasteSignals.graded(events).takeLast(MAX_SNAPSHOTS)) {
            val w = g * recency(e.at, now)
            if (g > 0) liked += e.track to w else if (g < 0) skipped += e.track to -w
        }
        actions.forEach { a -> TasteSignals.actionWeight(a.kind).takeIf { it > 0 }?.let { liked += a.track to it * recency(a.at, now) } }
        elsewhere.take(50).forEachIndexed { i, t -> liked += t to 0.5 * 0.98.pow(i) }
        if (liked.size < MIN_SNAPSHOTS) return null

        val rows = liked.map { (t, w) -> embed(t).also { scale(it, sqrt(w)) } }
        val (sigma, axes) = svd(rows)
        val total = sigma.sumOf { it * it }.takeIf { it > 1e-12 } ?: return null
        val count = directionCount(sigma, total)
        // Point each axis towards the songs (an SVD axis has no sign of its own).
        val axesOut = (0 until count).map { k ->
            val a = axes[k]
            if (rows.sumOf { dot(it, a) } < 0) a.indices.forEach { a[it] = -a[it] }
            a
        }
        val traits = liked.flatMap { SongFeatures.of(it.first) }.toSet()
        val directions = axesOut.mapIndexed { k, a -> Direction(a, sigma[k], sigma[k] * sigma[k] / total, describe(a, traits)) }

        // The skip side: the strongest one or two directions of what you skip (when there's enough).
        val avoid = if (skipped.size >= MIN_SNAPSHOTS) {
            val sRows = skipped.map { (t, w) -> embed(t).also { scale(it, sqrt(w)) } }
            val (ss, sa) = svd(sRows)
            val st = ss.sumOf { it * it }
            (0 until minOf(2, directionCount(ss, st))).map { sa[it] }
        } else emptyList()
        return Model(directions, avoid, rows.size)
    }

    /** The fewest strongest directions holding [ENERGY] of the listening, each at least 4% of it. */
    fun directionCount(sigma: DoubleArray, total: Double): Int {
        var sum = 0.0
        var k = 0
        while (k < sigma.size && k < MAX_DIRECTIONS) {
            val e = sigma[k] * sigma[k]
            if (k > 0 && e < 0.04 * total) break
            sum += e
            k++
            if (sum >= ENERGY * total) break
        }
        return k.coerceAtLeast(1)
    }

    /** What a taste is made of: the traits of your songs that point most along [axis]. */
    private fun describe(axis: DoubleArray, traits: Set<String>): List<String> {
        val ranked = traits.filter { !it.startsWith("len:") }
            .map { it to dot(axis, embedTraits(listOf(it))) }
            .filter { it.second > 0.18 }
            .sortedByDescending { it.second }
        // A singer first when there is one, then a mood or language.
        val artist = ranked.firstOrNull { it.first.startsWith("artist:") }?.first
        val other = ranked.firstOrNull { !it.first.startsWith("artist:") }?.first
        return listOfNotNull(artist, other).ifEmpty { ranked.take(2).map { it.first } }.map(::traitName)
    }

    /** artist:arijit singh to "Arijit Singh", mood:romantic to "Romantic". */
    fun traitName(trait: String): String {
        val kind = trait.substringBefore(':')
        val value = trait.substringAfter(':')
        return when (kind) {
            "artist" -> value.split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
            "ver" -> when (value) { "slowed" -> "Slowed and lo-fi"; "unplugged" -> "Unplugged"; "remix" -> "Remixes"; "live" -> "Live"; else -> value }
            "src" -> "Independent artists"
            else -> value.replaceFirstChar { it.uppercase() }
        }
    }

    // ---- Ranking with it ------------------------------------------------------------------------

    /**
     * Puts [candidates] (already scored the usual way) in order: each gets its taste fit added,
     * what you skip sinks, and the list takes turns across your tastes by their strength, with a
     * near-taste discovery every [exploreEvery] songs. Without a [model] it keeps the usual order.
     */
    fun arrange(candidates: List<Recommendation>, model: Model?, limit: Int, perArtist: Int = 2, exploreEvery: Int = 7): List<Recommendation> {
        val distinct = candidates.distinctBy { TrackText.songKey(it.track.title).ifBlank { it.track.videoId } }
        if (model == null || model.directions.isEmpty()) return capPerArtist(distinct, perArtist).take(limit)
        val maxBase = distinct.maxOfOrNull { it.score }?.takeIf { it > 0 } ?: 1.0

        class Scored(val r: Recommendation, val total: Double, val fit: Double, val dir: Int, val artist: String)
        val scored = distinct.map { r ->
            val f = embed(r.track)
            val fit = model.fit(f)
            val avoid = model.avoidance(r.track)
            val total = 0.65 * (r.score / maxBase) + 0.35 * fit - 0.35 * avoid * (1 - fit)
            val dir = model.directionOf(f)
            val reason = if (r.reason == GENERIC && dir >= 0) "Fits your ${model.directions[dir].label} taste" else r.reason
            Scored(Recommendation(r.track, total, reason), total, fit, dir, Habits.primaryArtist(r.track.artist)?.lowercase().orEmpty())
        }.sortedByDescending { it.total }.toMutableList()

        val shares = model.directions.map { it.share.coerceAtLeast(0.08) }
        val served = IntArray(shares.size)
        val perArtistCount = HashMap<String, Int>()
        val out = ArrayList<Recommendation>()
        fun ok(s: Scored) = s.artist.isEmpty() || (perArtistCount[s.artist] ?: 0) < perArtist
        fun take(s: Scored, reason: String? = null) {
            scored.remove(s)
            if (s.artist.isNotEmpty()) perArtistCount[s.artist] = (perArtistCount[s.artist] ?: 0) + 1
            if (s.dir >= 0) served[s.dir]++
            out += if (reason != null) s.r.copy(reason = reason) else s.r
        }
        while (out.size < limit && scored.isNotEmpty()) {
            // A discovery: close to your taste but not in it, and liked by the usual signals.
            if (out.size % exploreEvery == exploreEvery - 1) {
                val near = scored.firstOrNull { ok(it) && it.fit in 0.25..0.6 && it.r.score > 0 }
                if (near != null) { take(near, if (near.r.reason.startsWith("Fits your")) "Something a little new for you" else null); continue }
            }
            // The best song wins, unless one of your tastes is owed a whole place by its share
            // (and has a song good enough); with a single taste there are no turns.
            val best = scored.firstOrNull { ok(it) } ?: break
            val owed = if (shares.size < 2) -1 else shares.indices
                .filter { shares[it] * (out.size + 1) - served[it] >= 1.0 }
                .maxByOrNull { shares[it] * (out.size + 1) - served[it] } ?: -1
            val turnPick = if (owed >= 0 && best.dir != owed) scored.firstOrNull { ok(it) && it.dir == owed && it.total >= 0.45 * best.total } else null
            take(turnPick ?: best)
        }
        return out
    }

    /** The reason [Recommender] gives when nothing more specific applies. */
    const val GENERIC = "Picked for your taste"

    private fun capPerArtist(list: List<Recommendation>, cap: Int): List<Recommendation> {
        val count = HashMap<String, Int>()
        return list.filter { r ->
            val a = Habits.primaryArtist(r.track.artist)?.lowercase() ?: return@filter true
            val n = (count[a] ?: 0) + 1
            count[a] = n
            n <= cap
        }
    }

    // ---- The linear algebra (as in the MUSIC tutorial: QR, then a one-sided Jacobi SVD) --------

    /**
     * Singular values (largest first) and right singular vectors of the matrix whose rows are
     * [rows] (each [DIM] long): A = QR by modified Gram-Schmidt, then the one-sided Jacobi SVD of
     * the small R. The right singular vectors of R are those of A.
     */
    fun svd(rows: List<DoubleArray>): Pair<DoubleArray, List<DoubleArray>> {
        val r = qrR(rows)
        return jacobi(r)
    }

    /** R of A = QR (modified Gram-Schmidt on A's columns); [DIM] by [DIM], upper triangular. */
    fun qrR(rows: List<DoubleArray>): Array<DoubleArray> {
        val m = rows.size
        val q = Array(DIM) { j -> DoubleArray(m) { i -> rows[i][j] } }
        val r = Array(DIM) { DoubleArray(DIM) }
        for (k in 0 until DIM) {
            val nk = sqrt(dot(q[k], q[k]))
            r[k][k] = nk
            if (nk > 1e-12) { for (i in 0 until m) q[k][i] /= nk } else q[k].fill(0.0)
            for (j in k + 1 until DIM) {
                val rkj = dot(q[k], q[j])
                r[k][j] = rkj
                if (rkj != 0.0) for (i in 0 until m) q[j][i] -= rkj * q[k][i]
            }
        }
        return r
    }

    /** One-sided Jacobi SVD of [r]: rotate pairs of columns until they're all at right angles. */
    fun jacobi(r: Array<DoubleArray>): Pair<DoubleArray, List<DoubleArray>> {
        val n = r.size
        val w = Array(n) { j -> DoubleArray(n) { i -> r[i][j] } } // columns of R
        val v = Array(n) { j -> DoubleArray(n).also { it[j] = 1.0 } } // columns of V
        for (sweep in 0 until SWEEPS) {
            var off = 0.0
            for (p in 0 until n - 1) for (q in p + 1 until n) {
                val alpha = dot(w[p], w[p])
                val beta = dot(w[q], w[q])
                val gamma = dot(w[p], w[q])
                if (alpha < 1e-20 || beta < 1e-20) continue
                val cosine = abs(gamma) / sqrt(alpha * beta)
                if (cosine < 1e-12) continue
                off = maxOf(off, cosine)
                val zeta = (beta - alpha) / (2 * gamma)
                val t = (if (zeta >= 0) 1.0 else -1.0) / (abs(zeta) + sqrt(1 + zeta * zeta))
                val c = 1 / sqrt(1 + t * t)
                val s = c * t
                rotate(w[p], w[q], c, s)
                rotate(v[p], v[q], c, s)
            }
            if (off < 1e-10) break
        }
        val sigma = DoubleArray(n) { sqrt(dot(w[it], w[it])) }
        val order = sigma.indices.sortedByDescending { sigma[it] }
        return DoubleArray(n) { sigma[order[it]] } to order.map { v[it] }
    }

    private fun rotate(a: DoubleArray, b: DoubleArray, c: Double, s: Double) {
        for (i in a.indices) {
            val x = a[i]
            val y = b[i]
            a[i] = c * x - s * y
            b[i] = s * x + c * y
        }
    }

    private fun recency(at: Long, now: Long): Double = 0.5.pow((now - at).coerceAtLeast(0) / DAY.toDouble() / HALF_LIFE_DAYS)

    fun dot(a: DoubleArray, b: DoubleArray): Double {
        var s = 0.0
        for (i in a.indices) s += a[i] * b[i]
        return s
    }

    private fun scale(a: DoubleArray, k: Double) { for (i in a.indices) a[i] *= k }

    private fun normalize(a: DoubleArray) {
        val n = sqrt(dot(a, a))
        if (n > 1e-12) scale(a, 1 / n)
    }
}
