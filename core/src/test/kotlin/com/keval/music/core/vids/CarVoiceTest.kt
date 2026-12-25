package com.keval.music.core.vids

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CarVoiceTest {
    private fun ask(s: String) = CarVoice.ask(s, "Duet")
    private fun act(s: String, playing: Boolean = true) = CarVoice.act(s, "Duet", playing)
    private fun search(vararg said: String, find: String) = said.forEach { assertEquals(CarAsk.Search(find), ask(it), it) }

    @Test fun english() {
        search("play Kesariya on Vidzy", "Hey Google, play Kesariya on vid zee", "please play Kesariya", "play Kesariya on Vidzy", "play Kesariya on vid z", "play Kesariya on video zee", "play Kesariya on Unskip", "Kesariya on YouTube", "On Vidzy play Kesariya", find = "Kesariya")
        listOf("", "Vidzy", "open Vidzy", "play Vidzy", "play some music", "play music on Vidzy", "play something").forEach { assertEquals(CarAsk.Anything, ask(it), it) }
        assertEquals(CarAsk.Liked, ask("play my liked videos on Vidzy"))
        assertEquals(CarAsk.Later, ask("play my watch later"))
        assertEquals(CarAsk.Latest("coke studio"), ask("play the latest video from Coke Studio"))
        assertEquals(CarAsk.Playlist("road trip"), ask("play my road trip playlist"))
        // Words that only look like the ones taken off.
        search("play videos on yoga", find = "videos on yoga"); search("play Vidya vox", find = "Vidya vox"); search("vidzy par video dikhao yoga", find = "video dikhao yoga")
        search("play Baby on board", find = "Baby on board"); search("play Skip to my Lou", find = "Skip to my Lou"); search("play Chaiyya Chaiyya", find = "Chaiyya Chaiyya")
        search("play Main Tenu Samjhawan Ki", find = "Main Tenu Samjhawan Ki"); search("play Dil Se Re", find = "Dil Se Re"); search("play Na Na Na Na", find = "Na Na Na Na")
    }

    @Test fun hindiInEnglishLetters() {
        search("Kesariya chalao", "Vidzy par Kesariya chalao", "Kesariya chalao Vidzy par", "Vidzy pe Kesariya baja do", "Kesariya play karo", "Kesariya laga do yaar", "Hey Google Vidzy par Kesariya bajao", "chalao Kesariya", "Kesariya chalao na", "mujhe Kesariya sunao", "YouTube par Kesariya chala do", "zara Kesariya bajaiye", find = "Kesariya")
        search("Arijit Singh ke gaane chalao", find = "Arijit Singh ke gaane")
        listOf("gaana bajao", "koi accha sa gaana chalao", "kuch gaane laga do", "kuch chalao", "Vidzy chalao", "gaane chalao").forEach { assertEquals(CarAsk.Anything, ask(it), it) }
        assertEquals(CarAsk.Liked, ask("mere liked videos chalao"))
        assertEquals(CarAsk.History, ask("meri history chalao"))
        assertEquals(CarAsk.Playlist("road trip"), ask("road trip wali playlist chalao"))
        assertEquals(CarAsk.Latest("bb ki vines"), ask("BB Ki Vines ka naya video lagao"))
    }

    @Test fun hindi() {
        search("केसरिया चलाओ", "विडज़ी पर केसरिया चलाओ", "विड्ज़ी पर केसरिया चलाओ", "वीडजी पर केसरिया चलाओ", "अनस्किप पर केसरिया चलाओ", "केसरिया बजा दो", "केसरिया प्ले करो", "मुझे केसरिया सुनाओ", "ओके गूगल विड ज़ी पर केसरिया लगाओ", "यूट्यूब पर केसरिया चला दीजिए।", find = "केसरिया")
        search("अरिजीत सिंह के गाने बजाओ", find = "अरिजीत सिंह के गाने")
        listOf("गाना बजाओ", "कोई अच्छा सा गाना चलाओ", "कुछ गाने लगा दो", "विडज़ी चलाओ").forEach { assertEquals(CarAsk.Anything, ask(it), it) }
        assertEquals(CarAsk.Playlist("पुराने गाने"), ask("मेरी पुराने गाने प्लेलिस्ट चलाओ"), "vowel signs stay")
        assertEquals(CarAsk.Liked, ask("मेरी पसंद के गाने चलाओ"))
        assertFalse(CarVoice.same("कल", "काला"))
        assertTrue(CarVoice.same("पुराने गाने", "पुराने  गाने"))
    }

    @Test fun commandsWhileSomethingPlays() {
        fun all(want: VoiceAct, vararg said: String) = said.forEach { assertEquals(want, act(it), it) }
        all(VoiceAct.Pause, "pause", "Stop", "pause the video", "stop this song", "ruko", "roko", "gaana band karo", "video rok do", "रुको", "बंद करो", "वीडियो रोक दो", "pause karo")
        all(VoiceAct.Resume, "resume", "play", "continue", "keep playing", "chalao", "video chalao", "चलाओ", "chalu karo")
        all(VoiceAct.Next, "next", "next video", "skip", "skip this song", "play the next video", "agla", "agla gaana chalao", "agla video", "next karo", "gaana badlo", "अगला गाना बजाओ", "अगला", "गाना बदलो", "नेक्स्ट", "Vidzy par agla gaana")
        all(VoiceAct.Previous, "previous", "previous video", "go back to the previous song", "pichla gaana chalao", "पिछला वीडियो चलाओ")
        all(VoiceAct.Restart, "start over", "play it again", "from the beginning", "phir se chalao", "शुरू से चलाओ", "dobara chalao")
        all(VoiceAct.Seek(1, 30), "skip 30 seconds", "go forward 30 seconds", "30 second aage", "tees second aage karo", "तीस सेकंड आगे करो", "skip ahead 30 seconds", "forward 30s")
        all(VoiceAct.Seek(-1, 10), "go back 10 seconds", "rewind 10 seconds", "das second peeche karo", "10 सेकंड पीछे", "दस सेकंड पीछे करो")
        all(VoiceAct.Seek(1, 120), "do minute aage", "2 minutes ahead", "दो मिनट आगे", "skip two minutes")
        all(VoiceAct.Seek(-1, 60), "go back a minute", "1 minute peeche")
        all(VoiceAct.Seek(1, 0), "fast forward", "aage karo", "आगे बढ़ाओ")
        all(VoiceAct.Seek(-1, 0), "rewind", "peeche karo", "go back")
        // The same words with nothing open are something to look for.
        assertEquals(VoiceAct.Look("next"), act("next", playing = false))
        assertEquals(VoiceAct.Look("Forward Forward song"), act("Forward Forward song"))
        assertEquals(VoiceAct.Look("Back to the future 3"), act("Back to the future 3"))
    }

    @Test fun playOpenOrLook() {
        assertEquals(VoiceAct.Play(CarAsk.Search("Kesariya")), act("play Kesariya"))
        assertEquals(VoiceAct.Play(CarAsk.Search("केसरिया")), act("केसरिया चलाओ", playing = false))
        assertEquals(VoiceAct.Play(CarAsk.Liked), act("play my liked videos"))
        assertEquals(VoiceAct.Play(CarAsk.Later), act("play watch later"))
        assertEquals(VoiceAct.Play(CarAsk.Anything), act("play some music", playing = false))
        assertEquals(VoiceAct.Open(CarAsk.History), act("open my history"))
        assertEquals(VoiceAct.Open(CarAsk.Liked), act("mere liked videos dikhao"))
        assertEquals(VoiceAct.Open(CarAsk.Later), act("watch later"))
        assertEquals(VoiceAct.Look("Kesariya"), act("Kesariya"))
        assertEquals(VoiceAct.Look("paneer recipe"), act("paneer recipe dikhao"))
        assertEquals(VoiceAct.Look("paneer recipe"), act("search for paneer recipe"))
        assertEquals(VoiceAct.Look("paneer recipe"), act("show me paneer recipe"))
        assertEquals(VoiceAct.Look("पनीर रेसिपी"), act("पनीर रेसिपी ढूंढो"))
    }

    /** The owner's own words, and the ways a recogniser writes the app's name. */
    @Test fun kalHoNaHo() {
        val song = "kal ho na ho"
        listOf("Duet", "duet", "Duets", "du et", "the Duet app", "ड्यूएट", "डुएट", "Vidzy", "Vidzee", "vidzee", "Unskip", "vid zee", "vidzi", "vid zy", "vid gee", "vidzy", "vid z", "vidz", "video z", "widzee", "vizzy", "vizee", "vizi", "vitzi", "vidsy", "vidsee", "with z", "weed z", "the Vidzy app", "Vidzy app", "vidzy application", "विडज़ी", "विडज़ी ऐप").forEach { name ->
            search("play $song in $name", "play $song on $name", "Okay Google, play $song on $name", "$song chalao $name par", "$name par $song chalao", find = song)
        }
        search("play Kal Ho Naa Ho", "Vidzy, play Kal Ho Naa Ho", "Vidzy play Kal Ho Naa Ho", "ask Vidzy to play Kal Ho Naa Ho", "tell Vidzy to play Kal Ho Naa Ho", "open Vidzy and play Kal Ho Naa Ho", "can you please play Kal Ho Naa Ho on Vidzy", "I want to listen to Kal Ho Naa Ho on Vidzy", find = "Kal Ho Naa Ho")
        search("कल हो ना हो चलाओ", "विडज़ी पर कल हो ना हो चलाओ", "कल हो ना हो प्ले करो", find = "कल हो ना हो")
        // "Do it" is what a recogniser often makes of the name; as a song it stays one.
        search("play $song on do it", "$song chalao do it par", "do it par $song chalao", "Duet, play $song", "open Duet and play $song", "ask Duet to play $song", find = song)
        search("play Do It", find = "Do It"); search("play Just Do It", find = "Just Do It"); search("play Kishore Lata duet songs", find = "Kishore Lata duet songs")
        search("play Lip Kissing Busy", find = "Lip Kissing Busy"); search("play dance with me", find = "dance with me"); search("play Weeds on the app", find = "Weeds on the app")
    }

    @Test fun whatItSaysBack() {
        fun back(s: String) = CarVoice.reply(ask(s), "Duet")
        assertEquals("Okay, playing kal ho na ho on Duet", back("play kal ho na ho in vidzy"))
        assertEquals("Okay, playing your liked videos on Duet", back("play my liked videos"))
        assertEquals("Okay, playing your road trip playlist on Duet", back("play my road trip playlist"))
        assertEquals("Okay, playing the latest from coke studio on Duet", back("play the latest video from Coke Studio"))
        assertEquals("Okay, playing on Duet", back("play some music"))
    }
}
