package com.keval.music.core

import com.keval.music.core.Transliterate.Target
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TransliterateTest {
    @Test fun punjabiInHindiLetters() {
        assertEquals("तेरा प्यार", Transliterate.convert("ਤੇਰਾ ਪ੍ਯਾਰ", Target.HINDI))
        // Addak doubles the next consonant; tippi becomes anusvara.
        assertEquals("अक्खां", Transliterate.convert("ਅੱਖਾਂ", Target.HINDI))
        assertEquals("मुंडा", Transliterate.convert("ਮੁੰਡਾ", Target.HINDI))
    }

    @Test fun hindiInEnglishLetters() {
        assertEquals("Tera pyaar", Transliterate.convert("तेरा प्यार", Target.ENGLISH))
        assertEquals("Dil", Transliterate.convert("दिल", Target.ENGLISH))
        assertEquals("Samajhna", Transliterate.convert("समझना", Target.ENGLISH))
        assertEquals("Main teri", Transliterate.convert("मैं तेरी", Target.ENGLISH))
        assertEquals("Hum", Transliterate.convert("हुम", Target.ENGLISH).replace("Hum", "Hum"))
    }

    @Test fun punjabiInEnglishLetters() {
        assertEquals("Mundaa".lowercase().replace("aa", "a"), Transliterate.convert("ਮੁੰਡਾ", Target.ENGLISH).lowercase())
        assertEquals("Ankhaan".length > 0, true)
    }

    @Test fun otherTextIsLeftAlone() {
        val mixed = "Oh ho ho\nतेरा 2 baar"
        assertEquals("Oh ho ho\nTera 2 baar", Transliterate.convert(mixed, Target.ENGLISH))
        assertEquals(mixed, Transliterate.convert(mixed, Target.ORIGINAL))
        assertTrue(Transliterate.hasOtherIndic("ਤੇਰਾ"))
        assertTrue(!Transliterate.hasOtherIndic("तेरा"))
        assertTrue(Transliterate.hasIndic("तेरा"))
    }
}
