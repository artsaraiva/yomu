package com.yomu.app.overlay

import android.app.Application
import android.content.Intent
import android.speech.tts.TextToSpeech
import com.yomu.core.SourceLanguage
import com.yomu.core.TargetLanguage
import com.yomu.pipeline.typesetting.TypesetBubble
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class ReadAloudTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val speech = FakeSpeech()
    private var made = 0
    private var pageCloses = 0
    private val readAloud = ReadAloud { made++; speech }

    @Test
    fun `it sits beside the original text and names the language it reads`() {
        assertEquals(CardActionPlace.BESIDE_ORIGINAL, readAloud.place)
        assertEquals("Read Korean aloud", readAloud.label(app.resources, card(SourceLanguage.KOREAN)))
    }

    @Test
    fun `a tap reads the original text in the source language`() {
        readAloud.run(scope(card(SourceLanguage.KOREAN, "철수가 온다")))

        assertEquals(listOf("철수가 온다" to Locale.KOREA), speech.spoken)
    }

    @Test
    fun `after a fix it reads the fixed text`() {
        val scope = scope(card(original = "木だ"))
        scope.fixOriginal("本だ")

        readAloud.run(scope)

        assertEquals(listOf("本だ" to Locale.JAPAN), speech.spoken)
    }

    @Test
    fun `a tap while it reads stops it`() {
        val scope = scope(card())
        readAloud.run(scope)

        readAloud.run(scope)

        assertEquals(1, speech.stops)
        assertEquals(1, speech.spoken.size)
    }

    @Test
    fun `the engine starts at the first tap, not before, and once per card`() {
        assertEquals(0, made)

        readAloud.run(scope(card()))
        readAloud.run(scope(card()))

        assertEquals(1, made)
    }

    @Test
    fun `closing the card lets the engine go, and a later card starts a new one`() {
        readAloud.run(scope(card()))

        readAloud.cardClosed()
        readAloud.run(scope(card()))

        assertEquals(1, speech.shutdowns)
        assertEquals(2, made)
    }

    @Test
    fun `closing a card that never read aloud starts no engine`() {
        readAloud.cardClosed()

        assertEquals(0, made)
    }

    @Test
    fun `missing voice data opens Android's install screen and closes the page`() {
        speech.status = VoiceStatus.MISSING_DATA

        readAloud.run(scope(card()))

        val started = shadowOf(app).nextStartedActivity
        assertEquals(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA, started.action)
        assertTrue(started.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        assertEquals(1, pageCloses)
        assertEquals(emptyList<Pair<String, Locale>>(), speech.spoken)
    }

    @Test
    fun `an unsupported language says the phone has no voice for it`() {
        speech.status = VoiceStatus.NOT_SUPPORTED

        readAloud.run(scope(card(SourceLanguage.CHINESE)))

        assertEquals("This phone has no Chinese voice", ShadowToast.getTextOfLatestToast())
        assertNull(shadowOf(app).nextStartedActivity)
        assertEquals(0, pageCloses)
    }

    private fun card(source: SourceLanguage = SourceLanguage.JAPANESE, original: String = "ルフィは来る") = CardBubble(
        TypesetBubble(1, "Luffy is coming", original, 16f, listOf("Luffy is coming"), floatArrayOf(0f, 0f, 100f, 100f)),
        source,
        TargetLanguage.ENGLISH
    )

    private fun scope(card: CardBubble): CardActionScope {
        val host = BubbleCardHost(saveName = { _, _ -> true }, setTyping = {}, close = {}, closePage = { pageCloses++ })
        return CardActionScope(app, card, host, open = { _, _ -> }, back = {})
    }

    /** A speech that answers every check with [status] and reads until stopped. */
    private class FakeSpeech : Speech {
        var status = VoiceStatus.READY
        val spoken = mutableListOf<Pair<String, Locale>>()
        var stops = 0
        var shutdowns = 0
        override var isSpeaking = false
            private set

        override fun check(locale: Locale, onStatus: (VoiceStatus) -> Unit) = onStatus(status)

        override fun speak(text: String, locale: Locale) {
            spoken += text to locale
            isSpeaking = true
        }

        override fun stop() {
            stops++
            isSpeaking = false
        }

        override fun shutdown() {
            shutdowns++
            isSpeaking = false
        }
    }
}
