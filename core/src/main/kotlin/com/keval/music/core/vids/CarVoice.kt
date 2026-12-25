package com.keval.music.core.vids

/** What someone asked for by voice ("play my liked videos", "play lo-fi beats"). */
sealed interface CarAsk {
    /** Nothing in particular: carry on, or something suggested. */
    data object Anything : CarAsk
    data object Suggestions : CarAsk
    data object History : CarAsk
    data object Liked : CarAsk
    data object Later : CarAsk
    data object Subscriptions : CarAsk
    data class Playlist(val name: String) : CarAsk
    data class Latest(val channel: String) : CarAsk
    data class Search(val query: String) : CarAsk
}

/** Something said to the app's own microphone button. */
sealed interface VoiceAct {
    data object Pause : VoiceAct
    data object Resume : VoiceAct
    data object Next : VoiceAct
    data object Previous : VoiceAct
    data object Restart : VoiceAct
    /** Forward (1) or back (-1), by [seconds] or by the usual step when that's 0. */
    data class Seek(val side: Int, val seconds: Int) : VoiceAct
    data class Play(val ask: CarAsk) : VoiceAct
    /** One of your lists, to look at. */
    data class Open(val ask: CarAsk) : VoiceAct
    data class Look(val query: String) : VoiceAct
}

/**
 * Understands spoken requests in English, in Hindi letters, and in Hindi written with English
 * letters, which is how speech recognisers in India mix them: "Kesariya chalao Vidzy par".
 */
object CarVoice {
    private const val END = "(?=\\s|$)"
    private const val START = "(?<=^|\\s)"
    private fun rx(s: String) = Regex("(?i)$s")

    private val WAKE = rx("^(hey|hi|ok|okay|हे|ओके)\\s+(google|गूगल)[,\\s]*")
    private val VERB = rx("^(play|start|put on|listen to|watch|open|show)\\s+(me\\s+)?")
    /** What's said around a request without being part of it. */
    private val FILLER = rx("^(please|plz|can you|could you|mujhe|zara|jara|bhai|yaar|ab|कृपया|प्लीज़|प्लीज|मुझे|ज़रा|जरा|भाई|यार|अब)\\s+")
    private val FILLER_END = rx("\\s+(please|plz|yaar|bhai|zara|jara|कृपया|प्लीज़|प्लीज|यार|भाई|ज़रा|जरा)$")

    private const val DO = "(?:karo|kar do|kardo|kar de|kijiye|karna|karen|करो|कर दो|कर दे|कीजिए|कीजिये|करना|करें)"
    private const val ENDING = "(?:o|ao|do| do|iye|iyega|na| de| dena|de| dijiye)"
    private const val HINDI_ENDING = "(?:ओ|ो|इए|इये|ना|ने|दो| दो|दे| दे| देना| दीजिए| दीजिये)"
    /** "chalao", "baja do", "play karo", "लगा दो": Hindi puts the verb last. */
    private const val PLAY_LAST = "(?:(?:chala|baja|laga|suna)$ENDING|(?:चला|बजा|लगा|सुना)$HINDI_ENDING|(?:play|start|chalu|shuru|प्ले|स्टार्ट|चालू|शुरू) $DO)"
    private const val SHOW_LAST = "(?:(?:dikha|khol)$ENDING|(?:दिखा|खोल)$HINDI_ENDING|(?:open|show|ओपन|शो) $DO)"
    private const val FIND_LAST = "(?:dh?oo?ndh?o|dhundo|dhoondo|khojo|ढूंढो|ढूँढो|ढूंढ दो|खोजो|(?:search|सर्च) $DO)"
    private val VERB_LAST = rx("(?:^|\\s+)(?:$PLAY_LAST|$SHOW_LAST|$FIND_LAST)(?:\\s+(?:na|ना))?$")
    private val HINDI_FIRST = rx("^(?:$PLAY_LAST|$SHOW_LAST|$FIND_LAST)\\s+")
    private val FIND_FIRST = rx("^(?:search|find|look|look up|look for|search for|सर्च)\\s+(?:for\\s+)?(?:me\\s+)?")

