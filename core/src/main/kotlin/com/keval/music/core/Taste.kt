package com.keval.music.core

import kotlinx.serialization.Serializable

/** What the listener told us on first launch (editable later in Settings). */
@Serializable
data class TasteProfile(
    val languages: List<String> = emptyList(),
    val vibes: List<String> = emptyList(),
    val artists: List<String> = emptyList(),
) {
    val isEmpty: Boolean get() = languages.isEmpty() && vibes.isEmpty() && artists.isEmpty()

    /** The language most songs should be in (the first one picked; Hindi if none). */
    val mainLanguage: String get() = languages.firstOrNull() ?: "Hindi"
}

/**
 * Turns a [TasteProfile] into everything personalised: home rows, mood searches and quick
 * searches. With no profile it falls back to the general India catalog.
 */
object PersonalCatalog {
    val LANGUAGES = listOf(
        "Hindi", "English", "Punjabi", "Tamil", "Telugu", "Marathi", "Gujarati", "Bengali",
        "Malayalam", "Kannada", "Bhojpuri", "Haryanvi", "Rajasthani", "Urdu", "Odia", "Assamese",
        "Nepali", "Konkani", "Sanskrit", "Korean", "Spanish", "Arabic", "Japanese", "French",
    )

    /** Styles of music. */
    val GENRES = listOf(
        "Bollywood", "Pop", "Hip-Hop", "Rap", "Indie", "Rock", "Metal", "EDM", "Lo-fi", "R&B",
        "Sufi", "Qawwali", "Ghazal", "Classical", "Carnatic", "Folk", "Bhangra", "Garba",
        "Devotional", "Bhajan", "Jazz", "Instrumental", "Acoustic", "Unplugged", "K-Pop", "Latin",
        "Soundtracks", "Remixes",
    )

    /** Moods, moments and eras. */
    val MOODS = listOf(
        "Romantic", "Party", "Chill", "Sad", "Happy", "Motivation", "Workout", "Focus", "Sleep",
        "Road trip", "Rain", "Wedding", "Dance", "Heartbreak", "Retro", "80s", "90s", "2000s",
        "Latest hits", "Kids",
    )

    /** Everything a listener can pick as their vibe (genres and moods). */
    val VIBES = GENRES + MOODS

    private val ARTISTS_BY_LANGUAGE = mapOf(
        "Hindi" to listOf(
            "Arijit Singh", "Shreya Ghoshal", "Atif Aslam", "Jubin Nautiyal", "Pritam", "Neha Kakkar", "Badshah", "KK",
            "Sonu Nigam", "Kishore Kumar", "Lata Mangeshkar", "Anuv Jain", "Vishal Mishra", "Darshan Raval", "Sunidhi Chauhan",
            "A.R. Rahman", "Mohit Chauhan", "Shankar Mahadevan", "Armaan Malik", "Mohammed Rafi", "Udit Narayan", "Alka Yagnik",
            "Kumar Sanu", "Asha Bhosle", "Sachet Tandon", "King", "Raftaar", "Divine", "Prateek Kuhad", "Lucky Ali",
        ),
        "Punjabi" to listOf(
            "Diljit Dosanjh", "AP Dhillon", "Karan Aujla", "Sidhu Moose Wala", "Shubh", "Guru Randhawa", "Ammy Virk",
            "B Praak", "Jassie Gill", "Harrdy Sandhu", "Gurdas Maan", "Amrinder Gill", "Yo Yo Honey Singh", "Satinder Sartaaj",
        ),
        "Gujarati" to listOf("Kinjal Dave", "Geeta Rabari", "Sachin-Jigar", "Osman Mir", "Aditya Gadhvi", "Kirtidan Gadhvi", "Jigardan Gadhavi", "Falguni Pathak"),
        "Marathi" to listOf("Ajay-Atul", "Shankar Mahadevan", "Avadhoot Gupte", "Adarsh Shinde", "Bela Shende", "Swapnil Bandodkar"),
        "Tamil" to listOf("Anirudh Ravichander", "A.R. Rahman", "Sid Sriram", "Yuvan Shankar Raja", "Harris Jayaraj", "G.V. Prakash", "Dhee", "Ilaiyaraaja"),
        "Telugu" to listOf("Sid Sriram", "Devi Sri Prasad", "Thaman S", "Armaan Malik", "M.M. Keeravani", "Mangli", "Anurag Kulkarni"),
        "Bengali" to listOf("Anupam Roy", "Arijit Singh", "Shreya Ghoshal", "Rupam Islam", "Nachiketa", "Shaan", "Iman Chakraborty"),
        "Malayalam" to listOf("K.S. Chithra", "Vineeth Sreenivasan", "Sushin Shyam", "K.J. Yesudas", "Vidyasagar", "Shaan Rahman"),
        "Kannada" to listOf("Vijay Prakash", "Sanjith Hegde", "Arjun Janya", "Rajesh Krishnan", "Sonu Nigam", "Shreya Ghoshal"),
        "English" to listOf("Taylor Swift", "The Weeknd", "Ed Sheeran", "Billie Eilish", "Dua Lipa", "Coldplay", "Imagine Dragons", "Justin Bieber", "Drake", "Bruno Mars"),
        "Haryanvi" to listOf("Masoom Sharma", "Sapna Choudhary", "Raju Punjabi", "Diler Kharkiya", "Amanraj Gill"),
        "Bhojpuri" to listOf("Pawan Singh", "Khesari Lal Yadav", "Ritesh Pandey", "Shilpi Raj", "Neelkamal Singh"),
        "Rajasthani" to listOf("Mame Khan", "Swaroop Khan", "Raju Rawal", "Kailash Kher"),
        "Urdu" to listOf("Atif Aslam", "Rahat Fateh Ali Khan", "Nusrat Fateh Ali Khan", "Ali Zafar", "Abida Parveen"),
        "Odia" to listOf("Humane Sagar", "Asima Panda", "Ira Mohanty"),
        "Assamese" to listOf("Zubeen Garg", "Papon", "Neel Akash"),
        "Nepali" to listOf("Narayan Gopal", "Sajjan Raj Vaidya", "Bipul Chettri"),
        "Korean" to listOf("BTS", "BLACKPINK", "Stray Kids", "NewJeans", "TWICE"),
        "Spanish" to listOf("Bad Bunny", "Shakira", "J Balvin", "Karol G", "Rosalía"),
        "Arabic" to listOf("Amr Diab", "Nancy Ajram", "Mohamed Ramadan"),
    )

