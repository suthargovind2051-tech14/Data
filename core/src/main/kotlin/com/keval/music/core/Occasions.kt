package com.keval.music.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.MonthDay
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/**
 * Festivals and seasons in India, so Home can offer the right music at the right time: Garba
 * songs during Navratri, Diwali songs in the week before Diwali, rain songs in the monsoon,
 * shaadi songs in wedding season.
 *
 * Festivals that follow the lunar calendar have their dates listed per year. Each one shows for
 * a few days around its date, so a day's difference in a calendar never matters.
 */
object Occasions {
    data class Occasion(
        val key: String,
        val name: String,
        val emoji: String,
        /** "Diwali in 3 days", "Happy Holi!", "Monsoon is here". */
        val tagline: String,
        /** YouTube Music search for the row. */
        val query: String,
        /** Card colours (ARGB). */
        val from: Long,
        val to: Long,
        /** Days until the festival (0 = today, negative = it was N days ago); null for seasons. */
        val daysAway: Int? = null,
    ) {
        val shelf: IndiaCatalog.Shelf get() = IndiaCatalog.Shelf("occ_$key", name, query)
    }

    private class Festival(
        val key: String,
        val name: String,
        val emoji: String,
        val query: String,
        val from: Long,
        val to: Long,
        /** Shown from this many days before the date... */
        val before: Int,
        /** ...until this many days after. */
        val after: Int,
        val dates: (Int) -> LocalDate?,
    )

    private fun on(vararg ymd: String): (Int) -> LocalDate? {
        val byYear = ymd.map { LocalDate.parse(it) }.associateBy { it.year }
        return { year -> byYear[year] }
    }

    private fun every(month: Int, day: Int): (Int) -> LocalDate? = { year -> MonthDay.of(month, day).atYear(year) }

    private val FESTIVALS = listOf(
        Festival(
            "diwali", "Diwali", "🪔", "diwali songs hindi", 0xFFFFB547, 0xFFB45309, before = 12, after = 2,
            dates = on("2025-10-20", "2026-11-08", "2027-10-29", "2028-10-17"),
        ),
        Festival(
            "holi", "Holi", "🎨", "holi songs hindi", 0xFFFF4D9D, 0xFF7C3AED, before = 7, after = 1,
            dates = on("2025-03-14", "2026-03-04", "2027-03-22", "2028-03-11"),
        ),
        // Navratri runs nine nights up to Dussehra; the date here is its first day.
        Festival(
            "navratri", "Navratri Garba", "💃", "navratri garba songs", 0xFFFF5470, 0xFFFFB547, before = 3, after = 9,
            dates = on("2025-09-22", "2026-10-11", "2027-09-30", "2028-09-19"),
        ),
        Festival(
            "dussehra", "Dussehra", "🏹", "dussehra songs hindi", 0xFFFFB547, 0xFFDC2626, before = 1, after = 0,
            dates = on("2025-10-02", "2026-10-20", "2027-10-09", "2028-09-27"),
        ),
        Festival(
            "karvachauth", "Karva Chauth", "🌙", "karva chauth songs hindi", 0xFFF472B6, 0xFF9F1239, before = 3, after = 0,
            dates = on("2025-10-10", "2026-10-29", "2027-10-18"),
        ),
        Festival(
            "ganesh", "Ganesh Chaturthi", "🐘", "ganpati bappa songs", 0xFFFFB547, 0xFFEA580C, before = 3, after = 10,
            dates = on("2025-08-27", "2026-09-14", "2027-09-04", "2028-08-23"),
        ),
        Festival(
            "janmashtami", "Janmashtami", "🦚", "krishna bhajan janmashtami songs", 0xFF38BDF8, 0xFF1E3A8A, before = 3, after = 1,
            dates = on("2025-08-16", "2026-09-04", "2027-08-25", "2028-08-13"),
        ),
        Festival(
            "rakhi", "Raksha Bandhan", "🧵", "raksha bandhan songs hindi", 0xFFFB7185, 0xFFBE123C, before = 5, after = 1,
            dates = on("2025-08-09", "2026-08-28", "2027-08-17", "2028-08-05"),
        ),
        Festival(
            "eid", "Eid", "🌙", "eid mubarak songs", 0xFF34D399, 0xFF065F46, before = 4, after = 2,
            dates = on("2025-03-31", "2026-03-20", "2027-03-10", "2028-02-27"),
        ),
        Festival(
            "bakrid", "Eid al-Adha", "🌙", "eid mubarak qawwali songs", 0xFF34D399, 0xFF065F46, before = 3, after = 2,
            dates = on("2025-06-07", "2026-05-27", "2027-05-17", "2028-05-05"),
        ),
        Festival(
            "gurpurab", "Guru Nanak Jayanti", "🙏", "gurbani shabad kirtan", 0xFFFFB547, 0xFF1D4ED8, before = 2, after = 1,
            dates = on("2025-11-05", "2026-11-24", "2027-11-14"),
        ),
        Festival("lohri", "Lohri", "🔥", "lohri songs punjabi", 0xFFFF7A1A, 0xFFB91C1C, before = 3, after = 0, dates = every(1, 13)),
        Festival("sankranti", "Makar Sankranti", "🪁", "makar sankranti uttarayan songs", 0xFFFFB547, 0xFF0EA5E9, before = 2, after = 1, dates = every(1, 14)),
        Festival("republic", "Republic Day", "🇮🇳", "desh bhakti songs", 0xFFFF9933, 0xFF138808, before = 3, after = 0, dates = every(1, 26)),
        Festival("independence", "Independence Day", "🇮🇳", "desh bhakti songs", 0xFFFF9933, 0xFF138808, before = 3, after = 0, dates = every(8, 15)),
        Festival("valentine", "Valentine's week", "❤️", "romantic love songs hindi", 0xFFFF4D9D, 0xFF9F1239, before = 7, after = 0, dates = every(2, 14)),
        Festival("baisakhi", "Baisakhi", "🌾", "baisakhi bhangra songs punjabi", 0xFFFFB547, 0xFF15803D, before = 3, after = 0, dates = every(4, 13)),
        Festival("christmas", "Christmas", "🎄", "christmas songs", 0xFF34D399, 0xFFB91C1C, before = 7, after = 1, dates = every(12, 25)),
        Festival("newyear", "New Year party", "🎉", "new year party songs hindi", 0xFFA78BFA, 0xFF1E1B4B, before = 5, after = 1, dates = every(12, 31)),
        Festival(
            "friendship", "Friendship Day", "🤝", "dosti friendship songs hindi", 0xFF22D3EE, 0xFF0F766E, before = 3, after = 0,
            dates = { year -> LocalDate.of(year, 8, 1).with(TemporalAdjusters.firstInMonth(DayOfWeek.SUNDAY)) },
        ),
    )

