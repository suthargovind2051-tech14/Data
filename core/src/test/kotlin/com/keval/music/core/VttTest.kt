package com.keval.music.core

import com.keval.music.core.watch.Vtt
import kotlin.test.*

class VttTest {
    @Test fun plainCaptions() {
        val c = Vtt.read("WEBVTT\n\n1\n00:00:01.000 --> 00:00:03.500 align:start\nHello &amp; <i>welcome</i>\nto you\n\n01:02.000 --> 01:04.000\nBye")
        assertEquals(listOf("Hello & welcome\nto you", "Bye"), c.map { it.text })
        assertEquals("Hello & welcome\nto you", Vtt.at(c, 1_000)); assertEquals("", Vtt.at(c, 3_500)); assertEquals("Bye", Vtt.at(c, 63_000))
    }
    @Test fun rollingCaptionsShowOnce() {
        val c = Vtt.read("WEBVTT\n\n00:00:00.000 --> 00:00:02.000\nfirst<00:00:00.500><c> line</c>\n\n00:00:02.000 --> 00:00:02.010\nfirst line\n\n00:00:02.010 --> 00:00:04.000\nfirst line\nsecond")
        assertEquals(listOf("first line", "second"), c.map { it.text })
    }
    @Test fun rubbish() { assertTrue(Vtt.read("<html>no</html>").isEmpty()); assertTrue(Vtt.read("").isEmpty()) }
}
