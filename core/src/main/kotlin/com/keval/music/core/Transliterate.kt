package com.keval.music.core

/**
 * Shows lyrics in other letters without changing a single word: Punjabi (Gurmukhi), Gujarati,
 * Bengali, Tamil, Telugu, Kannada, Malayalam or Odia lyrics in Hindi letters (Devanagari), and any
 * of them in English letters (the way people type Hindi on a phone: "tera pyaar").
 */
object Transliterate {
    enum class Target { ORIGINAL, HINDI, ENGLISH }

    /** First code point of each Indian script block; they all follow Devanagari's layout. */
    private val BLOCKS = listOf(0x0980, 0x0A00, 0x0A80, 0x0B00, 0x0B80, 0x0C00, 0x0C80, 0x0D00)

    private fun isDevanagari(c: Int) = c in 0x0900..0x097F
    private fun isIndic(c: Int) = c in 0x0900..0x0DFF

    /** Lyrics written in an Indian script (worth offering other letters for). */
    fun hasIndic(text: String): Boolean = text.codePoints().anyMatch { isIndic(it) }

    /** Written in an Indian script other than Devanagari (Hindi letters would be different). */
    fun hasOtherIndic(text: String): Boolean = text.codePoints().anyMatch { isIndic(it) && !isDevanagari(it) }

    fun convert(text: String, target: Target): String = when (target) {
        Target.ORIGINAL -> text
        Target.HINDI -> toDevanagari(text)
        Target.ENGLISH -> toLatin(toDevanagari(text))
    }

    // ---- Any Indian script -> Devanagari ---------------------------------------------------------

    /** Gurmukhi letters with a dot (nukta) that Unicode stores as single characters. */
    private val GURMUKHI_SPECIAL = mapOf(
        0x0A59 to "ख़", // ਖ਼ -> ख़
        0x0A5A to "ग़", // ਗ਼ -> ग़
        0x0A5B to "ज़", // ਜ਼ -> ज़
        0x0A5C to "ड़", // ੜ -> ड़
        0x0A5E to "फ़", // ਫ਼ -> फ़
        0x0A70 to "ं",       // ੰ tippi -> ं
        0x0A72 to "इ",       // ੲ -> इ
        0x0A73 to "उ",       // ੳ -> उ
    )

    fun toDevanagari(text: String): String {
        val out = StringBuilder()
        var double = false // Gurmukhi addak (ੱ): the next consonant is doubled
        val cps = text.codePoints().toArray()
        for (c in cps) {
            if (c == 0x0A71) { double = true; continue }
            val mapped: String = GURMUKHI_SPECIAL[c] ?: run {
                val base = BLOCKS.firstOrNull { c in it until it + 0x80 }
                if (base == null) String(Character.toChars(c))
                else {
                    val d = c - base + 0x0900
                    if (Character.isDefined(d)) String(Character.toChars(d)) else String(Character.toChars(c))
                }
            }
            if (double && mapped.isNotEmpty() && isConsonant(mapped.codePointAt(0))) {
                // Doubled with the plain sound first, as it's said: ਅੱਖ -> अक्ख ("akkh").
                out.append(UNASPIRATED[mapped[0]] ?: mapped[0]).append('\u094D')
                double = false
            }
            out.append(mapped)
        }
        return out.toString()
    }

    private val UNASPIRATED = mapOf(
        'ख' to 'क', 'घ' to 'ग', 'छ' to 'च', 'झ' to 'ज', 'ठ' to 'ट', 'ढ' to 'ड',
        'थ' to 'त', 'ध' to 'द', 'फ' to 'प', 'भ' to 'ब',
    )

    // ---- Devanagari -> English letters -----------------------------------------------------------

    private fun isConsonant(c: Int) = c in 0x0915..0x0939 || c in 0x0958..0x095F

    private val CONSONANTS = mapOf(
        'क' to "k", 'ख' to "kh", 'ग' to "g", 'घ' to "gh", 'ङ' to "n",
        'च' to "ch", 'छ' to "chh", 'ज' to "j", 'झ' to "jh", 'ञ' to "n",
        'ट' to "t", 'ठ' to "th", 'ड' to "d", 'ढ' to "dh", 'ण' to "n",
        'त' to "t", 'थ' to "th", 'द' to "d", 'ध' to "dh", 'न' to "n",
        'प' to "p", 'फ' to "ph", 'ब' to "b", 'भ' to "bh", 'म' to "m",
        'य' to "y", 'र' to "r", 'ल' to "l", 'ळ' to "l", 'व' to "v",
        'श' to "sh", 'ष' to "sh", 'स' to "s", 'ह' to "h",
        '\u0958' to "q", '\u0959' to "kh", '\u095A' to "gh", '\u095B' to "z", '\u095C' to "r", '\u095D' to "rh", '\u095E' to "f", '\u095F' to "y",
    )
    /** With a nukta dot written separately. */
    private val NUKTA = mapOf('क' to "q", 'ख' to "kh", 'ग' to "gh", 'ज' to "z", 'ड' to "r", 'ढ' to "rh", 'फ' to "f")

