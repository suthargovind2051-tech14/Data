package com.keval.music.core.radio

import com.keval.music.core.radio.TitleClean.Flag
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TitleCleanTest {
    @Test fun findsTheSongInAVideoTitle() {
        assertEquals("Chaleya", TitleClean.name("JAWAN: Chaleya (Hindi) | Shah Rukh Khan | Nayanthara | Atlee | Anirudh"))
        assertEquals("Srivalli", TitleClean.name("Srivalli (Video) | Pushpa | Allu Arjun, Rashmika Mandanna | Javed Ali"))
        assertEquals("Mar Baitha", TitleClean.name("MAR BAITHA (OFFICIAL MUSIC VIDEO): ABHIJEET SRIVASTAVA | OMKAR KAPOOR"))
        assertEquals("Mahiye Jinna Sohna", TitleClean.name("Mahiye Jinna Sohna Official Lyrical Video | Darshan Raval | Lijo George"))
        assertEquals("Tere Sang Yaara", TitleClean.name("Tere Sang Yaara - Rustom | Akshay Kumar & Ileana D'cruz | Arko"))
        assertEquals("Nadaaniyan" to "Akshath", TitleClean.split("Akshath - Nadaaniyan (Official Video)", "Akshath"))
        assertEquals("Counting Stars" to "OneRepublic", TitleClean.split("OneRepublic - Counting Stars", "OneRepublicVEVO"))
        assertEquals("Kesariya" to "", TitleClean.split("Kesariya - Brahmāstra | Ranbir Kapoor | Pritam", "Sony Music India"))
        assertEquals("Hasi", TitleClean.name("Hasi Full Video, Ami Mishra - Hamari Adhuri Kahani | Emraan Hashmi"))
        assertEquals("Tum Hi Ho", TitleClean.name("Tum Hi Ho Song Aashiqui 2 | Music By Mithoon"))
        assertEquals("Manike", TitleClean.name("Manike:Thank God"))
        assertEquals("Jab Tak", TitleClean.name("JAB TAK | Valentine Special"))
    }

    @Test fun singersFromChannels() {
        assertEquals("OneRepublic", TitleClean.artist("OneRepublicVEVO"))
        assertEquals("Arijit Singh", TitleClean.artist("Arijit Singh - Topic"))
        assertEquals("Marin", TitleClean.artist("MarinOfficial"))
        assertEquals("", TitleClean.artist("Baarish Aur Chill"))
        assertEquals("", TitleClean.artist("T-Series"))
        assertEquals("", TitleClean.artist("Indie Music Label"))
        assertEquals("", TitleClean.artist("Non Stop ARIJIT SINGH hits"))
        assertEquals("", TitleClean.artist("Jawan (Official Playlist) Hindi | Shahrukh Khan"))
    }

    @Test fun oneSongOneKey() {
        assertEquals(TitleClean.key("Kesariya"), TitleClean.key("Kesariya (From \"Brahmastra\")"))
        assertEquals(TitleClean.key("Kesariya"), TitleClean.key("Kesariya - Brahmāstra | Ranbir Kapoor | 4K"))
        assertEquals(TitleClean.key("Heeriye"), TitleClean.key("Heeriye (feat. Arijit Singh)"))
    }

    @Test fun tellsVersionsApart() {
        assertTrue(Flag.REMIX in TitleClean.flags("Kesariya (Dance Mix) - Brahmāstra"))
        assertTrue(Flag.MASHUP in TitleClean.flags("Shershaah x Kabir Singh Mashup | SICKVED"))
        assertTrue(Flag.SLOWED in TitleClean.flags("Pehle Bhi Main (Slowed + Reverb)"))
        assertTrue(Flag.COMPILATION in TitleClean.flags("Arijit Singh Nonstop Jukebox | 2 Hours"))
        assertTrue(TitleClean.flags("Tum Hi Ho").isEmpty())
        assertEquals(268L, TitleClean.seconds("4:28"))
        assertEquals(3723L, TitleClean.seconds("1:02:03"))
        assertEquals("devanagari", TitleClean.script("केसरिया तेरा इश्क़ है पिया"))
        assertEquals("latin", TitleClean.script("Kesariya"))
    }
}