    private const val THING = "(?:music|songs?|videos?|gaa?n[ae]|geet|म्यूज़िक|म्यूजिक|संगीत|गाना|गाने|गीत|वीडियो|विडियो)"
    private val ANYTHING = rx("^(?:(?:some|a|any|koi|ek|kuch|kuchh|thoda|कोई|एक|कुछ|थोड़ा)\\s+)?(?:(?:good|acch?a|acch?e|achh?a|achh?e|अच्छा|अच्छे)\\s+)?(?:(?:sa|se|सा|से)\\s+)?(?:$THING|something|anything|it|kuch|kuchh|कुछ)?$")

    private const val VIDZY = "(?:(?:vid|wid|veed|weed|vit|wit|video)[\\s-]*(?:zee+|z[iy]e?|ze|z|jee|ji|gee|gy|see|sy)|vidz|vi[sz]z?(?:ee|y|ie?)|with[\\s-]*z(?:ee)?|व[िी]ड़?्?[\\s-]*(?:\u095B|ज\u093C?)[ीि])"
    private const val UNSKIP = "(?:(?:un|an)[\\s-]*s[kc]ipp?(?:ed|s)?|अन[\\s-]*स्क[िी]प)"
    private const val DUET = "(?:du+ets?|du[\\s-]+et|dew[\\s-]*et|duett?e?|ड[्]?[यु]*[ुू]?ए[टत])"
    /** The app's name however a recogniser spells it. The names it had before still count: "vid zee", "Vidzee", "विडज़ी". */
    private fun name(app: String): String {
        val plain = app.trim().split(Regex("\\s+")).joinToString("\\s*") { Regex.escape(it) }
        return (if (app.equals("Duet", true)) "(?:the\\s+)?(?:$DUET|$VIDZY|$UNSKIP)" else "(?:the\\s+)?$plain") + "(?:\\s+$THE_APP)?"
    }
    /** "Duet" often comes out as "do it". That only counts after "on" or before "par", as "Do It" is a song as well. */
    private const val DO_IT = "(?:do|due|dew|two|too)[\\s-]*(?:it|et|at)"
    private const val THE_APP = "(?:app|application|ऐप|एप)(?=\\s|$|,)"
    /** "I want to listen to ...". */
    private val WISH = rx("^i(?:'d| would)? (?:want|like|wanna)(?: to)? (?:(?:listen to|hear|play|watch|see)\\s+)")
    private const val YOUTUBE = "(?:you\\s*tube|यू\\s*ट्यूब)"
    private const val ON = "(?:on|in|from|using|with|via)"
    private const val PAR = "(?:par|pe|per|mein|main|mai|me|se|पर|पे|में|से)"

    /** What the app says back when it starts what was asked for. */
    fun reply(ask: CarAsk, app: String): String {
        val what = when (ask) {
            CarAsk.Anything -> null
            CarAsk.Suggestions -> "something for you"
            CarAsk.History -> "your history"
            CarAsk.Liked -> "your liked videos"
            CarAsk.Later -> "your Watch later list"
            CarAsk.Subscriptions -> "your subscriptions"
            is CarAsk.Playlist -> "your ${ask.name} playlist"
            is CarAsk.Latest -> "the latest from ${ask.channel}"
            is CarAsk.Search -> ask.query
        }
        return "Okay, playing ${if (what == null) "" else "$what "}on $app"
    }

    private fun bare(raw: String?): String = raw.orEmpty().trim().trim('.', '!', '?', ',', '।', '"', ' ')

