package com.keval.vids.player

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/**
 * Says "Okay, playing ... on Vidzee" with the device's own voice, after something was asked for
 * with the app's microphone. What's playing gets quieter meanwhile. Requests through Google's
 * assistant aren't answered here: it speaks for itself. Without a voice on the device, nothing happens.
 */
class Speaker(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private val sound = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val audio get() = context.getSystemService(AudioManager::class.java)
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(sound).setOnAudioFocusChangeListener({ }, main).build()
    private var voice: TextToSpeech? = null
    private var ready = false
    private var next: String? = null
    private var count = 0
    private val close = Runnable { voice?.shutdown(); voice = null; ready = false }

    /** What was said last (for tests). */
    @Volatile var last: String? = null
        private set

    fun say(words: String) {
        last = words
        next = words
        main.removeCallbacks(close)
        // The voice is let go again after a while without use.
        main.postDelayed(close, IDLE_MS)
        if (voice == null) voice = runCatching { TextToSpeech(context) { status -> main.post { started(status) } } }.getOrNull()
        else if (ready) speak()
    }

    fun stop() {
        next = null
        if (ready) runCatching { voice?.stop() }
        quiet()
    }

    private fun started(status: Int) {
        val v = voice ?: return
        if (status != TextToSpeech.SUCCESS) { main.removeCallbacks(close); close.run(); next = null; return }
        v.setAudioAttributes(sound)
        v.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) = Unit
            override fun onDone(id: String?) = over(id)
            @Deprecated("Deprecated in Java") override fun onError(id: String?) = over(id)
            override fun onError(id: String?, code: Int) = over(id)
            override fun onStop(id: String?, interrupted: Boolean) = over(id)
        })
        ready = true
        speak()
    }

    /** Only the newest sentence gives the sound back: one that was cut short is followed by another. */
    private fun over(id: String?) { main.post { if (id == count.toString()) quiet() } }

    private fun speak() {
        val words = next ?: return
        val v = voice ?: return
        next = null
        runCatching {
            // Hindi letters need a Hindi voice; the English around them is read by it too.
            val hindi = words.any { it in '\u0900'..'\u097F' }
            val here = Locale.getDefault()
            v.language = when {
                hindi -> Locale("hi", "IN")
                here.language == "en" -> here
                else -> Locale("en", "IN")
            }
            audio.requestAudioFocus(focus)
            if (v.speak(words, TextToSpeech.QUEUE_FLUSH, Bundle(), (++count).toString()) != TextToSpeech.SUCCESS) quiet()
        }.onFailure { quiet() }
    }

    private fun quiet() { runCatching { audio.abandonAudioFocusRequest(focus) } }

    private companion object { const val IDLE_MS = 60_000L }
}
