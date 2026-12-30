package com.yomu.app.service

import com.yomu.app.db.entities.ModelEntity
import com.yomu.app.db.entities.ModelStatus
import com.yomu.app.db.entities.ModelType
import com.yomu.app.translation.LlmModelCatalog
import com.yomu.app.translation.MapSharedPreferences
import com.yomu.app.translation.TargetLanguageStore
import com.yomu.app.translation.TranslationModelSelection
import com.yomu.app.translation.Translator
import com.yomu.core.Constants
import com.yomu.core.SourceLanguage
import com.yomu.core.TranslationSlot
import com.yomu.ml.LlamaTranslationBridge
import com.yomu.pipeline.TranslationPipeline
import com.yomu.pipeline.bubble.BubbleDetector
import com.yomu.pipeline.context.ContextAssembler
import com.yomu.pipeline.ocr.OcrEngine
import com.yomu.pipeline.translation.TranslationEngine
import com.yomu.pipeline.typesetting.Typesetter
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.Mockito

class ChineseSourceSwitchTest {

    private val prefs = MapSharedPreferences()
    private val eightGb = 8L * 1024 * 1024 * 1024
    private val cat = Constants.CAT_TRANSLATION_MODEL_ID
    private val qwen = LlmModelCatalog.DEFAULT.id
    private val index = Constants.INDEX_TRANSLATE_2B_MODEL_ID
    private val zhOcr = Constants.PP_OCRV6_ZH_MODEL_ID
    private val zhOcrSize = 23_014_915L
    private var storedSource = SourceLanguage.JAPANESE

