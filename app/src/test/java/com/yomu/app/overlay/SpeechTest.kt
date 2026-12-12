package com.yomu.app.overlay

import android.speech.tts.TextToSpeech
import com.yomu.core.SourceLanguage
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class SpeechTest {
    @Test
    fun `any available answer from the engine means the phone has a voice`() {
        val answers = listOf(TextToSpeech.LANG_AVAILABLE, TextToSpeech.LANG_COUNTRY_AVAILABLE, TextToSpeech.LANG_COUNTRY_VAR_AVAILABLE)

        assertEquals(List(3) { VoiceStatus.READY }, answers.map(::voiceStatus))
    }

    @Test
    fun `missing data means the voice can be installed`() {
        assertEquals(VoiceStatus.MISSING_DATA, voiceStatus(TextToSpeech.LANG_MISSING_DATA))
    }

    @Test
    fun `an unsupported language, or an answer the engine should never give, means no voice`() {
        assertEquals(listOf(VoiceStatus.NOT_SUPPORTED, VoiceStatus.NOT_SUPPORTED), listOf(TextToSpeech.LANG_NOT_SUPPORTED, -7).map(::voiceStatus))
    }

    @Test
    fun `each source language is spoken in its own locale`() {
        assertEquals(listOf(Locale.JAPAN, Locale.KOREA, Locale.CHINA), SourceLanguage.entries.map { it.speechLocale })
    }
}
