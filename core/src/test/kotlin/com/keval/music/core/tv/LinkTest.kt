package com.keval.music.core.tv

import com.keval.music.core.vids.Video
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LinkTest {
    private class Mem(override val id: String, override val name: String) : Keys {
        val all = ConcurrentHashMap<String, ByteArray>()
        override fun get(id: String) = all[id]
        override fun put(id: String, name: String, key: ByteArray) { all[id] = key }
        override fun forget(id: String) { all.remove(id) }
    }
    private val tvKeys = Mem("tv-0000001", "Living room"); private val phoneKeys = Mem("phone-0001", "My phone")
    private val codes = LinkedBlockingQueue<String>(); private val asks = LinkedBlockingQueue<Ask>(); private val doing = LinkedBlockingQueue<Doing>(); private val gone = LinkedBlockingQueue<Int>()
    private val phones = CopyOnWriteArrayList<Int>(); private var shown: String? = null
    private val tv = TvEnd(tvKeys, { c, _ -> shown = c; c?.let(codes::add) }, { phones += it.size }) { asks += it }
    private val open = ArrayList<AutoCloseable>()
    @AfterTest fun stop() { open.forEach { it.close() }; tv.close() }

    private fun connect(keys: Mem = phoneKeys, port: Int = tv.port, code: () -> String? = { codes.poll(5, TimeUnit.SECONDS) }) =
        PhoneEnd.open("127.0.0.1", port, keys, code, { doing += it }, { gone += 1 }).also { open += it }
    private fun <T> LinkedBlockingQueue<T>.next(): T = assertNotNull(poll(5, TimeUnit.SECONDS))
    private val v = Video("dQw4w9WgXcQ", "A song", "Somebody", thumb = "https://i.ytimg.com/vi/x/hq.jpg")

    @Test fun pairsOnceAndThenKnowsEachOther() {
        val p = connect()
        assertEquals("Living room", p.tvName); assertContentEquals(tvKeys.all["phone-0001"], phoneKeys.all["tv-0000001"]); assertEquals(32, phoneKeys.all["tv-0000001"]!!.size); assertNull(shown, "the code goes away")
        doing.next()
        p.say(Ask(Ask.PLAY, listOf(v), ms = 61_000)); asks.next().let { assertEquals(v, it.videos[0]); assertEquals(61_000, it.ms) }
        tv.tell(Doing(v, playing = true, ms = 5)); assertEquals(5, doing.next().ms)
        p.close()
        val again = connect(code = { error("no code this time") })
        again.say(Ask(Ask.PAUSE)); assertEquals(Ask.PAUSE, asks.next().what)
        tv.close(); assertEquals(1, gone.next(), "the phone hears that the TV is gone")
    }

    @Test fun aWrongCodeGetsNowhere() {
        repeat(5) { n ->
            val e = assertFailsWith<LinkException> { connect(code = { codes.next().let { c -> if (n == 0) c.dropLast(1) + (if (c.last() == '0') '1' else '0') else "%06d".format((c.toInt() + 1) % 1_000_000) } }) }
            assertEquals(Secrets.WRONG, e.message)
        }
        Thread.sleep(200)
        assertTrue(tvKeys.all.isEmpty() && phoneKeys.all.isEmpty()); assertTrue(asks.isEmpty())
        // Enough guesses: not even the right one now.
        codes.clear(); assertFailsWith<LinkException> { connect(code = { codes.poll(1, TimeUnit.SECONDS) ?: "000000" }) }; assertTrue(codes.isEmpty(), "no more codes are shown")
    }

    @Test fun givingUpLeavesNothing() { assertFailsWith<LinkException> { connect(code = { null }) }; assertTrue(phoneKeys.all.isEmpty()) }

    /** Somebody in between passes everything on, with keys of their own. */
    @Test fun nobodyInBetweenCanListen() {
        val mid = ServerSocket(0); open += AutoCloseable { mid.close() }
        thread(isDaemon = true) {
            val a = mid.accept(); val b = Socket("127.0.0.1", tv.port)
            fun swap(from: Line, to: Line) { val h = Secrets.json.decodeFromString(Hello.serializer(), String(from.raw())); to.raw(Secrets.json.encodeToString(Hello.serializer(), h.copy(pub = Secrets.text(Secrets.pair().public.encoded))).toByteArray()) }
            val (la, lb) = Line(a) to Line(b)
            runCatching { swap(la, lb); swap(lb, la); thread(isDaemon = true) { runCatching { while (true) la.raw(lb.raw()) }; la.close() }; while (true) lb.raw(la.raw()) }; lb.close()
        }
        assertFailsWith<LinkException> { connect(port = mid.localPort) }
        assertTrue(phoneKeys.all.isEmpty() && tvKeys.all.isEmpty())
    }

    @Test fun aStrangerWithoutTheKeyIsNotHeard() {
        connect(); val thief = Mem("phone-0001", "My phone").also { it.all["tv-0000001"] = ByteArray(32) }
        val e = assertFailsWith<LinkException> { connect(thief) }
        assertTrue("Connect once more" in e.message!!); assertTrue(thief.all.isEmpty()); assertTrue(asks.isEmpty())
        assertNotNull(tvKeys.all["phone-0001"], "the real phone is still known"); connect(code = { error("no code") })
    }

    @Test fun onlyWhatMakesSense() {
        val bad = Video("../../etc", "x"); val odd = v.copy(thumb = "http://evil.example/a.png", channelAvatar = "file:///etc/passwd", channelUrl = "javascript:1", title = "t".repeat(9_000))
        val a = TvEnd.clean(Ask(Ask.PLAY, listOf(bad, odd), at = 1, ms = -5))!!
        assertEquals(1, a.videos.size); assertEquals(0, a.at); assertEquals(0, a.ms); assertEquals("", a.videos[0].thumb + a.videos[0].channelAvatar + a.videos[0].channelUrl); assertEquals(300, a.videos[0].title.length)
        assertNull(TvEnd.clean(Ask(Ask.PLAY, listOf(bad)))); assertNull(TvEnd.clean(Ask("format")))
        val s = Socket("127.0.0.1", tv.port); s.getOutputStream().write("GET / HTTP/1.1\r\n\r\n".toByteArray()); s.soTimeout = 3_000; assertEquals(-1, runCatching { s.getInputStream().read() }.getOrDefault(-1)); s.close()
        connect()
    }

    @Test fun nothingListensNicely() { assertFailsWith<LinkException> { PhoneEnd.open("127.0.0.1", ServerSocket(0).use { it.localPort }, phoneKeys, { null }, {}, {}) } }
}
