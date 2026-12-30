package com.yomu.app.ui.home

import com.yomu.app.MainActivity
import com.yomu.app.db.entities.ModelEntity
import com.yomu.app.db.entities.ModelStatus
import com.yomu.app.db.entities.ModelType
import com.yomu.app.parseSourceLanguageExtra
import com.yomu.app.service.ModelManager
import com.yomu.app.service.ModelSlotSelection
import com.yomu.app.service.ReadingModelSelection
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
import org.mockito.Mockito

class HomeLanguageTest {
    private val eightGb = 8L * 1024 * 1024 * 1024
    private val prefs = MapSharedPreferences()
    private val cat = Constants.CAT_TRANSLATION_MODEL_ID
    private val qwen = LlmModelCatalog.DEFAULT.id
    private val index = Constants.INDEX_TRANSLATE_2B_MODEL_ID

    private fun newSlots(ready: Set<String> = emptySet()): ModelSlotSelection {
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
    fun `switching to Korean on a Japanese-only model opens a SourceOffer and accepting switches`() = runTest {
        val slots = newSlots(ready = setOf(cat, index))
        slots.pick(ModelType.LLM, cat, ModelStatus.READY, eightGb)
        val state = MutableStateFlow(HomeUiState(fitBudget = slots.fitBudget(eightGb)))
        val downloads = mutableListOf<String>()
        val language = HomeLanguage(slots, state, { it.copy(sourceLanguage = slots.sourceLanguage()) }) { downloads += it; true }

        language.chooseSource(SourceLanguage.KOREAN)

        val offer = state.value.sourceLanguageOffer
        assertNotNull(offer)
        assertEquals(SourceLanguage.KOREAN, offer?.language)
        assertEquals(SourceLanguage.JAPANESE, slots.sourceLanguage())

        language.acceptSourceOffer()

        assertNull(state.value.sourceLanguageOffer)
        assertEquals(SourceLanguage.KOREAN, slots.sourceLanguage())
        assertEquals(index, slots.selectedId(ModelType.LLM))
        assertEquals(emptyList<String>(), downloads)
    }

    @Test
    fun `accepting a combined Chinese offer downloads pp_ocrv6_zh and LLM and records metered network`() = runTest {
        val slots = newSlots(ready = setOf(cat))
        slots.pick(ModelType.LLM, cat, ModelStatus.READY, eightGb)
        val state = MutableStateFlow(HomeUiState(fitBudget = slots.fitBudget(eightGb)))
        val downloads = mutableListOf<String>()
        val language = HomeLanguage(
            slots,
            state,
            { it.copy(sourceLanguage = slots.sourceLanguage(), setupSourceLanguage = slots.chosenSourceLanguage()) },
            isMetered = { true }
        ) { downloads += it; true }

        language.chooseSource(SourceLanguage.CHINESE)

        assertNotNull(state.value.sourceLanguageOffer)
        assertEquals(true, state.value.onMeteredNetwork)

        language.acceptSourceOffer()

        assertNull(state.value.sourceLanguageOffer)
        assertEquals(listOf(Constants.PP_OCRV6_ZH_MODEL_ID, index), downloads)
        assertEquals(SourceLanguage.CHINESE, state.value.setupSourceLanguage)
    }

    @Test
    fun `accepting an OCR-only Chinese offer downloads only pp_ocrv6_zh`() = runTest {
        val slots = newSlots(ready = setOf(qwen))
        slots.pick(ModelType.LLM, qwen, ModelStatus.READY, eightGb)
        val state = MutableStateFlow(HomeUiState(fitBudget = slots.fitBudget(eightGb)))
        val downloads = mutableListOf<String>()
        val language = HomeLanguage(slots, state, { it.copy(sourceLanguage = slots.sourceLanguage()) }) { downloads += it; true }

        language.chooseSource(SourceLanguage.CHINESE)
        language.acceptSourceOffer()

        assertEquals(listOf(Constants.PP_OCRV6_ZH_MODEL_ID), downloads)
    }

    @Test
    fun `dismissing a SourceOffer keeps Japanese and leaves the current model selected`() = runTest {
        val slots = newSlots(ready = setOf(cat))
        slots.pick(ModelType.LLM, cat, ModelStatus.READY, eightGb)
        val state = MutableStateFlow(HomeUiState(fitBudget = slots.fitBudget(eightGb)))
        val language = HomeLanguage(slots, state, { it.copy(sourceLanguage = slots.sourceLanguage()) }) { true }

        language.chooseSource(SourceLanguage.KOREAN)
        assertNotNull(state.value.sourceLanguageOffer)

        language.dismissSourceOffer()

        assertNull(state.value.sourceLanguageOffer)
        assertEquals(SourceLanguage.JAPANESE, slots.sourceLanguage())
        assertEquals(cat, slots.selectedId(ModelType.LLM))
    }

    @Test
    fun `EXTRA_SOURCE_LANGUAGE matches PREF_SOURCE_LANGUAGE and absent extra parses to null`() {
        assertEquals(Constants.PREF_SOURCE_LANGUAGE, MainActivity.EXTRA_SOURCE_LANGUAGE)
        assertNull(parseSourceLanguageExtra(null))
        assertNull(parseSourceLanguageExtra("unknown"))
        assertEquals(SourceLanguage.JAPANESE, parseSourceLanguageExtra("ja"))
        assertEquals(SourceLanguage.KOREAN, parseSourceLanguageExtra("ko"))
    }

    @Test
    fun `switching target language on an eligible model updates immediately without an offer`() = runTest {
        val slots = newSlots(ready = setOf(qwen))
        slots.pick(ModelType.LLM, qwen, ModelStatus.READY, eightGb)
        val state = MutableStateFlow(HomeUiState(fitBudget = slots.fitBudget(eightGb)))
        val language = HomeLanguage(slots, state, { it.copy(targetLanguage = slots.targetLanguage()) }) { true }

        language.chooseTarget(TargetLanguage.FRENCH)

        assertNull(state.value.languageOffer)
        assertEquals(TargetLanguage.FRENCH, state.value.targetLanguage)
    }
}