    /** What's on [date]: festivals (soonest first), then wedding season, then the season. At most [max]. */
    fun active(date: LocalDate, profile: TasteProfile = TasteProfile(), max: Int = 3): List<Occasion> {
        val bengali = profile.mainLanguage.equals("Bengali", ignoreCase = true)
        val tamil = profile.mainLanguage.equals("Tamil", ignoreCase = true)
        val festivals = FESTIVALS.mapNotNull { f ->
            // The date this year, or last/next year's (for windows that cross New Year).
            val day = listOf(date.year, date.year + 1, date.year - 1).mapNotNull(f.dates).firstOrNull { d ->
                val away = ChronoUnit.DAYS.between(date, d)
                away in -f.after.toLong()..f.before.toLong()
            } ?: return@mapNotNull null
            val away = ChronoUnit.DAYS.between(date, day).toInt()
            // Bengali listeners celebrate Durga Puja in the Navratri days; Tamil listeners Pongal.
            val (name, emoji, query) = when {
                f.key == "navratri" && bengali -> Triple("Durga Puja", "🪷", "durga puja songs bengali")
                f.key == "sankranti" && tamil -> Triple("Pongal", "🌾", "pongal songs tamil")
                else -> Triple(f.name, f.emoji, localise(f.query, profile))
            }
            Occasion(f.key, name, emoji, tagline(name, away, f.key), query, f.from, f.to, away)
        }.sortedBy { kotlin.math.abs(it.daysAway ?: 0) }
        return (festivals + listOfNotNull(wedding(date, profile)) + season(date, profile)).distinctBy { it.query }.take(max)
    }

    /** Home rows for what's on today. */
    fun shelves(date: LocalDate, profile: TasteProfile): List<IndiaCatalog.Shelf> = active(date, profile).map { it.shelf }

    private fun tagline(name: String, away: Int, key: String): String = when {
        key == "navratri" && away <= 0 -> "Day ${1 - away} of the nine nights"
        key == "valentine" && away > 0 -> "Love is in the air"
        away > 1 -> "$name in $away days"
        away == 1 -> "$name is tomorrow"
        away == 0 -> "Happy $name!"
        else -> "Still celebrating $name"
    }

    private fun wedding(date: LocalDate, profile: TasteProfile): Occasion? {
        val md = MonthDay.from(date)
        val on = md >= MonthDay.of(11, 15) || md <= MonthDay.of(2, 28) || (md >= MonthDay.of(4, 15) && md <= MonthDay.of(5, 31))
        return if (!on) null else Occasion(
            "shaadi", "Shaadi season", "💍", "Sangeet, mehendi and baraat bangers",
            localise("wedding sangeet dance songs hindi", profile), 0xFFF472B6, 0xFF7E22CE,
        )
    }

    private fun season(date: LocalDate, profile: TasteProfile): Occasion {
        val md = MonthDay.from(date)
        return when {
            md >= MonthDay.of(12, 1) || md <= MonthDay.of(2, 15) -> Occasion(
                "winter", "Winter evenings", "🧣", "Soft songs for cosy nights",
                localise("soft romantic winter songs hindi", profile), 0xFF93C5FD, 0xFF1E3A8A,
            )
            md <= MonthDay.of(3, 31) -> Occasion(
                "spring", "Basant vibes", "🌼", "Feel-good songs for sunny days",
                localise("feel good happy songs hindi", profile), 0xFFFDE047, 0xFF65A30D,
            )
            md <= MonthDay.of(6, 14) -> Occasion(
                "summer", "Summer chill", "☀️", "Cool songs for hot afternoons",
                localise("summer chill songs hindi", profile), 0xFFFFB547, 0xFFEA580C,
            )
            md <= MonthDay.of(9, 30) -> Occasion(
                "monsoon", "Barish songs", "🌧️", "Monsoon is here",
                localise("barish rain songs hindi", profile), 0xFF38BDF8, 0xFF1E3A8A,
            )
            else -> Occasion(
                "festive", "Festive season", "✨", "Celebration songs for the festive months",
                localise("festive celebration songs hindi", profile), 0xFFFFB547, 0xFFBE123C,
            )
        }
    }

    /** "… hindi" searches in the listener's main language. */
    private fun localise(query: String, profile: TasteProfile): String {
        if (profile.isEmpty) return query
        val lang = profile.mainLanguage.lowercase()
        return if (lang == "hindi" || !query.endsWith(" hindi")) query else query.removeSuffix("hindi") + lang
    }
}