    /** Without "Hey Google", politeness and "on [app]". */
    private fun request(raw: String?, app: String): String {
        val n = name(app)
        var q = WAKE.replace(bare(raw), "").replace(Regex("\\s+"), " ")
        repeat(3) { q = FILLER_END.replace(FILLER.replace(q, ""), "").trim() }
        if (rx("^(?:(?:open|start|play|launch)\\s+)?$n(?:\\s+(?:$PLAY_LAST|$SHOW_LAST))?$").matches(q)) return ""
        // "Ask Vidzy to play ...", "open Vidzy and play ...", "Vidzy, play ...".
        q = rx("^(?:(?:ask|tell|use|open|launch|start)\\s+)?$n(?:,|\\s+(?:to|and|for))?\\s+(?=(?:play|start|put on|listen to|watch|search|find|show|open)\\s)").replace(q, "")
        q = WISH.replace(q, "play ")
        for (it in listOfNotNull(n, YOUTUBE, DO_IT.takeIf { app.equals("Duet", true) })) {
            q = rx("\\s+$ON\\s+$it$").replace(q, "")
            q = rx("^$ON\\s+$it,?\\s+").replace(q, "")
            q = rx("$START$it\\s+$PAR\\s+(?=\\S)").replace(q, "")
            q = rx("\\s+$it\\s+$PAR$").replace(q, "")
        }
        repeat(2) { q = FILLER_END.replace(FILLER.replace(q, ""), "").trim() }
        return bare(q)
    }

    /** The words asked for, without "play", "chalao" and "on [app]". */
    fun clean(raw: String?, app: String): String {
        var q = request(raw, app)
        q = VERB.replace(q, "")
        q = VERB_LAST.replace(q, "")
        q = HINDI_FIRST.replace(q, "")
        return bare(q)
    }

    private val HISTORY = setOf("history", "watch history", "recent videos", "recently watched", "हिस्ट्री", "वॉच हिस्ट्री", "देखे हुए वीडियो", "dekhe hue video")
    private val LIKED = setOf("likes", "liked videos", "liked songs", "liked video", "videos i liked", "liked", "songs i liked", "pasand", "favourites", "favorites", "favourite songs", "favorite songs", "liked gaane", "liked gane", "pasand ke gaane", "pasand ke gane", "पसंद", "पसंद के गाने", "पसंद के वीडियो", "लाइक्ड वीडियो", "लाइक किए हुए वीडियो", "पसंदीदा गाने", "पसंदीदा वीडियो")
    private val LATER = setOf("watch later", "watch later list", "watch later playlist", "watch later videos", "later", "later list", "later playlist", "later videos", "वॉच लेटर", "वाच लेटर")
    private val SUBS = setOf("subscriptions", "subscription", "subscribed channels", "new videos", "subscription videos", "videos from my subscriptions", "सब्सक्रिप्शन", "सब्सक्रिप्शंस", "नए वीडियो", "naye video", "naye videos")
    private val HOME = setOf("recommendations", "suggestions", "recommended", "recommended videos", "suggested videos", "home", "something good")
    private const val NEW = "(?:latest|newest|new|naya|naye|nayi|लेटेस्ट|नया|नई|नए)"
    private val LATEST = Regex("^$NEW (?:video|videos|episode|upload|uploads) (?:from|by|of) (.+)$")
    private val LATEST_HINDI = Regex("^(.+?) (?:ka|ki|ke|का|की|के) (?:sabse |सबसे )?$NEW (?:video|videos|episode|वीडियो|विडियो|एपिसोड)$")
    private val PLAYLIST_FIRST = Regex("^(?:playlist|प्लेलिस्ट) (.+)$")
    private val PLAYLIST_LAST = Regex("^(.+?) (?:wali |वाली )?(?:playlist|प्लेलिस्ट)$")
    private val MY = Regex("^(?:from |my |the |meri |mere |mera |मेरी |मेरे |मेरा )+")

    fun ask(raw: String?, app: String, title: String? = null, artist: String? = null, playlist: String? = null): CarAsk {
        val q = clean(raw, app)
        if (q.isBlank() || ANYTHING.matches(q)) {
            if (!playlist.isNullOrBlank()) return CarAsk.Playlist(playlist.trim())
            val parts = listOfNotNull(title?.trim()?.ifEmpty { null }, artist?.trim()?.ifEmpty { null })
            return if (parts.isEmpty()) CarAsk.Anything else CarAsk.Search(parts.joinToString(" "))
        }
        val t = plain(q).replace(MY, "").trim()
        return when (t) {
            in HISTORY -> CarAsk.History
            in LIKED -> CarAsk.Liked
            in LATER -> CarAsk.Later
            in SUBS -> CarAsk.Subscriptions
            in HOME -> CarAsk.Suggestions
            else -> {
                (LATEST.find(t) ?: LATEST_HINDI.find(t))?.let { return CarAsk.Latest(it.groupValues[1]) }
                (PLAYLIST_FIRST.find(t) ?: PLAYLIST_LAST.find(t))?.let { return CarAsk.Playlist(it.groupValues[1]) }
                CarAsk.Search(q)
            }
        }
    }

