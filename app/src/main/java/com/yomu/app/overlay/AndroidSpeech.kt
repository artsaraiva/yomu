package com.yomu.app.overlay

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

/**
 * [Speech] through Android's [TextToSpeech], which starts binding to the phone's engine as soon as this is made. Checks
 * made before the engine has started wait for it; an engine that fails to start has no voice for any language.
 */
internal class AndroidSpeech(context: Context) : Speech {
    /** Null while the engine starts, then whether it started. */
    private var started: Boolean? = null
    private val waiting = mutableListOf<() -> Unit>()
    private val engine = TextToSpeech(context.applicationContext) { status ->
        started = status == TextToSpeech.SUCCESS
        waiting.forEach { it() }
        waiting.clear()
    }

    override val isSpeaking: Boolean get() = started == true && engine.isSpeaking

    override fun check(locale: Locale, onStatus: (VoiceStatus) -> Unit) {
        val answer = {
            onStatus(if (started == true) voiceStatus(engine.isLanguageAvailable(locale)) else VoiceStatus.NOT_SUPPORTED)
        }
        if (started == null) waiting += answer else answer()
    }

    override fun speak(text: String, locale: Locale) {
        engine.language = locale
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, UTTERANCE)
    }

    override fun stop() {
        engine.stop()
    }

    override fun shutdown() {
        waiting.clear()
        engine.shutdown()
    }

    private companion object {
        const val UTTERANCE = "bubble"
    }
}
