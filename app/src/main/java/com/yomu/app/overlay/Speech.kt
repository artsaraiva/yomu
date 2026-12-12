package com.yomu.app.overlay

import android.speech.tts.TextToSpeech
import com.yomu.core.SourceLanguage
import java.util.Locale

/**
 * The phone's text-to-speech engine as the Read aloud card action uses it (ADR-0028). An interface so the action can be
 * tested without a real engine.
 */
internal interface Speech {
    /** True while the engine is reading something out. */
    val isSpeaking: Boolean

    /** Calls [onStatus] with whether the phone can speak [locale], once the engine has started. */
    fun check(locale: Locale, onStatus: (VoiceStatus) -> Unit)

    /** Reads [text] out in [locale], cutting off anything still being read. */
    fun speak(text: String, locale: Locale)

    /** Stops reading. */
    fun stop()

    /** Stops reading and lets the engine go; a speech is not used after this. */
    fun shutdown()
}

/** Whether the phone can speak a language. */
internal enum class VoiceStatus {
    READY,

    /** The engine knows the language but its voice data is not on the phone; Android's install screen can fetch it. */
    MISSING_DATA,
    NOT_SUPPORTED
}

/** What an answer from [TextToSpeech.isLanguageAvailable] means for reading aloud. */
internal fun voiceStatus(answer: Int): VoiceStatus = when {
    answer >= TextToSpeech.LANG_AVAILABLE -> VoiceStatus.READY
    answer == TextToSpeech.LANG_MISSING_DATA -> VoiceStatus.MISSING_DATA
    else -> VoiceStatus.NOT_SUPPORTED
}

/** The locale a bubble in this language is read aloud in; Chinese is read in Mandarin. */
internal val SourceLanguage.speechLocale: Locale
    get() = when (this) {
        SourceLanguage.JAPANESE -> Locale.JAPAN
        SourceLanguage.KOREAN -> Locale.KOREA
        SourceLanguage.CHINESE -> Locale.CHINA
    }
