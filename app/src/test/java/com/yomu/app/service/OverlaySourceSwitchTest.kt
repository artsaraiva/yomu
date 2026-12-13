package com.yomu.app.service

import android.content.Intent
import com.yomu.app.MainActivity
import com.yomu.app.translation.AppDestination
import com.yomu.app.translation.Translator
import com.yomu.core.Constants
import com.yomu.core.GenerationParams
import com.yomu.core.ReadingDirection
import com.yomu.core.RuntimeLimits
import com.yomu.core.SourceLanguage
import com.yomu.core.TargetLanguage
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class OverlaySourceSwitchTest {
    private val context = RuntimeEnvironment.getApplication()

    @Test
    fun `openAppIntent puts source language extra for source offer deep-link`() {
        val intent = openAppIntent(context, sourceLanguage = SourceLanguage.KOREAN)

        assertEquals(MainActivity::class.java.name, intent.component?.className)
        assertEquals(SourceLanguage.KOREAN.code, intent.getStringExtra(Constants.PREF_SOURCE_LANGUAGE))
        assertNull(intent.getStringExtra(MainActivity.EXTRA_TARGET_LANGUAGE))
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_SINGLE_TOP != 0)
    }

    @Test
    fun `openAppIntent preserves target language and destination route extras`() {
        val intent = openAppIntent(context, language = TargetLanguage.SPANISH, destination = AppDestination("settings"))

        assertEquals(TargetLanguage.SPANISH.code, intent.getStringExtra(MainActivity.EXTRA_TARGET_LANGUAGE))
        assertEquals("settings", intent.getStringExtra(MainActivity.EXTRA_ROUTE))
        assertNull(intent.getStringExtra(Constants.PREF_SOURCE_LANGUAGE))
    }

    @Test
    fun `choosing a compatible source saves it, clears drawn page, and updates switch`() = runTest {
        val events = mutableListOf<String>()

        applySourceChoice(
            source = SourceLanguage.KOREAN,
            switchSource = { LanguageSwitch.Done },
            saveSource = { events += "save:${it.code}" },
            clearDrawnPage = { events += "clear" },
            updateSwitch = { events += "update" },
            openOffer = { events += "offer:${it.code}" }
        )

        assertEquals(listOf("save:ko", "clear", "update"), events)
    }

    @Test
    fun `choosing a source requiring a model switch opens the offer without saving or clearing`() = runTest {
        val events = mutableListOf<String>()
        val cat = SlotDeliverable("cat", "CAT", 1L, "Apache-2.0", multilingual = false, sourceLanguages = setOf(SourceLanguage.JAPANESE))
        val qwen = SlotDeliverable("qwen", "Qwen", 2L, "Apache-2.0", multilingual = true, sourceLanguages = SourceLanguage.entries.toSet())

        applySourceChoice(
            source = SourceLanguage.KOREAN,
            switchSource = { LanguageSwitch.SourceOffer(it, cat, qwen, qwen.sizeBytes) },
            saveSource = { events += "save:${it.code}" },
            clearDrawnPage = { events += "clear" },
            updateSwitch = { events += "update" },
            openOffer = { events += "offer:${it.code}" }
        )

        assertEquals(listOf("offer:ko"), events)
    }

    @Test
    fun `openAppIntent puts zh source language extra for Chinese offer deep-link`() {
        val intent = openAppIntent(context, sourceLanguage = SourceLanguage.CHINESE)

        assertEquals(MainActivity::class.java.name, intent.component?.className)
        assertEquals("zh", intent.getStringExtra(Constants.PREF_SOURCE_LANGUAGE))
        assertNull(intent.getStringExtra(MainActivity.EXTRA_TARGET_LANGUAGE))
    }

    @Test
    fun `sourceOcrHint shows 22 MB download hint for Chinese until pp_ocrv6_zh is ready`() {
        assertNull(sourceOcrHint(RuntimeEnvironment.getApplication().resources, SourceLanguage.JAPANESE, emptySet()))
        assertNull(sourceOcrHint(RuntimeEnvironment.getApplication().resources, SourceLanguage.KOREAN, emptySet()))
        assertEquals("22 MB download (open Yomu)", sourceOcrHint(RuntimeEnvironment.getApplication().resources, SourceLanguage.CHINESE, emptySet()))
        assertEquals(
            "22 MB download (open Yomu)",
            sourceOcrHint(RuntimeEnvironment.getApplication().resources, SourceLanguage.CHINESE, setOf(Constants.HAYAI_OCR_MODEL_ID))
        )
        assertNull(sourceOcrHint(RuntimeEnvironment.getApplication().resources, SourceLanguage.CHINESE, setOf(Constants.PP_OCRV6_ZH_MODEL_ID)))
    }

    @Test
    fun `choosing Chinese requiring OCR pack deep-links offer without saving or clearing`() = runTest {
        val events = mutableListOf<String>()

        applySourceChoice(
            source = SourceLanguage.CHINESE,
            switchSource = {
                LanguageSwitch.SourceOffer(
                    language = it,
                    ocrModelId = Constants.PP_OCRV6_ZH_MODEL_ID,
                    ocrDownloadBytes = ModelManager.totalSizeBytes(Constants.PP_OCRV6_ZH_MODEL_ID)
                )
            },
            saveSource = { events += "save:${it.code}" },
            clearDrawnPage = { events += "clear" },
            updateSwitch = { events += "update" },
            openOffer = { events += "offer:${it.code}" },
            onSourceReady = { events += "sync:${it.code}" }
        )

        assertEquals(listOf("offer:zh"), events)
    }

    @Test
    fun `choosing Chinese when ready saves, clears drawn page, updates switch, and triggers OCR hot-swap`() = runTest {
        val events = mutableListOf<String>()

        applySourceChoice(
            source = SourceLanguage.CHINESE,
            switchSource = { LanguageSwitch.Done },
            saveSource = { events += "save:${it.code}" },
            clearDrawnPage = { events += "clear" },
            updateSwitch = { events += "update" },
            openOffer = { events += "offer:${it.code}" },
            onSourceReady = { events += "sync:${it.code}" }
        )

        assertEquals(listOf("save:zh", "clear", "update", "sync:zh"), events)
    }

    @Test
    fun `overlayPageSettings records pp_ocrv6_zh for Chinese and hayai for Japanese and Korean`() {
        fun snapshot(source: SourceLanguage) = overlayPageSettings(
            pageTranslator = PageTranslator(Translator.ON_DEVICE_ID, serverModel = null),
            translationModel = Constants.QWEN25_15B_MODEL_ID,
            detectionModel = Constants.BUBBLE_DETECTION_MODEL_ID,
            generation = GenerationParams(),
            runtime = RuntimeLimits(threads = 4, contextTokens = 2048),
            detectionThreshold = 0.25f,
            fontScale = 1.0f,
            sourceLanguage = source,
            readingDirection = source.defaultReadingDirection,
            targetLanguage = TargetLanguage.ENGLISH,
            glossary = emptyList()
        )

        assertEquals(Constants.HAYAI_OCR_MODEL_ID, snapshot(SourceLanguage.JAPANESE).ocrModel)
        assertEquals(Constants.HAYAI_OCR_MODEL_ID, snapshot(SourceLanguage.KOREAN).ocrModel)
        assertEquals(Constants.PP_OCRV6_ZH_MODEL_ID, snapshot(SourceLanguage.CHINESE).ocrModel)
        assertEquals(SourceLanguage.CHINESE, snapshot(SourceLanguage.CHINESE).sourceLanguage)
        assertEquals(ReadingDirection.LEFT_TO_RIGHT, snapshot(SourceLanguage.CHINESE).readingDirection)
    }
}