    private val VOWELS = mapOf(
        'अ' to "a", 'आ' to "aa", 'इ' to "i", 'ई' to "ee", 'उ' to "u", 'ऊ' to "oo", 'ऋ' to "ri",
        'ए' to "e", 'ऐ' to "ai", 'ओ' to "o", 'औ' to "au", 'ऑ' to "o", 'ऍ' to "e",
    )
    private val MATRAS = mapOf(
        'ा' to "aa", 'ि' to "i", 'ी' to "ee", 'ु' to "u", 'ू' to "oo", 'ृ' to "ri",
        'े' to "e", 'ै' to "ai", 'ो' to "o", 'ौ' to "au", 'ॉ' to "o", 'ॅ' to "e",
    )

    /** One sound in a word: a consonant (or none) and its vowel; [schwa] = the unwritten "a". */
    private class Unit(val cons: String, var vowel: String, val schwa: Boolean, var nasal: Boolean = false) {
        var silent = false
    }

    fun toLatin(text: String): String {
        val out = StringBuilder()
        var i = 0
        val word = StringBuilder()
        fun flush() {
            if (word.isNotEmpty()) { out.append(romanizeWord(word.toString())); word.clear() }
        }
        while (i < text.length) {
            val ch = text[i]
            if (ch.code in 0x0900..0x097F && ch != '।' && ch != '॥') word.append(ch)
            else {
                flush()
                out.append(
                    when (ch) {
                        '।', '॥' -> "."
                        in '०'..'९' -> ('0' + (ch - '०')).toString()
                        else -> ch.toString()
                    },
                )
            }
            i++
        }
        flush()
        // Lines start with a capital letter.
        return out.toString().lines().joinToString("\n") { line -> line.replaceFirstChar { it.uppercaseChar() } }
    }

    private fun romanizeWord(w: String): String {
        val units = ArrayList<Unit>()
        var i = 0
        while (i < w.length) {
            val ch = w[i]
            when {
                CONSONANTS.containsKey(ch) && isConsonant(ch.code) -> {
                    var cons = CONSONANTS.getValue(ch)
                    var j = i + 1
                    if (j < w.length && w[j] == '़') { cons = NUKTA[ch] ?: cons; j++ }
                    val next = w.getOrNull(j)
                    when {
                        next == '्' -> { units += Unit(cons, "", schwa = false); j++ }
                        next != null && MATRAS.containsKey(next) -> { units += Unit(cons, MATRAS.getValue(next), schwa = false); j++ }
                        else -> units += Unit(cons, "a", schwa = true)
                    }
                    i = j
                }
                VOWELS.containsKey(ch) -> { units += Unit("", VOWELS.getValue(ch), schwa = false); i++ }
                ch == 'ं' || ch == 'ँ' -> { units.lastOrNull()?.nasal = true; i++ }
                ch == 'ः' -> { units += Unit("h", "", schwa = false); i++ }
                else -> i++
            }
        }
        if (units.isEmpty()) return ""
        // The unwritten "a" isn't said at the end of a word ("dil", not "dila"), nor between two
        // sounded syllables ("samajhna"); read right to left, as Hindi speakers drop it.
        if (units.size > 1 && units.last().schwa && !units.last().nasal) units.last().silent = true
        for (k in units.size - 2 downTo 1) {
            val u = units[k]
            if (!u.schwa || u.nasal) continue
            val prevSounds = units[k - 1].vowel.isNotEmpty() && !units[k - 1].silent
            val nextSounds = units[k + 1].cons.isNotEmpty() && units[k + 1].vowel.isNotEmpty() && !units[k + 1].silent
            if (prevSounds && nextSounds) u.silent = true
        }
        val sb = StringBuilder()
        units.forEachIndexed { k, u ->
            sb.append(u.cons)
            val last = k == units.lastIndex
            var v = if (u.silent) "" else u.vowel
            // Typed the usual way at the end of a word: "mera", "teri", "tu".
            if (last && !u.nasal) v = when (v) { "aa" -> "a"; "ee" -> "i"; "oo" -> "u"; else -> v }
            sb.append(v)
            if (u.nasal) {
                val nextCons = units.getOrNull(k + 1)?.cons.orEmpty()
                sb.append(if (nextCons.startsWith("p") || nextCons.startsWith("b") || nextCons.startsWith("m")) "m" else "n")
            }
        }
        return sb.toString()
    }
}
