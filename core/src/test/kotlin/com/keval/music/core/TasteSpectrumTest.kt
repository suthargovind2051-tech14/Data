package com.keval.music.core

import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TasteSpectrumTest {
    private val now = 1_800_000_000_000L
    private val hour = 3_600_000L

    private fun song(id: String, title: String, artist: String, secs: Long = 240) = Track(id, title, artist, secs)
    private fun heard(t: Track, ago: Int) = PlayEvent(t, now - ago * hour, t.durationSec.toInt())
    private fun skipped(t: Track, ago: Int) = PlayEvent(t, now - ago * hour, 3, skipped = true)

    // Someone who loves romantic Arijit Singh songs and DIVINE's rap, and skips remixes.
    private val romance = (1..14).map { song("a$it", "Tera Pyaar Ishq $it", "Arijit Singh") }
    private val rap = (1..10).map { song("d$it", "Gully Rap Cypher $it", "DIVINE") }
    private val remixes = (1..8).map { song("r$it", "Party Dance Remix $it", "DJ Chetas") }
    private val events = romance.mapIndexed { i, t -> heard(t, i * 3) } + rap.mapIndexed { i, t -> heard(t, i * 5 + 1) } +
        remixes.mapIndexed { i, t -> skipped(t, i * 4 + 2) }

    @Test fun theSvdIsRight() {
        // Rows of a small made-up listening matrix.
        val rows = (0 until 30).map { i -> DoubleArray(TasteSpectrum.DIM) { j -> kotlin.math.sin(i * 1.3 + j * 0.7) + if (j == i % 5) 2.0 else 0.0 } }
        val (sigma, axes) = TasteSpectrum.svd(rows)
        // Largest first.
        for (k in 1 until sigma.size) assertTrue(sigma[k - 1] >= sigma[k] - 1e-9)
        // The axes are at right angles and of length 1.
        for (a in 0 until 6) for (b in 0 until 6) {
            val d = TasteSpectrum.dot(axes[a], axes[b])
            assertEquals(if (a == b) 1.0 else 0.0, d, 1e-6, "axes $a $b")
        }
        // |A v| is the singular value.
        for (k in 0 until 6) {
            val av = rows.map { TasteSpectrum.dot(it, axes[k]) }
            assertEquals(sigma[k], sqrt(av.sumOf { it * it }), 1e-6, "sigma $k")
        }
    }

    @Test fun findsBothTastes() {
        val model = assertNotNull(TasteSpectrum.build(events, now))
        assertTrue(model.directions.size >= 2, "two tastes at least, got ${model.directions.map { it.label }}")
        val labels = model.directions.joinToString { it.label }
        assertTrue("Arijit Singh" in labels && "Divine" in labels, labels)
    }

    @Test fun newSongsInYourTastesFitAndOthersDont() {
        val model = assertNotNull(TasteSpectrum.build(events, now))
        val newArijit = song("x1", "Ishq Wala Pyaar", "Arijit Singh")
        val newDivine = song("x2", "Mumbai Rap", "DIVINE")
        val bhajan = song("x3", "Shiv Aarti Bhajan", "Anuradha Paudwal", 600)
        assertTrue(model.fit(newArijit) > 0.6, "Arijit ${model.fit(newArijit)}")
        assertTrue(model.fit(newDivine) > 0.6, "DIVINE ${model.fit(newDivine)}")
        assertTrue(model.fit(bhajan) < 0.35, "bhajan ${model.fit(bhajan)}")
        assertTrue(model.spectrum(newArijit) > model.spectrum(bhajan))
        // Each new song is placed in its own taste.
        val a = model.directionOf(newArijit)
        val d = model.directionOf(newDivine)
        assertTrue(a >= 0 && d >= 0 && a != d, "directions $a $d")
    }

    @Test fun whatYouSkipSinks() {
        val model = assertNotNull(TasteSpectrum.build(events, now))
        val remix = song("y1", "Club Dance Remix", "DJ Chetas")
        val ballad = song("y2", "Dil Ishq Romantic", "Shreya Ghoshal")
        assertTrue(model.avoidance(remix) > model.avoidance(ballad))
        assertTrue(model.score(remix) < model.score(ballad))
    }

    @Test fun suggestionsTakeTurnsAcrossTastes() {
        val model = assertNotNull(TasteSpectrum.build(events, now))
        // The usual ranking loves Arijit; the rap songs score lower.
        val arijit = (1..12).map { Recommendation(song("n$it", "Naya Ishq Pyaar $it", if (it % 2 == 0) "Arijit Singh" else "Arijit Singh, Shreya Ghoshal"), 2.0 - it * 0.01, TasteSpectrum.GENERIC) }
        val others = (1..6).map { Recommendation(song("m$it", "New Rap Cypher $it", if (it % 2 == 0) "DIVINE" else "Seedhe Maut"), 0.8 - it * 0.01, TasteSpectrum.GENERIC) }
        val list = TasteSpectrum.arrange(arijit + others, model, limit = 8, perArtist = 8)
        val rapInTop = list.take(6).count { "Rap" in it.track.title }
        assertTrue(rapInTop >= 2, "rap in the first six: $rapInTop (${list.map { it.track.title }})")
        assertTrue(list.any { it.reason.startsWith("Fits your") }, list.map { it.reason }.toString())
    }

    @Test fun notEnoughListeningKeepsTheUsualOrder() {
        assertNull(TasteSpectrum.build(events.take(3), now))
        val base = (1..5).map { Recommendation(song("z$it", "Song $it", "Singer $it"), 5.0 - it, "Picked for your taste") }
        assertEquals(base.map { it.track.videoId }, TasteSpectrum.arrange(base, null, 5).map { it.track.videoId })
    }

    @Test fun fingerprintsAreStable() {
        val a = TasteSpectrum.embed(song("q", "Tera Pyaar", "Arijit Singh"))
        val b = TasteSpectrum.embed(song("q2", "Tera Pyaar", "Arijit Singh"))
        assertEquals(1.0, sqrt(TasteSpectrum.dot(a, a)), 1e-9)
        assertTrue(a.indices.all { abs(a[it] - b[it]) < 1e-12 })
    }
}
