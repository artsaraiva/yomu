package com.yomu.app.overlay

import android.speech.tts.TextToSpeech
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowTextToSpeech
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class AndroidSpeechTest {
    private val speech = AndroidSpeech(RuntimeEnvironment.getApplication())
    private val engine = shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance())
    private val answers = mutableListOf<VoiceStatus>()

    @After
    fun tearDown() = ShadowTextToSpeech.reset()

    @Test
    fun `a check made while the engine starts is answered once it has started`() {
        ShadowTextToSpeech.addLanguageAvailability(Locale.JAPAN)

        speech.check(Locale.JAPAN) { answers += it }
        assertEquals(emptyList<VoiceStatus>(), answers)

        engine.onInitListener.onInit(TextToSpeech.SUCCESS)
        speech.check(Locale.KOREA) { answers += it }

        assertEquals(listOf(VoiceStatus.READY, VoiceStatus.NOT_SUPPORTED), answers)
    }

    @Test
    fun `an engine that fails to start has no voice for anything`() {
        speech.check(Locale.JAPAN) { answers += it }

        engine.onInitListener.onInit(TextToSpeech.ERROR)

        assertEquals(listOf(VoiceStatus.NOT_SUPPORTED), answers)
        assertFalse(speech.isSpeaking)
    }

    @Test
    fun `speaking reads the text in the locale it is given, cutting off what came before`() {
        engine.onInitListener.onInit(TextToSpeech.SUCCESS)

        speech.speak("ルフィは来る", Locale.JAPAN)

        assertEquals("ルフィは来る", engine.lastSpokenText)
        assertEquals(Locale.JAPAN, engine.currentLanguage)
        assertEquals(TextToSpeech.QUEUE_FLUSH, engine.queueMode)
    }

    @Test
    fun `stop and shutdown reach the engine`() {
        engine.onInitListener.onInit(TextToSpeech.SUCCESS)

        speech.stop()
        assertTrue(engine.isStopped)

        speech.shutdown()
        assertTrue(engine.isShutdown)
    }
}
