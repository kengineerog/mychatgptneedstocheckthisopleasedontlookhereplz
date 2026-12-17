package com.tankrobot.brain

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

/** Uses the Android-installed TTS engine as a functional fallback. */
class SpeechOutput(context: Context) : TextToSpeech.OnInitListener {
    private var ready = false
    private val tts = TextToSpeech(context.applicationContext, this)

    override fun onInit(status: Int) {
        ready = status == TextToSpeech.SUCCESS
        if (ready) tts.language = Locale.US
    }

    fun speak(text: String) {
        if (ready && text.isNotBlank()) {
            tts.speak(text.take(400), TextToSpeech.QUEUE_FLUSH, null, "tank-robot-tts")
        }
    }

    fun close() { try { tts.stop(); tts.shutdown() } catch (_: Exception) { } }
}
