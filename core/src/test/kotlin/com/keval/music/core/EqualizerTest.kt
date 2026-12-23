package com.keval.music.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EqualizerTest {
    @Test fun gainIsInterpolatedBetweenBands() {
        val p = EqProfile(gains = listOf(6f, 0f, 0f, 0f, 12f))
        assertEquals(6f, p.gainAt(20f))
        assertEquals(6f, p.gainAt(60f))
        assertEquals(12f, p.gainAt(20_000f))
        val mid = p.gainAt(117f) // about halfway between 60 Hz and 230 Hz on a log scale
        assertTrue(mid in 2.5f..3.5f, "got $mid")
    }

    @Test fun editingABandMakesItCustomAndClamps() {
        val p = EqPresets.named("Bollywood")!!.withGain(4, 40f)
        assertEquals(EqPresets.CUSTOM, p.preset)
        assertEquals(EqPresets.MAX_DB, p.gains[4])
    }

    @Test fun oldFiveBandSettingsBecomeTenBands() {
        val old = EqProfile("Custom", listOf(6f, 0f, 0f, 0f, 12f))
        val n = old.normalized()
        assertEquals(EqPresets.BANDS_HZ.size, n.gains.size)
        assertEquals(6f, n.gains.first())
        assertEquals(12f, n.gains.last())
        assertEquals(10, old.withGain(9, 3f).gains.size)
    }

    @Test fun songsKeepTheirOwnSetting() {
        val state = EqState(enabled = true, global = EqPresets.named("Vocal")!!, songs = mapOf("abc" to EqPresets.named("Bass boost")!!))
        assertEquals("Bass boost", state.profileFor("abc").preset)
        assertEquals("Vocal", state.profileFor("other").preset)
        assertEquals("Vocal", state.profileFor(null).preset)
        assertTrue(EqProfile().isFlat)
        assertTrue(EqPresets.ALL.values.all { it.gains.size == EqPresets.BANDS_HZ.size })
    }

    @Test fun vocalClarityLiftsTheVoiceAndClearsMud() {
        val p = EqProfile(vocal = 1f)
        assertTrue(p.vocalGainAt(2_800f) in 5.5f..6f, "presence ${p.vocalGainAt(2_800f)}")
        assertTrue(p.vocalGainAt(250f) < -1.5f, "mud ${p.vocalGainAt(250f)}")
        assertTrue(kotlin.math.abs(p.vocalGainAt(31f)) < 0.5f, "deep bass stays ${p.vocalGainAt(31f)}")
        assertEquals(0f, EqProfile().vocalGainAt(2_800f))
        assertTrue(!p.isFlat)
    }

    @Test fun eachOutputRemembersItsOwnSound() {
        val bass = EqPresets.named("Bass boost")!!
        val vocal = EqPresets.named("Vocal")!!
        // Old settings (no device yet) carry over to the first output seen.
        var s = EqState(enabled = true, global = bass).switchTo("BLUETOOTH:Buds")
        assertEquals(bass, s.global)
        assertTrue(s.enabled)
        // A new output starts from the sound you had; change it there.
        s = s.switchTo("SPEAKER:This phone").copy(enabled = false, global = vocal)
        // Back to the buds: their own sound again.
        s = s.switchTo("BLUETOOTH:Buds")
        assertEquals(bass, s.global)
        assertTrue(s.enabled)
        // And the speaker kept what was set for it.
        s = s.switchTo("SPEAKER:This phone")
        assertEquals(vocal, s.global)
        assertTrue(!s.enabled)
        // Same output again changes nothing.
        assertEquals(s, s.switchTo("SPEAKER:This phone"))
    }
}
