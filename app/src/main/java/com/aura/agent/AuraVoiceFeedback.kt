package com.aura.agent

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

class AuraVoiceFeedback(context: Context) : TextToSpeech.OnInitListener {
    private var tts: TextToSpeech? = TextToSpeech(context.applicationContext, this)
    private var ready = false

    override fun onInit(status: Int) {
        ready = status == TextToSpeech.SUCCESS
    }

    fun speak(text: String, preferHindi: Boolean = false) {
        val engine = tts ?: return
        if (!ready) return
        val hasDevanagari = text.any { it in '\u0900'..'\u097F' }
        val target = if (hasDevanagari || preferHindi) Locale("hi", "IN") else Locale("en", "IN")
        engine.language = target
        engine.setSpeechRate(1.0f)
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "aura_${System.currentTimeMillis()}")
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
    }
}