    // ---- The app's own microphone ----

    private const val THIS = "(?:(?:the|this|that|it|yeh|ye|is|ise|यह|ये|इसे|इस) ?)*(?:video|song|gaana|gana|one|music|वीडियो|विडियो|गाना|गाने|gaane)?(?: ko| को)?"
    private val PAUSE = rx("^(?:(?:pause|stop|पॉज़|पॉज|स्टॉप)(?: $THIS)?|(?:$THIS )?(?:pause|stop|band|पॉज़|पॉज|स्टॉप|बंद) $DO|(?:$THIS )?(?:ruko|ruk jao|roko|rok do|rok|रुको|रुक जाओ|रोको|रोक दो))$")
    private val RESUME = rx("^(?:(?:resume|continue|unpause|play|carry on|go on|keep (?:playing|going))(?: $THIS| playing)?|(?:$THIS )?(?:$PLAY_LAST|resume $DO|रिज्यूम $DO))$")
    private val NEXT = rx("^(?:(?:play |go to |skip to )?(?:the )?next(?: $THIS)?(?: please)?|skip(?: $THIS)?|(?:next|skip|नेक्स्ट|स्किप) $DO|(?:agla|agli|agle|next|अगला|अगली|अगले|नेक्स्ट)(?: wala| वाला)?(?: $THIS)?(?: (?:$PLAY_LAST|$DO))?|(?:$THIS )?(?:badlo|badal do|change $DO|बदलो|बदल दो))$")
    private val PREVIOUS = rx("^(?:(?:play |go to |go back to )?(?:the )?(?:previous|last)(?: $THIS)?|(?:pichh?la|pichh?li|pichh?le|previous|पिछला|पिछली|पिछले)(?: wala| वाला)?(?: $THIS)?(?: (?:$PLAY_LAST|$DO))?)$")
    private val AGAIN = rx("^(?:(?:play |watch )?(?:$THIS )?(?:again|from the (?:start|beginning)|from the top)|start (?:over|again)|restart(?: $THIS)?|replay(?: $THIS)?|(?:$THIS )?(?:phir se|fir se|dobara|shuru se|फिर से|दोबारा|शुरू से)(?: (?:$PLAY_LAST|$DO))?)$")

    private val FORWARD = setOf("forward", "ahead", "forwards", "aage", "age", "आगे", "फॉरवर्ड")
    private val BACK = setOf("back", "backward", "backwards", "rewind", "peeche", "piche", "pichhe", "peechhe", "पीछे", "रिवाइंड")
    private val SECONDS = setOf("second", "seconds", "sec", "secs", "s", "सेकंड", "सेकेंड", "सेकंड्स")
    private val MINUTES = setOf("minute", "minutes", "min", "mins", "minat", "मिनट", "मिनिट")
    private val SMALL = setOf("skip", "go", "jump", "fast", "move", "seek", "take", "it", "the", "video", "by", "to", "a", "karo", "kar", "do", "kardo", "le", "jao", "ko", "badhao", "badha", "करो", "कर", "दो", "ले", "जाओ", "को", "बढ़ाओ", "बढ़ा", "वीडियो")
    private val NUMBERS = buildMap {
        listOf("five" to 5, "ten" to 10, "fifteen" to 15, "twenty" to 20, "thirty" to 30, "forty" to 40, "fifty" to 50, "sixty" to 60, "one" to 1, "two" to 2, "three" to 3, "four" to 4).forEach { put(it.first, it.second) }
        listOf("ek" to 1, "teen" to 3, "char" to 4, "chaar" to 4, "paanch" to 5, "panch" to 5, "das" to 10, "dus" to 10, "pandrah" to 15, "bees" to 20, "bis" to 20, "tees" to 30, "tis" to 30).forEach { put(it.first, it.second) }
        listOf("एक" to 1, "तीन" to 3, "चार" to 4, "पांच" to 5, "पाँच" to 5, "दस" to 10, "पंद्रह" to 15, "पन्द्रह" to 15, "बीस" to 20, "तीस" to 30).forEach { put(it.first, it.second) }
    }

