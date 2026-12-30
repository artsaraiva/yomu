package com.yomu.app.ui.home

import com.yomu.app.db.entities.ModelEntity
import com.yomu.app.db.entities.ModelType
import com.yomu.app.service.LanguageSwitch
import com.yomu.app.service.ModelManager
import com.yomu.app.service.ModelSlotSelection
import com.yomu.app.service.ReadingModelSelection
import com.yomu.app.service.RecommendedSetup
import com.yomu.app.translation.MapSharedPreferences
import com.yomu.app.translation.SourceLanguageStore
import com.yomu.app.translation.TargetLanguageStore
import com.yomu.app.translation.TranslationModelSelection
import com.yomu.app.translation.Translator
import com.yomu.core.Constants
import com.yomu.core.SourceLanguage
import com.yomu.ml.LlamaTranslationBridge
import com.yomu.pipeline.TranslationPipeline
import com.yomu.pipeline.bubble.BubbleDetector
import com.yomu.pipeline.context.ContextAssembler
import com.yomu.pipeline.ocr.OcrEngine
import com.yomu.pipeline.translation.TranslationEngine
import com.yomu.pipeline.typesetting.Typesetter
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.Mockito

/** Setup's Download button fetches the phone model only while the phone will take the pages (#536). */
class SetupDownloadTest {
    private val prefs = MapSharedPreferences()
    private var onDownload: () -> Boolean = { true }
    private var onDisk = 0L
    private val models = Mockito.mock(ModelManager::class.java) { invocation ->
        when (invocation.method.name) {
            "downloadModel" -> onDownload()
            "bytesOnDisk" -> onDisk
            "getAllModels" -> flowOf(emptyList<ModelEntity>())
            else -> Mockito.RETURNS_DEFAULTS.answer(invocation)
        }
    }
    private val translation = TranslationModelSelection(Mockito.mock(LlamaTranslationBridge::class.java), prefs, File("models"))
    private val slots = ModelSlotSelection(
        translation,
        ReadingModelSelection(prefs),
        TranslationPipeline(
            Mockito.mock(BubbleDetector::class.java),
            Mockito.mock(OcrEngine::class.java),
            ContextAssembler(),
            TranslationEngine(translation::current, translation::close),
            Mockito.mock(Typesetter::class.java)
        ),
        models,
        TargetLanguageStore(prefs),
        SourceLanguageStore(prefs)
    )

    private fun downloaded(): List<Any?> =
        Mockito.mockingDetails(models).invocations.filter { it.method.name == "downloadModel" }.map { it.arguments[0] }

    @Test
    fun `setup on another translator downloads only the reading models`() = runTest {
        val state = MutableStateFlow(HomeUiState(setupTranslatorId = Translator.NETWORK_ID))

        assertTrue(SetupDownload(models, slots, state).run())

        assertEquals(listOf(ModelType.DETECTION, ModelType.OCR).map(ModelManager.SLOT_DEFAULTS::getValue), downloaded())
    }

    @Test
    fun `setup downloads the phone model too while the phone takes the pages`() = runTest {
        val state = MutableStateFlow(HomeUiState())

        assertTrue(SetupDownload(models, slots, state).run())

        assertEquals(ModelType.entries.map(ModelManager.SLOT_DEFAULTS::getValue), downloaded())
        assertTrue(state.value.setupDownloadsReady)
    }

    @Test
    fun `fresh setup downloads and selects Index on a phone that comfortably fits it`() = runTest {
        val memory = 8L * 1024 * 1024 * 1024
        val recommendation = RecommendedSetup(slots, translation, models).recommendation(memory, emptyMap())
        val state = MutableStateFlow(HomeUiState(recommendation = recommendation, fitBudget = slots.fitBudget(memory)))

        assertTrue(SetupDownload(models, slots, state).run())

        assertEquals(
            listOf(Constants.BUBBLE_DETECTION_MODEL_ID, Constants.HAYAI_OCR_MODEL_ID, Constants.INDEX_TRANSLATE_2B_MODEL_ID),
            downloaded()
        )
        assertEquals(Constants.INDEX_TRANSLATE_2B_MODEL_ID, slots.selectedId(ModelType.LLM))
        assertEquals(Constants.INDEX_TRANSLATE_2B_MODEL_ID, prefs.values[Constants.PREF_LLM_MODEL])
    }

    @Test
    fun `a resumed download starts its row from the bytes already on disk`() = runTest {
        val state = MutableStateFlow(HomeUiState(setupTranslatorId = Translator.NETWORK_ID))
        val atStart = mutableListOf<Long?>()
        onDisk = 3_000_000L
        onDownload = { atStart += state.value.setupDownload?.bytesDownloaded; true }

        SetupDownload(models, slots, state).run()

        assertEquals(listOf(3_000_000L, 3_000_000L), atStart)
    }

    @Test
    fun `a paused download keeps its row's progress until it resumes`() = runTest {
        val state = MutableStateFlow(HomeUiState(setupTranslatorId = Translator.NETWORK_ID))
        onDisk = 3_000_000L
        onDownload = { throw CancellationException("paused") }

        runCatching { SetupDownload(models, slots, state).run() }

        assertEquals(3_000_000L, state.value.setupDownload?.bytesDownloaded)
    }

    @Test
    fun `setup with Chinese chosen downloads pp_ocrv6_zh and commits Chinese on completion`() = runTest {
        val offer = slots.switchSourceLanguage(SourceLanguage.CHINESE) as LanguageSwitch.SourceOffer
        assertTrue(slots.accept(offer, 8L * 1024 * 1024 * 1024))
        val state = MutableStateFlow(HomeUiState(setupSourceLanguage = SourceLanguage.CHINESE))

        assertTrue(SetupDownload(models, slots, state).run())

        assertEquals(
            listOf(
                Constants.BUBBLE_DETECTION_MODEL_ID,
                Constants.HAYAI_OCR_MODEL_ID,
                Constants.PP_OCRV6_ZH_MODEL_ID,
                ModelManager.SLOT_DEFAULTS.getValue(ModelType.LLM)
            ),
            downloaded()
        )
        assertEquals(SourceLanguage.CHINESE, slots.sourceLanguage())
    }

    @Test
    fun `setup with Korean chosen never downloads pp_ocrv6_zh`() = runTest {
        assertEquals(LanguageSwitch.Done, slots.switchSourceLanguage(SourceLanguage.KOREAN))
        val state = MutableStateFlow(HomeUiState(setupSourceLanguage = SourceLanguage.KOREAN))

        assertTrue(SetupDownload(models, slots, state).run())

        assertTrue(Constants.PP_OCRV6_ZH_MODEL_ID !in downloaded())
    }
}
