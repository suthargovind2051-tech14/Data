package com.keval.music.core

import kotlin.test.Test
import kotlin.test.assertEquals

class TrackTextTest {
    @Test fun splitsArtistAndTitleAndDropsNoise() {
        assertEquals("Blinding Lights" to "The Weeknd", TrackText.split("The Weeknd - Blinding Lights (Official Video)", "TheWeekndVEVO"))
        assertEquals("Levitating" to "Dua Lipa", TrackText.split("Dua Lipa – Levitating [Official Music Video]", "Dua Lipa"))
        assertEquals("Kesariya" to "Arijit Singh", TrackText.split("Kesariya", "Arijit Singh - Topic"))
        assertEquals("Rock & Roll" to "Band", TrackText.split("Rock &amp; Roll (Lyrics)", "Band"))
    }

    @Test fun decodesEntities() {
        assertEquals("Don't \"stop\"", TrackText.decodeHtml("Don&#39;t &quot;stop&quot;"))
    }

    @Test fun parsesDurations() {
        assertEquals(225, Iso8601Duration.toSeconds("PT3M45S"))
        assertEquals(3723, Iso8601Duration.toSeconds("PT1H2M3S"))
        assertEquals(86_400 + 7_200, Iso8601Duration.toSeconds("P1DT2H"))
        assertEquals(0, Iso8601Duration.toSeconds("garbage"))
        assertEquals("3:45", formatDuration(225))
        assertEquals("1:02:03", formatDuration(3723))
    }
}