    private fun newSelection(
        ready: Set<String> = emptySet(),
        downloads: Boolean = true,
        extraTranslators: Set<Translator> = emptySet(),
        activeTranslator: Translator? = null
    ): ModelSlotSelection {
        val models = Mockito.mock(ModelManager::class.java) { invocation ->
            when (invocation.method.name) {
                "getModel" -> (invocation.arguments[0] as String).takeIf { it in ready }?.let { id ->
                    val type = if (id == zhOcr || id == Constants.HAYAI_OCR_MODEL_ID) ModelType.OCR else ModelType.LLM
                    ModelEntity(id, id, type, "$id.bin", 1L, "", "", ModelStatus.READY, version = "1", isRequired = false)
                }
                "downloadModel" -> downloads
                "deviceTotalMemBytes" -> eightGb
                else -> Mockito.RETURNS_DEFAULTS.answer(invocation)
            }
        }
        val llama = Mockito.mock(LlamaTranslationBridge::class.java)
        val translation = TranslationModelSelection(
            llama,
            prefs,
            File("models"),
            translators = setOf(Translator.onDevice(llama)) + extraTranslators
        )
        activeTranslator?.let(translation::selectTranslator)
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
            readSource = { storedSource },
            writeSource = { storedSource = it }
        )
    }

    @Test
    fun `switching to Chinese on CAT-Translate without pp_ocrv6_zh returns one combined offer with total size`() = runTest {
        val selection = newSelection(ready = setOf(cat))
        selection.pick(ModelType.LLM, cat, ModelStatus.READY, eightGb)

        val offer = selection.switchSourceLanguage(SourceLanguage.CHINESE) as LanguageSwitch.SourceOffer

        assertEquals(SourceLanguage.CHINESE, offer.language)
        assertEquals(cat, offer.current?.id)
        assertEquals(index, offer.model?.id)
        assertEquals(Constants.INDEX_TRANSLATE_2B_SIZE, offer.llmDownloadBytes)
        assertEquals(zhOcr, offer.ocrModelId)
        assertEquals(zhOcrSize, offer.ocrDownloadBytes)
        assertEquals(Constants.INDEX_TRANSLATE_2B_SIZE + zhOcrSize, offer.downloadBytes)
        assertTrue(offer.switchesModel)
        assertTrue(offer.downloadsOcr)
        assertEquals(SourceLanguage.JAPANESE, selection.sourceLanguage())
    }

    @Test
    fun `switching to Chinese on eligible Qwen without pp_ocrv6_zh offers only the Chinese text reader`() = runTest {
        val selection = newSelection(ready = setOf(qwen))
        selection.pick(ModelType.LLM, qwen, ModelStatus.READY, eightGb)

        val offer = selection.switchSourceLanguage(SourceLanguage.CHINESE) as LanguageSwitch.SourceOffer

        assertEquals(SourceLanguage.CHINESE, offer.language)
        assertNull(offer.current)
        assertNull(offer.model)
        assertEquals(0L, offer.llmDownloadBytes)
        assertEquals(zhOcr, offer.ocrModelId)
        assertEquals(zhOcrSize, offer.ocrDownloadBytes)
        assertEquals(zhOcrSize, offer.downloadBytes)
        assertFalse(offer.switchesModel)
        assertTrue(offer.downloadsOcr)
    }

    @Test
    fun `switching to Chinese on network or cloud translator without pp_ocrv6_zh offers only the Chinese text reader`() = runTest {
        val server = Translator(Translator.NETWORK_ID, "Your server", { true }, lazyOf(Mockito.mock(TranslationSlot::class.java)))
        val cloud = Translator("cloud", "Cloud", { true }, lazyOf(Mockito.mock(TranslationSlot::class.java)))

        for (translator in listOf(server, cloud)) {
            storedSource = SourceLanguage.JAPANESE
            prefs.values.clear()
            val selection = newSelection(ready = setOf(cat), extraTranslators = setOf(translator), activeTranslator = translator)
            selection.pick(ModelType.LLM, cat, ModelStatus.READY, eightGb)

            val offer = selection.switchSourceLanguage(SourceLanguage.CHINESE) as LanguageSwitch.SourceOffer

            assertFalse(translator.id, offer.switchesModel)
            assertTrue(translator.id, offer.downloadsOcr)
            assertEquals(translator.id, zhOcr, offer.ocrModelId)
            assertEquals(translator.id, zhOcrSize, offer.downloadBytes)
        }
    }

    @Test
    fun `switching to Chinese on CAT-Translate when pp_ocrv6_zh is READY offers only the LLM switch`() = runTest {
        val selection = newSelection(ready = setOf(cat, zhOcr))
        selection.pick(ModelType.LLM, cat, ModelStatus.READY, eightGb)

        val offer = selection.switchSourceLanguage(SourceLanguage.CHINESE) as LanguageSwitch.SourceOffer

        assertTrue(offer.switchesModel)
        assertFalse(offer.downloadsOcr)
        assertEquals(index, offer.model?.id)
        assertNull(offer.ocrModelId)
        assertEquals(Constants.INDEX_TRANSLATE_2B_SIZE, offer.downloadBytes)
    }

    @Test
    fun `switching to Chinese when LLM is eligible and pp_ocrv6_zh is READY commits immediately`() = runTest {
        val selection = newSelection(ready = setOf(qwen, zhOcr))
        selection.pick(ModelType.LLM, qwen, ModelStatus.READY, eightGb)

        assertEquals(LanguageSwitch.Done, selection.switchSourceLanguage(SourceLanguage.CHINESE))
        assertEquals(SourceLanguage.CHINESE, selection.sourceLanguage())
    }

    @Test
    fun `accepting a combined offer commits Chinese only once both the LLM and pp_ocrv6_zh are READY`() = runTest {
        val selection = newSelection(ready = setOf(cat))
        selection.pick(ModelType.LLM, cat, ModelStatus.READY, eightGb)
        val offer = selection.switchSourceLanguage(SourceLanguage.CHINESE) as LanguageSwitch.SourceOffer

        assertTrue(selection.accept(offer, eightGb))
        assertEquals(listOf(zhOcr, index), selection.pendingOfferDownloads(offer))
        assertEquals(SourceLanguage.CHINESE, selection.chosenSourceLanguage())
        assertEquals(SourceLanguage.JAPANESE, selection.sourceLanguage())

        // Only OCR finishes first — must still stay Japanese.
        selection.commitPending(mapOf(zhOcr to ModelStatus.READY, index to ModelStatus.DOWNLOADING))
        assertEquals(SourceLanguage.JAPANESE, selection.sourceLanguage())

        // Both finish — LLM switches and Chinese commits.
        selection.commitPending(mapOf(zhOcr to ModelStatus.READY, index to ModelStatus.READY))
        assertEquals(index, selection.selectedId(ModelType.LLM))
        assertEquals(SourceLanguage.CHINESE, selection.sourceLanguage())
    }

    @Test
    fun `accepting a combined offer where LLM finishes first still waits for pp_ocrv6_zh`() = runTest {
        val selection = newSelection(ready = setOf(cat))
        selection.pick(ModelType.LLM, cat, ModelStatus.READY, eightGb)
        val offer = selection.switchSourceLanguage(SourceLanguage.CHINESE) as LanguageSwitch.SourceOffer

        assertTrue(selection.accept(offer, eightGb))

        selection.commitPending(mapOf(index to ModelStatus.READY, zhOcr to ModelStatus.DOWNLOADING))
        assertEquals(index, selection.selectedId(ModelType.LLM))
        assertEquals(SourceLanguage.JAPANESE, selection.sourceLanguage())

        selection.commitPending(mapOf(index to ModelStatus.READY, zhOcr to ModelStatus.READY))
        assertEquals(SourceLanguage.CHINESE, selection.sourceLanguage())
    }

    @Test
    fun `accepting an OCR-only offer commits Chinese as soon as pp_ocrv6_zh reaches READY`() = runTest {
        val selection = newSelection(ready = setOf(qwen))
        selection.pick(ModelType.LLM, qwen, ModelStatus.READY, eightGb)
        val offer = selection.switchSourceLanguage(SourceLanguage.CHINESE) as LanguageSwitch.SourceOffer

        assertTrue(selection.accept(offer, eightGb))
        assertEquals(listOf(zhOcr), selection.pendingOfferDownloads(offer))
        assertEquals(SourceLanguage.JAPANESE, selection.sourceLanguage())

        selection.commitPending(mapOf(zhOcr to ModelStatus.READY))
        assertEquals(SourceLanguage.CHINESE, selection.sourceLanguage())
    }

    @Test
    fun `failing pp_ocrv6_zh download drops pending Chinese and its coupled pending LLM`() = runTest {
        val selection = newSelection(ready = setOf(cat), downloads = false)
        selection.pick(ModelType.LLM, cat, ModelStatus.READY, eightGb)
        val offer = selection.switchSourceLanguage(SourceLanguage.CHINESE) as LanguageSwitch.SourceOffer

        assertTrue(selection.accept(offer, eightGb))
        assertFalse(selection.download(zhOcr))

        assertNull(selection.pendingId(ModelType.LLM))
        assertEquals(SourceLanguage.JAPANESE, selection.chosenSourceLanguage())
        selection.commitPending(mapOf(zhOcr to ModelStatus.READY, index to ModelStatus.READY))
        assertEquals(SourceLanguage.JAPANESE, selection.sourceLanguage())
        assertEquals(cat, selection.selectedId(ModelType.LLM))
    }

    @Test
    fun `ready requires pp_ocrv6_zh only when Chinese is the active source language`() = runTest {
        val baseStatuses = mapOf(
            Constants.BUBBLE_DETECTION_MODEL_ID to ModelStatus.READY,
            Constants.HAYAI_OCR_MODEL_ID to ModelStatus.READY,
            qwen to ModelStatus.READY
        )
        val selection = newSelection(ready = setOf(qwen, zhOcr))

        assertTrue(selection.ready(baseStatuses))

        selection.switchSourceLanguage(SourceLanguage.CHINESE)
        assertFalse(selection.ready(baseStatuses))
        assertTrue(selection.ready(baseStatuses + (zhOcr to ModelStatus.READY)))
    }
}