    /** "go back 10 seconds", "skip 30 seconds", "das second peeche karo", "1 मिनट आगे". */
    private fun seek(t: String): VoiceAct.Seek? {
        val words = t.replace(Regex("(\\d)([a-z])"), "$1 $2").split(' ')
        var side = 0; var number: Int? = null; var unit = 0
        words.forEachIndexed { i, w ->
            val n = w.toIntOrNull() ?: NUMBERS[w] ?: if ((w == "do" || w == "दो") && words.getOrNull(i + 1).let { it in SECONDS || it in MINUTES }) 2 else null
            when {
                w in FORWARD -> side = 1
                w in BACK -> side = -1
                n != null && number == null -> number = n
                w in SECONDS -> unit = 1
                w in MINUTES -> unit = 60
                w !in SMALL -> return null
            }
        }
        if (side == 0 && number != null && unit > 0 && words[0] in setOf("skip", "jump", "seek")) side = 1
        if (side == 0 || (number == null) != (unit == 0) && unit != 60) return null
        return VoiceAct.Seek(side, ((number ?: if (unit == 60) 1 else 0) * maxOf(unit, 1)).coerceIn(0, 6 * 3600))
    }

    /** What to do with words said to the app's microphone while [playing] something or not. */
    fun act(raw: String?, app: String, playing: Boolean): VoiceAct {
        val q = request(raw, app)
        val t = plain(q)
        if (playing) when {
            PAUSE.matches(t) -> return VoiceAct.Pause
            RESUME.matches(t) -> return VoiceAct.Resume
            NEXT.matches(t) -> return VoiceAct.Next
            PREVIOUS.matches(t) -> return VoiceAct.Previous
            AGAIN.matches(t) -> return VoiceAct.Restart
            else -> seek(t)?.let { return it }
        }
        val show = rx("^(?:open|show)\\s").containsMatchIn(q) || rx("(?:^|\\s)$SHOW_LAST$").containsMatchIn(q)
        val play = rx("^(?:play|start|put on|listen to|watch)(?:\\s|$)").containsMatchIn(q) || rx("(?:^|\\s)$PLAY_LAST$").containsMatchIn(q) || rx("^$PLAY_LAST\\s").containsMatchIn(q)
        val ask = ask(raw, app)
        val list = ask in setOf(CarAsk.History, CarAsk.Liked, CarAsk.Later, CarAsk.Subscriptions)
        return when {
            q.isBlank() -> VoiceAct.Play(CarAsk.Anything)
            // "Watch later" is the name of a list, not a wish to watch something called "later".
            t.replace(MY, "") in LATER -> VoiceAct.Open(CarAsk.Later)
            play && !show -> VoiceAct.Play(ask)
            list -> VoiceAct.Open(ask)
            else -> VoiceAct.Look(clean(FIND_FIRST.replace(q, ""), app).ifBlank { q })
        }
    }

    /** Small letters and single spaces. Marks stay: without them Hindi words fall apart. */
    private fun plain(s: String) = s.lowercase().replace(Regex("[^\\p{L}\\p{M}\\p{N} ]"), "").replace(Regex("\\s+"), " ").trim()

    /** Names compared the way they sound alike: letters and digits only. */
    fun same(a: String, b: String) = key(a).let { it.isNotEmpty() && it == key(b) }
    private fun key(s: String) = s.lowercase().replace(Regex("[^\\p{L}\\p{M}\\p{N}]"), "")
}