    /** The language a known singer mostly sings in (their first listed language), or null. */
    fun languageOf(artist: String): String? {
        val a = artist.lowercase()
        if (a.isBlank()) return null
        return ARTISTS_BY_LANGUAGE.entries.firstOrNull { (_, names) -> names.any { n -> a.contains(n.lowercase()) } }?.key
    }

    /** Every singer the app knows by name (all languages). */
    val ALL_ARTISTS: List<String> get() = ARTISTS_BY_LANGUAGE.values.flatten().distinct()

    /** Singers to offer for the chosen languages (popular Hindi singers when none). */
    fun artistsFor(languages: List<String>): List<String> =
        (languages.ifEmpty { listOf("Hindi") }.flatMap { ARTISTS_BY_LANGUAGE[it].orEmpty() } + ARTISTS_BY_LANGUAGE.getValue("Hindi"))
            .distinct()
            .take(40)

    private val VIBE_WORDS = mapOf(
        "Romantic" to "romantic", "Party" to "party", "Chill" to "chill lofi", "Sad" to "sad",
        "Sufi" to "sufi", "Devotional" to "bhakti", "Hip-Hop" to "hip hop", "Indie" to "indie",
        "Retro" to "90s retro", "Workout" to "workout", "Ghazal" to "ghazal", "Classical" to "classical",
        "EDM" to "edm remix", "Garba" to "garba", "Bollywood" to "bollywood", "Pop" to "pop", "Rap" to "rap",
        "Rock" to "rock", "Metal" to "metal", "Lo-fi" to "lofi", "R&B" to "r&b", "Qawwali" to "qawwali",
        "Carnatic" to "carnatic", "Folk" to "folk", "Bhangra" to "bhangra", "Bhajan" to "bhajan", "Jazz" to "jazz",
        "Instrumental" to "instrumental", "Acoustic" to "acoustic", "Unplugged" to "unplugged", "K-Pop" to "kpop",
        "Latin" to "latin", "Soundtracks" to "movie soundtrack", "Remixes" to "remix", "Happy" to "happy",
        "Motivation" to "motivational", "Focus" to "focus study", "Sleep" to "sleep relaxing", "Road trip" to "road trip",
        "Rain" to "rain monsoon", "Wedding" to "wedding", "Dance" to "dance", "Heartbreak" to "heartbreak",
        "80s" to "80s", "90s" to "90s", "2000s" to "2000s", "Latest hits" to "latest hit", "Kids" to "kids",
    )

    private val year: Int get() = java.time.LocalDate.now().year

    /** Home rows for this listener, most personal first. */
    fun shelves(profile: TasteProfile): List<IndiaCatalog.Shelf> {
        if (profile.isEmpty) return IndiaCatalog.SHELVES
        val lang = profile.mainLanguage
        val l = lang.lowercase()
        val out = mutableListOf<IndiaCatalog.Shelf>()
        out += IndiaCatalog.Shelf("new", "New $lang releases", "new $l songs $year", videos = true)
        profile.vibes.take(4).forEach { v ->
            val word = VIBE_WORDS[v] ?: v.lowercase()
            out += IndiaCatalog.Shelf("vibe_${key(v)}", "$v · $lang", "$word $l songs")
        }
        profile.artists.take(5).forEach { a ->
            out += IndiaCatalog.Shelf("artist_${key(a)}", "$a essentials", a)
        }
        profile.languages.take(4).forEach { other ->
            out += IndiaCatalog.Shelf("lang_${key(other)}", "Top ${other} hits", "${other.lowercase()} hit songs $year")
        }
        out += IndiaCatalog.Shelf("retro", "$lang classics", "old $l songs classics")
        // Fill up with general rows so the home screen never feels empty.
        out += IndiaCatalog.SHELVES.filter { s -> out.none { it.key == s.key } }.take((10 - out.size).coerceAtLeast(2))
        return out.distinctBy { it.key }
    }

    /** A mood chip's search, in the listener's main language. */
    fun moodQuery(label: String, profile: TasteProfile): String {
        val base = IndiaCatalog.MOODS[label] ?: label
        val lang = profile.mainLanguage.lowercase()
        return if (lang == "hindi" || profile.isEmpty) base else base.replace("hindi", lang).let { if (lang in it) it else "$it $lang" }
    }

    /** Suggestions shown under the search box. */
    fun quickSearches(profile: TasteProfile): List<String> =
        if (profile.isEmpty) IndiaCatalog.QUICK_SEARCHES
        // Artists show as round photos on the search page; these chips are moods and languages.
        else (profile.vibes.take(3).map { "$it ${profile.mainLanguage}" } + profile.languages.take(3).map { "$it hits $year" } +
            listOf("Top hits $year")).distinct()

    private fun key(s: String) = s.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
}
