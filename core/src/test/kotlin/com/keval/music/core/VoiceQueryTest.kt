package com.keval.music.core

import kotlin.test.Test
import kotlin.test.assertEquals

class VoiceQueryTest {
    @Test fun takesOffTheWordsAroundTheSong() {
        assertEquals("kal ho na ho", VoiceQuery.clean("kal ho na ho"))
        assertEquals("Kal Ho Na Ho", VoiceQuery.clean("Play Kal Ho Na Ho on Vibe Music"))
        assertEquals("kal ho na ho", VoiceQuery.clean("hey google play the song kal ho na ho on vibemusic."))
        assertEquals("tum hi ho", VoiceQuery.clean("play tum hi ho song"))
        assertEquals("Arijit Singh", VoiceQuery.clean("Play Arijit Singh in Vibe Music"))
        assertEquals("", VoiceQuery.clean("play"))
        assertEquals("", VoiceQuery.clean("play some music on Vibe Music"))
        assertEquals("", VoiceQuery.clean(null))
    }

    @Test fun usesTheTitleAndSingerWhenThatsAllThereIs() {
        assertEquals("Kal Ho Na Ho Sonu Nigam", VoiceQuery.of("", "Kal Ho Na Ho", "Sonu Nigam"))
        assertEquals("kal ho na ho", VoiceQuery.of("kal ho na ho", "Other", "Someone"))
        assertEquals("", VoiceQuery.of(null, null, null))
    }

    @Test fun picksTheSongAskedFor() {
        val results = listOf(
            Track("aaaaaaaaaaa", "Kal Ho Na Ho Mashup 2024", "DJ Someone"),
            Track("bbbbbbbbbbb", "Kal Ho Naa Ho - Title Track", "Sonu Nigam"),
            Track("ccccccccccc", "Kal Ho Na Ho", "Sonu Nigam"),
        )
        assertEquals("ccccccccccc", VoiceQuery.best("kal ho na ho", results)?.videoId)
        assertEquals("aaaaaaaaaaa", VoiceQuery.best("something else", results)?.videoId, "no match: the first result")
    }
}
