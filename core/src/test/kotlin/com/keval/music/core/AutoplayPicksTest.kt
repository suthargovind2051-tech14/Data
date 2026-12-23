package com.keval.music.core

import kotlin.test.Test
import kotlin.test.assertEquals

class AutoplayPicksTest {
    private fun t(id: String, title: String, sec: Long = 240) = Track(id.padEnd(11, '0'), title, "Someone", sec)

    @Test fun neverBringsBackASongAlreadyHeardInAnotherUpload() {
        val heard = listOf(t("a", "Kesariya"), t("b", "Apna Bana Le"))
        val radio = listOf(
            t("c", "Kesariya (Official Video) | Brahmastra"), // the same song, another upload
            t("a", "Kesariya"),                                // the same upload
            t("d", "Apna Bana Le - Lyrical"),
            t("e", "Tum Kya Mile"),
            t("f", "Tum Kya Mile (Audio)"),                    // the same new song twice in the radio
            t("g", "Heeriye"),
            t("h", "Short clip", sec = 20),                    // not a song
        )
        assertEquals(listOf("Tum Kya Mile", "Heeriye"), AutoplayPicks.fresh(radio, heard).map { it.title })
    }

    @Test fun stopsAtTheLimit() {
        val radio = (1..40).map { t("s$it", "Song number $it") }
        assertEquals(25, AutoplayPicks.fresh(radio, emptyList()).size)
    }

    @Test fun keepsSongsWhoseLengthIsUnknown() {
        assertEquals(1, AutoplayPicks.fresh(listOf(t("u", "Unknown length", sec = 0)), emptyList()).size)
    }
}
