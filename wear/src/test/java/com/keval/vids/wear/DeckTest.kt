package com.keval.vids.wear

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.keval.music.core.watch.Ask
import com.keval.music.core.watch.FileInfo
import com.keval.music.core.watch.FileStream
import com.keval.music.core.watch.PhoneNow
import com.keval.music.core.watch.WatchLists
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream

/** With the phone and without it, with earbuds and without, online and offline. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = FakeWatch::class)
class DeckTest {
    private val app get() = ApplicationProvider.getApplicationContext<FakeWatch>()
    private val deck get() = app.deck
    private val s get() = deck.state.value
    private val l = (0..3).map(::song)
    @Before fun ready() = app.byTheClock()
    @After fun stop() { app.player.release(); app.store.data.value.files.forEach { app.store.remove(it.id) } }

    private fun arrive(n: Int) {
        val o = ByteArrayOutputStream(); FileStream.write(FileInfo(own(n), "Mine $n", "Me", 30, app.sound.length()), ByteArray(0), app.sound.inputStream(), o)
        app.store.arrived(FileStream.read(o.toByteArray().inputStream(), app.store.songs))
    }

    @Test fun theWatchPlaysByItself() {
        deck.open(l[1], l, "Liked songs", true)
        until("it plays") { s.playing }
        assertEquals(Out.WATCH, s.out); assertEquals(l[1].id, s.video?.id); assertEquals(l[2].id, s.next.first().id)
        assertEquals("only what was tapped is asked for", listOf(l[1].id), app.tube.asked.toList())
        deck.toggle(); until("it pauses") { !s.playing }
        deck.toggle(); until("it goes on") { s.playing }
        deck.next(); until("the next one") { s.video?.id == l[2].id && s.playing }
        assertEquals(2, app.tube.asked.size)
        val before = s.now(); deck.seekBy(20_000); until("it jumps") { s.now() >= before + 20_000 }; assertTrue(s.now() < before + 25_000)
        deck.previous(); until("back to its start") { s.now() < 3_000 }; assertEquals(l[2].id, s.video?.id)
        deck.previous(); until("the one before") { s.video?.id == l[1].id && s.playing }
        deck.seekBy(299_000); until("on by itself at the end") { s.video?.id == l[2].id && s.playing }
        deck.repeat(); until("repeat") { s.repeat }
        assertTrue(app.store.data.value.lists.recent.any { it.id == l[2].id })
    }

    @Test fun pausedWhileItStillLoads() {
        deck.open(l[0], l, "", true); until("it plays") { s.playing }
        deck.pick(l[2]); assertTrue("the old one is quiet and the new one loads", !app.player.state.value.playing && app.player.state.value.loading)
        app.player.pause(); until("the screens hear") { !s.playing && !s.loading }; runCatching { until("nothing starts after all", 500) { s.playing } }
        assertFalse("playing", s.playing); assertFalse("loading", s.loading); assertEquals(l[2].id, s.video?.id)
        deck.toggle(); until("now it does") { s.playing && s.video?.id == l[2].id }
    }

    @Test fun shuffledAndBack() {
        val many = (0..20).map(::song)
        deck.open(many[0], many, "", true); until("it plays") { s.playing }
        deck.shuffle(); until("mixed") { s.shuffled == true }
        assertEquals(many.drop(1).map { it.id }.toSet(), s.next.map { it.id }.toSet()); assertTrue(s.next.map { it.id } != many.drop(1).map { it.id })
        deck.shuffle(); until("as it was") { s.shuffled == false }; assertEquals(many.drop(1).map { it.id }, s.next.map { it.id })
    }

    @Test fun theRadioGoesOnAfterOneSong() {
        deck.open(l[0], listOf(l[0]), "", true); until("more songs") { s.next.size == 5 }
        assertEquals(1, app.tunes.radios)
    }

    @Test fun withoutEarbudsItAsksFirst() {
        app.air.buds.value = false
        deck.open(l[0], l, "", true); until("it asks") { deck.trouble.value == Trouble.NO_BUDS }
        assertTrue("nothing is loaded yet", app.tube.asked.isEmpty())
        app.air.buds.value = true; until("it starts once they're in") { s.playing }; assertNull(deck.trouble.value)
        deck.toggle(); until("pause") { !s.playing }; app.air.buds.value = false; until("out") { !s.buds }
        deck.toggle(); assertEquals(Trouble.NO_BUDS, deck.trouble.value)
        deck.useSpeaker(); until("on the speaker") { s.playing }
    }

    @Test fun withoutInternetOnlyYourOwnSongsPlay() {
        arrive(1); arrive(2); app.air.online.value = false
        deck.open(l[0], l, "", true); until("it says so") { deck.trouble.value == Trouble.NO_NET }
        val own = deck.own(); assertEquals(listOf("Mine 2", "Mine 1"), own.map { it.title })
        deck.open(own[0], own, "On this watch", true); until("your own plays") { s.playing }
        assertNull(deck.trouble.value); assertTrue(app.tube.asked.isEmpty())
        deck.next(); until("the next of your own") { s.video?.id == own(1) && s.playing }
        assertEquals("no radio for a file", 0, app.tunes.radios)
        runBlocking { assertEquals(Got.No(Trouble.NO_NET), deck.find("anything", false)) }
        assertTrue("your own songs aren't told to YouTube's history", app.store.data.value.owed.isEmpty())
    }

    @Test fun youTubeRefuses() {
        app.tube.refuse = true
        deck.open(l[0], l, "", true); until("it says so") { deck.trouble.value == Trouble.REFUSED }
        assertEquals("one try, not four songs", 1, app.tube.asked.size)
        runBlocking { assertEquals(Got.No(Trouble.REFUSED), deck.find("boats", true)) }
        deck.leaveTrouble(); assertNull(deck.trouble.value)
    }

    @Test fun oneThatDoesntPlayMakesWay() {
        app.tube.broken += l[0].id
        deck.open(l[0], l, "", true)
        until("the next plays") { s.playing && s.video?.id == l[1].id }
    }

    @Test fun thePhonePlaysAndTheWatchSteers() {
        app.phone.near.value = true
        app.phone.now.value = PhoneNow(song(3), song = true, playing = true, posMs = 50_000, durMs = 240_000, volume = 5, next = listOf(song(4)))
        until("the watch shows it") { s.out == Out.PHONE && s.playing }
        assertTrue(s.now() in 50_000..58_000); assertEquals(5, s.volume)
        deck.toggle(); deck.volume(1); deck.next(); deck.like(); deck.seekBy(-10_000)
        until("asked") { app.phone.asks.size == 5 }
        assertEquals(listOf(Ask.PAUSE, Ask.VOLUME, Ask.NEXT, Ask.LIKE, Ask.SEEK_BY), app.phone.asks.map { it.what })
        assertFalse(s.playing); assertEquals(6, s.volume); assertTrue(s.liked); assertTrue("the watch itself stays quiet", app.tube.asked.isEmpty())
    }

    @Test fun itMovesOverAtTheSameSecond() {
        app.phone.near.value = true
        app.phone.now.value = PhoneNow(song(3), song = true, playing = true, posMs = 12_000, durMs = 240_000, next = listOf(song(4)))
        until("on the phone") { s.out == Out.PHONE && s.playing }
        deck.moveTo(Out.WATCH); until("on the watch") { s.out == Out.WATCH && s.playing }
        assertTrue("from there: ${s.now()}", s.now() >= 12_000); assertEquals(Ask.PAUSE, app.phone.asks.last().what); assertEquals(song(4).id, s.next.first().id)
        app.phone.now.value = PhoneNow(song(3), song = true, playing = false, posMs = 12_500)
        deck.moveTo(Out.PHONE); until("asked") { app.phone.asks.last().what == Ask.OPEN }
        val a = app.phone.asks.last(); assertEquals(song(3).id, a.video?.id); assertTrue(a.number >= 12_000); assertEquals(listOf(song(3).id, song(4).id), a.list.take(2).map { it.id }); assertTrue(a.song)
        until("quiet here") { !app.player.state.value.playing }
    }

    @Test fun thePhoneGoesAwayAndTheWatchGoesOn() {
        app.phone.near.value = true
        app.phone.now.value = PhoneNow(song(3), song = true, playing = true, posMs = 15_000, durMs = 240_000)
        until("on the phone") { s.out == Out.PHONE }
        app.phone.near.value = false; app.phone.now.value = null
        until("it asks") { deck.trouble.value == Trouble.AWAY }
        deck.playHere(); until("it goes on here") { s.playing && s.out == Out.WATCH }
        assertTrue(s.now() >= 15_000); assertEquals(song(3).id, s.video?.id)
    }

    @Test fun likesAndHistoryWaitForThePhone() {
        deck.open(l[0], l, "", true); until("it plays") { s.playing }
        deck.toggle(); until("pause") { !s.playing && !s.loading }; val v = s.video!!
        deck.like(); until("liked") { s.liked }; assertEquals(v.id, app.store.data.value.lists.liked.first().id)
        assertTrue(app.store.data.value.owed.any { it.what == Ask.LIKED }); assertTrue(app.phone.asks.isEmpty())
        app.store.lists(WatchLists(liked = listOf(song(7)), at = 1)); assertTrue("not lost to the phone's older list", app.store.likes(v.id))
        app.phone.near.value = true; until("told") { app.store.data.value.owed.isEmpty() }
        assertTrue(app.phone.asks.any { it.what == Ask.LIKED && it.number == 1L })
    }

    @Test fun aVideoGoesOnWhereYouStopped() {
        app.store.stopped(film(0), 14_000, 760_000)
        deck.open(film(0), listOf(film(0)), "", false); until("it plays") { s.playing }
        assertFalse(s.song); assertTrue("${s.now()}", s.now() >= 14_000); assertEquals("Wi-Fi is asked for", 1, app.air.wifi)
        deck.next(); until("what YouTube suggests") { s.video?.id == film(8).id }
    }

    @Test fun everythingIsStillThereAfterwards() {
        arrive(3); app.store.like(l[0], true, true); app.store.save()
        val again = Store(app.filesDir)
        assertEquals(listOf(own(3)), again.data.value.files.map { it.id }); assertTrue(again.likes(l[0].id)); assertTrue(again.sound(own(3)).length() > 1_000)
    }

    @Test fun theSleepTimerStopsIt() {
        deck.open(l[0], l, "", true); until("it plays") { s.playing }
        deck.sleep(15); until("set") { s.sleep == "15 minutes" }
        deck.sleep(null); until("off") { s.sleep == "" }
        deck.toggle(); until("pause") { !s.playing && !s.loading }; val v = s.video!!.id
        deck.sleep(0); until("at the end") { s.sleep == "End of song" }
        deck.seekBy(290_000); deck.toggle(); until("it stops there") { !s.playing && s.sleep == "" }; assertEquals("not on to the next", v, s.video?.id)
    }

    @Test fun aVideoPickedOnTheWatchPlaysOnTheWatch() {
        app.phone.near.value = true; app.air.buds.value = false; app.phone.now.value = PhoneNow(song(3), song = true, playing = true, durMs = 240_000); deck.opened(); until("the phone plays") { s.out == Out.PHONE }
        deck.open(film(1), listOf(film(1)), "Watch later", false)
        until("it plays here, without earbuds too") { s.playing && s.out == Out.WATCH && !s.song }
        assertNull(deck.trouble.value); assertTrue(app.phone.asks.none { it.what == Ask.OPEN }); assertTrue("the phone stops", app.phone.asks.any { it.what == Ask.PAUSE })
        app.phone.now.value = PhoneNow(song(3), song = true, playing = false, durMs = 240_000)
        deck.toggle(); until("pause") { !s.playing }; deck.toggle(); until("and on, still without asking") { s.playing }
        deck.closed()
    }

    @Test fun aVideoOnThePhoneComesToTheWatch() {
        app.phone.near.value = true; app.air.buds.value = false
        app.phone.now.value = PhoneNow(film(1), song = false, playing = true, posMs = 33_000, durMs = 760_000); deck.opened()
        until("the phone's video shows") { s.out == Out.PHONE && s.video != null }
        deck.moveTo(Out.WATCH); until("it plays here") { s.playing && s.out == Out.WATCH && s.now() >= 33_000 }
        deck.closed()
    }

    /** The tests have no picture, as a watch that can't show one: it must not go on with only the sound. */
    @Test fun soundWithoutAPictureIsNotAVideo() {
        deck.open(film(1), listOf(film(1), film(2)), "", false); until("the sound") { s.playing }
        assertFalse(s.pictured)
        until("it says so", 40_000) { deck.trouble.value == Trouble.FAILED }
        assertEquals("Sound but no picture", deck.why); assertEquals("not another video instead", film(1).id, s.video?.id)
        assertEquals("three tries and no more", 3, app.tube.asked.size); assertEquals(2, app.tube.long.size); assertFalse(s.playing)
    }

    @Test fun aSmallerPictureComesAfterOneThatDoesntShow() {
        val v = { h: Int -> com.keval.music.core.VideoSource(h, 30, "u$h", "video/mp4", "avc1", false, 0) }
        val w = app.tube.links("x").copy(sources = listOf(v(1080), v(480), v(360), v(240)))
        assertEquals(360, Streams.picture(w)?.height); assertEquals(240, Streams.picture(w, 360)?.height); assertEquals("never none", 360, Streams.picture(w, 100)?.height)
    }

    @Test fun musicOpensOnTheLastSong() {
        app.store.lists(WatchLists(recent = listOf(song(4), song(5)), at = 1))
        assertTrue(deck.music()); until("it shows") { s.video?.id == song(4).id }
        assertFalse(s.playing); assertTrue("nothing is asked yet", app.tube.asked.isEmpty()); assertEquals(song(5).id, s.next.first().id)
        deck.toggle(); until("play") { s.playing && s.video?.id == song(4).id }
        deck.open(l[1], l, "Liked songs", true); until("another") { s.playing && s.video?.id == l[1].id }
        deck.seekBy(40_000); until("some way in") { s.now() > 40_000 }; deck.toggle(); until("pause") { !s.playing }
        app.store.save()
        // The app is started again.
        val again = Store(app.filesDir).data.value.last!!
        assertEquals(l[1].id, again.video.id); assertTrue(again.posMs > 40_000); assertEquals(l[2].id, again.list[1].id)
        app.store.lists(WatchLists(recent = listOf(song(6)), at = 2)); assertNull("the phone played something since", app.store.data.value.last.takeIf { app.store.data.value.owed.isEmpty() })
    }

    @Test fun theLastSongGoesOnWhereItWas() {
        app.store.last(LastSong(song(3), listOf(song(3), song(4)), "Recent", 60_000, 240_000))
        assertTrue(deck.music()); until("it shows") { s.video?.id == song(3).id }; assertEquals(60_000, s.now())
        deck.toggle(); until("on from there") { s.playing && s.now() >= 60_000 }
        deck.toggle(); until("pause") { !s.playing }
        app.phone.near.value = true; app.air.buds.value = false; deck.opened()
        deck.closed()
    }

    @Test fun nothingPlayedYetOpensTheLists() { assertFalse(deck.music()) }

    @Test fun aTvThatIsSwitchedOffGivesTheWatchBack() {
        var code: String? = null; val keys = HashMap<String, ByteArray>()
        val k = object : com.keval.music.core.tv.Keys { override val id = "tv-0000001"; override val name = "TV"; override fun get(id: String) = keys[id]; override fun put(id: String, name: String, key: ByteArray) { keys[id] = key }; override fun forget(id: String) { keys.remove(id) } }
        val end = com.keval.music.core.tv.TvEnd(k, { c, _ -> if (c != null) code = c }) { }
        deck.toTv(FoundTv("TV", "127.0.0.1", end.port)); until("the code") { code != null && deck.tv.state.value is Tv.State.Code }; deck.tv.typed(code!!)
        until("on") { s.out == Out.TV }; assertEquals("TV", deck.tv.last)
        // Known now: no code the second time.
        code = null; deck.leaveTv(); until("off") { s.out == Out.WATCH }; deck.toTv(FoundTv("TV", "127.0.0.1", end.port)); until("on again") { s.out == Out.TV }; assertNull(code)
        end.close(); until("gone", 15_000) { s.out == Out.WATCH && deck.tv.state.value is Tv.State.Failed }
        deck.open(film(1), listOf(film(1)), "", false); until("it plays here") { s.playing && s.out == Out.WATCH }
    }

    @Test fun theTileAndTheFaceFollow() {
        assertNull(deck.glanceNow().video); assertFalse(deck.resume())
        app.store.last(LastSong(song(3), listOf(song(3), song(4)), "Recent", 60_000, 240_000))
        val g = deck.glanceNow(); assertEquals(song(3).id, g.video?.id); assertFalse(g.playing)
        assertTrue(deck.resume()); until("it goes on from there") { s.playing && s.video?.id == song(3).id && s.now() >= 60_000 }
        assertTrue(deck.glanceNow().playing); assertTrue("nothing happens twice", deck.resume())
        val c = androidx.wear.watchface.complications.data.ComplicationType.SHORT_TEXT
        for (t in listOf(c, androidx.wear.watchface.complications.data.ComplicationType.LONG_TEXT, androidx.wear.watchface.complications.data.ComplicationType.SMALL_IMAGE, androidx.wear.watchface.complications.data.ComplicationType.MONOCHROMATIC_IMAGE))
            assertEquals(t, SongOnFace.data(app, t, deck.glanceNow(), null)?.type)
        assertEquals("Night", SongOnFace.short("Nightly".take(5) + " Busses")); assertEquals("My song", SongOnFace.short("My song is long")); assertEquals("Kolave…", SongOnFace.short("Kolaveri Di")); assertEquals("", SongOnFace.short(""))
    }

    @Test fun theTileSaysWhatItsButtonDoes() {
        app.store.lists(WatchLists(liked = listOf(song(1)), recent = listOf(song(2)), at = 1))
        val empty = MusicTile.tile("p", Glance(null, false, ""), false, false).toString(); assertTrue(empty.isNotEmpty())
        val rested = MusicTile.tile("p", deck.glanceNow(), true, true).toString(); assertTrue("MainActivity" in rested && "Slow Train Home" in rested && "Liked" in rested && "Your mix" in rested)
        deck.resume(); until("playing") { s.playing }
        val on = MusicTile.tile("p", deck.glanceNow(), true, true).toString(); assertTrue("Pause" in on)
    }

    @Test fun aSongPickedOnTheWatchStartsOnTheWatchToo() {
        app.phone.near.value = true; deck.opened()
        deck.open(l[0], l, "Liked songs", true); until("here") { s.playing && s.out == Out.WATCH }
        deck.moveTo(Out.PHONE); until("moved by a tap") { app.phone.asks.lastOrNull()?.what == Ask.OPEN && s.out == Out.PHONE }
        app.phone.now.value = PhoneNow(l[0], song = true, playing = true, durMs = 240_000); until("it plays there") { s.playing }
        deck.open(l[2], l, "Liked songs", true); until("the next pick starts here again") { s.playing && s.out == Out.WATCH && s.video?.id == l[2].id }
        assertEquals("the phone stops", Ask.PAUSE, app.phone.asks.last { it.what != Ask.HEARD }.what)
        deck.closed()
    }

    @Test fun withoutEarbudsThePhoneIsOneTapAway() {
        app.phone.near.value = true; app.air.buds.value = false
        deck.opened(); until("the phone is seen") { s.near }
        deck.open(l[1], l, "Liked songs", true); until("it asks") { deck.trouble.value == Trouble.NO_BUDS }
        deck.phoneInstead(); until("asked") { app.phone.asks.any { it.what == Ask.OPEN } }
        val a = app.phone.asks.last { it.what == Ask.OPEN }; assertEquals(l[1].id, a.video?.id); assertEquals(listOf(l[1].id, l[2].id), a.list.take(2).map { it.id })
        assertNull(deck.trouble.value); until("shown") { s.out == Out.PHONE && s.video?.id == l[1].id }; assertTrue(app.tube.asked.isEmpty()); deck.closed()
    }

    @Test fun theLastSongCanGoOnOnThePhone() {
        app.phone.near.value = true; app.store.last(LastSong(song(3), listOf(song(3), song(4)), "Recent", 60_000, 240_000))
        assertTrue(deck.music()); until("it shows") { s.video?.id == song(3).id }
        deck.moveTo(Out.PHONE); until("asked") { app.phone.asks.any { it.what == Ask.OPEN && it.number == 60_000L && it.video?.id == song(3).id } }
    }
}
