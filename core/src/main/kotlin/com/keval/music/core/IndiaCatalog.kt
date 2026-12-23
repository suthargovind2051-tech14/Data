package com.keval.music.core

/** What the home screen, moods and "Browse all" are made of: Indian music first. */
object IndiaCatalog {
    /** A home-screen row. [query] goes to YouTube Music; [videos] searches music videos instead of songs. */
    data class Shelf(val key: String, val title: String, val query: String, val videos: Boolean = false)

    /** Key of the YouTube Charts row (not a search). */
    const val CHART = "chart"

    private val year: Int get() = java.time.LocalDate.now().year

    val SHELVES: List<Shelf>
        get() = listOf(
            Shelf("new", "New releases", "new hindi songs $year", videos = true),
            Shelf("bollywood", "Bollywood hits", "latest bollywood hits"),
            Shelf("punjabi", "Punjabi bangers", "punjabi hits $year"),
            Shelf("romantic", "Romantic Hindi", "romantic hindi songs"),
            Shelf("arijit", "Arijit Singh essentials", "arijit singh"),
            Shelf("lofi", "Hindi lo-fi & chill", "hindi lofi chill"),
            Shelf("party", "Desi party", "bollywood party songs"),
            Shelf("retro", "90s & retro classics", "90s bollywood songs"),
            Shelf("indie", "Indian indie & pop", "indian indie pop songs"),
            Shelf("south", "South hits", "tamil telugu hit songs"),
            Shelf("gujarati", "Gujarati & garba", "gujarati songs garba"),
            Shelf("devotional", "Bhakti", "bhakti songs hindi"),
        )

    /** Mood chips → search. */
    val MOODS = linkedMapOf(
        "Romance" to "romantic hindi songs",
        "Party" to "bollywood party songs",
        "Chill" to "hindi chill songs",
        "Sad" to "sad hindi songs",
        "Workout" to "hindi workout songs",
        "Road trip" to "hindi road trip songs",
        "Sufi" to "sufi songs",
        "Ghazal" to "ghazal",
        "Devotional" to "bhajan",
        "Garba" to "garba songs",
        "Sleep" to "soft hindi songs for sleep",
        "Focus" to "indian instrumental focus",
    )

    /** "Browse all" tiles → search. */
    val GENRES = linkedMapOf(
        "Bollywood" to "bollywood songs",
        "Punjabi" to "punjabi songs",
        "Desi Hip-Hop" to "desi hip hop",
        "Indie" to "indian indie songs",
        "Tamil" to "tamil songs",
        "Telugu" to "telugu songs",
        "Gujarati" to "gujarati songs",
        "Marathi" to "marathi songs",
        "Bengali" to "bengali songs",
        "Malayalam" to "malayalam songs",
        "Kannada" to "kannada songs",
        "Haryanvi" to "haryanvi songs",
        "Bhojpuri" to "bhojpuri songs",
        "Ghazal" to "ghazal",
        "Classical" to "indian classical music",
        "Lo-fi" to "hindi lofi",
    )

    val ARTISTS = listOf(
        "Arijit Singh", "Shreya Ghoshal", "Diljit Dosanjh", "A.R. Rahman", "Pritam", "Atif Aslam",
        "Badshah", "AP Dhillon", "Karan Aujla", "Jubin Nautiyal", "Neha Kakkar", "Sonu Nigam",
        "Kishore Kumar", "Lata Mangeshkar", "Anuv Jain", "Sidhu Moose Wala",
    )

    val QUICK_SEARCHES: List<String>
        get() = listOf("Top hits $year", "Punjabi hits", "Bollywood party", "Lofi Hindi", "90s Bollywood", "Romantic hits", "Sufi", "Garba")
}
