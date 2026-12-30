package com.yomu.app.ui.settings

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.yomu.app.db.entities.ModelEntity
import com.yomu.app.db.entities.ModelStatus
import com.yomu.app.db.entities.ModelType
import com.yomu.app.service.ModelManager
import com.yomu.app.service.ModelSlotSelection
import com.yomu.app.service.ReadingModelSelection
import com.yomu.app.service.SlotDeliverable
import com.yomu.app.translation.LlmModelCatalog
import com.yomu.app.translation.MapSharedPreferences
import com.yomu.app.translation.SourceLanguageStore
import com.yomu.app.translation.TargetLanguageStore
import com.yomu.app.translation.TranslationModelSelection
import com.yomu.core.Constants
import com.yomu.core.SourceLanguage
import com.yomu.core.TargetLanguage
import com.yomu.ml.LlamaTranslationBridge
import com.yomu.pipeline.TranslationPipeline
import com.yomu.pipeline.bubble.BubbleDetector
import com.yomu.pipeline.context.ContextAssembler
import com.yomu.pipeline.ocr.OcrEngine
import com.yomu.pipeline.translation.TranslationEngine
import com.yomu.pipeline.typesetting.Typesetter
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.mockito.Mockito

@RunWith(RobolectricTestRunner::class)
class SettingsLanguageTest {
    private val resources = ApplicationProvider.getApplicationContext<Context>().resources
    private val eightGb = 8L * 1024 * 1024 * 1024
    private val cat = Constants.CAT_TRANSLATION_MODEL_ID
    private val qwen = LlmModelCatalog.DEFAULT.id
    private val index = Constants.INDEX_TRANSLATE_2B_MODEL_ID
    private val catDeliverable = SlotDeliverable(cat, "CAT-Translate 0.8B", 1L, "MIT", multilingual = false, sourceLanguages = setOf(SourceLanguage.JAPANESE))
    private val qwenDeliverable = SlotDeliverable(qwen, "Qwen2.5 1.5B Instruct", 1L, "Apache-2.0", multilingual = true, sourceLanguages = SourceLanguage.entries.toSet())

    private fun newSlots(prefs: MapSharedPreferences, ready: Set<String> = emptySet()): ModelSlotSelection {
        val models = Mockito.mock(ModelManager::class.java) { invocation ->
            when (invocation.method.name) {
                "getModel" -> (invocation.arguments[0] as String).takeIf { it in ready }?.let {
                    ModelEntity(it, it, ModelType.LLM, "$it.gguf", 1L, "", "", ModelStatus.READY, version = "1", isRequired = false)
                }
                "deviceTotalMemBytes" -> eightGb
                else -> Mockito.RETURNS_DEFAULTS.answer(invocation)
            }
        }
        val translation = TranslationModelSelection(Mockito.mock(LlamaTranslationBridge::class.java), prefs, File("models"))
        val pipeline = TranslationPipeline(
            Mockito.mock(BubbleDetector::class.java),
            Mockito.mock(OcrEngine::class.java),
            ContextAssembler(),
            TranslationEngine(translation::current, translation::close),
            Mockito.mock(Typesetter::class.java)
        )
        return ModelSlotSelection(
            translation,
            ReadingModelSelection(prefs),
            pipeline,
            models,
            TargetLanguageStore(prefs),
            SourceLanguageStore(prefs)
        )
    }

    @Test
    fun `SettingsUiState combines source and target blocks for phone models`() {
        val korean = SettingsUiState(sourceLanguage = SourceLanguage.KOREAN)
        val both = SettingsUiState(sourceLanguage = SourceLanguage.KOREAN, targetLanguage = TargetLanguage.FRENCH)

        assertEquals("Can't read Korean", korean.languageBlock(resources, catDeliverable))
        assertNull(korean.languageBlock(resources, qwenDeliverable))
        assertEquals("Can't read Korean · Can't write French", both.languageBlock(resources, catDeliverable))
    }

    @Test
    fun `sourceLanguageUnavailable disables Korean only when no eligible phone model fits`() {
        val japaneseOnly = SettingsUiState(
            deliverables = mapOf(ModelType.LLM to listOf(catDeliverable)),
            deviceTotalMemBytes = eightGb
        )
        val onServer = japaneseOnly.copy(serverModel = "gemma3:4b")
        val onCloud = japaneseOnly.copy(phoneTranslates = false)

        assertEquals("No model for Korean fits this phone", japaneseOnly.sourceLanguageUnavailable(resources, SourceLanguage.KOREAN))
        assertNull(japaneseOnly.sourceLanguageUnavailable(resources, SourceLanguage.JAPANESE))
        assertNull(onServer.sourceLanguageUnavailable(resources, SourceLanguage.KOREAN))
        assertNull(onCloud.sourceLanguageUnavailable(resources, SourceLanguage.KOREAN))
    }

    @Test
    fun `switching to Korean on a Japanese-only model offers a switch and accepts or dismisses cleanly`() = runTest {
        val prefs = MapSharedPreferences()
        val slots = newSlots(prefs, ready = setOf(cat, index))
        slots.pick(ModelType.LLM, cat, ModelStatus.READY, eightGb)
        val state = MutableStateFlow(SettingsUiState(deviceTotalMemBytes = eightGb))
        val downloads = mutableListOf<String>()
        val language = SettingsLanguage(slots, state, { it.copy(sourceLanguage = slots.sourceLanguage()) }) { downloads += it; true }

        language.setSource(SourceLanguage.KOREAN)
        assertNotNull(state.value.sourceLanguageOffer)

        language.dismissSourceOffer()
        assertNull(state.value.sourceLanguageOffer)
        assertEquals(SourceLanguage.JAPANESE, slots.sourceLanguage())

        language.setSource(SourceLanguage.KOREAN)
        language.acceptSourceOffer()
        assertNull(state.value.sourceLanguageOffer)
        assertEquals(SourceLanguage.KOREAN, slots.sourceLanguage())
        assertEquals(index, slots.selectedId(ModelType.LLM))
        assertTrue(downloads.isEmpty())
    }

    @Test
    fun `switching to Chinese in Settings downloads pp_ocrv6_zh and LLM and reports metered network`() = runTest {
        val prefs = MapSharedPreferences()
        val slots = newSlots(prefs, ready = setOf(cat))
        slots.pick(ModelType.LLM, cat, ModelStatus.READY, eightGb)
        val state = MutableStateFlow(SettingsUiState(deviceTotalMemBytes = eightGb))
        val downloads = mutableListOf<String>()
        val language = SettingsLanguage(
            slots,
            state,
            { it.copy(sourceLanguage = slots.sourceLanguage()) },
            isMetered = { true }
        ) { downloads += it; true }

        language.setSource(SourceLanguage.CHINESE)

        assertNotNull(state.value.sourceLanguageOffer)
        assertTrue(state.value.onMeteredNetwork)

        language.acceptSourceOffer()

        assertEquals(listOf(Constants.PP_OCRV6_ZH_MODEL_ID, index), downloads)
    }

    private fun assertTrue(condition: Boolean) = org.junit.Assert.assertTrue(condition)
}
