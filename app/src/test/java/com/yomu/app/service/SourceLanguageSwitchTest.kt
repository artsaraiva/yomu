package com.yomu.app.service

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.yomu.app.db.entities.ModelEntity
import com.yomu.app.db.entities.ModelStatus
import com.yomu.app.db.entities.ModelType
import com.yomu.app.translation.LlmModelCatalog
import com.yomu.app.translation.MapSharedPreferences
import com.yomu.app.translation.ResourceLimit
import com.yomu.app.translation.SourceLanguageStore
import com.yomu.app.translation.TargetLanguageStore
import com.yomu.app.translation.TranslationModelSelection
import com.yomu.app.translation.Translator
import com.yomu.core.Constants
import com.yomu.core.SourceLanguage
import com.yomu.core.TargetLanguage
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
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.mockito.Mockito

@RunWith(RobolectricTestRunner::class)
class SourceLanguageSwitchTest {
    private val resources = ApplicationProvider.getApplicationContext<Context>().resources

    private val prefs = MapSharedPreferences()
    private val twelveGb = 12L * 1024 * 1024 * 1024
    private val eightGb = 8L * 1024 * 1024 * 1024
    private val fourGb = 4L * 1024 * 1024 * 1024
    private val cat = Constants.CAT_TRANSLATION_MODEL_ID
    private val qwen = LlmModelCatalog.DEFAULT.id
    private val index = Constants.INDEX_TRANSLATE_2B_MODEL_ID
    private var storedSource = SourceLanguage.JAPANESE

    private fun newSelection(
        ready: Set<String> = emptySet(),
        downloads: Boolean = true,
        totalMemBytes: Long = eightGb,
        extraTranslators: Set<Translator> = emptySet(),
        activeTranslator: Translator? = null
    ): ModelSlotSelection {
        val models = Mockito.mock(ModelManager::class.java) { invocation ->
            when (invocation.method.name) {
                "getModel" -> (invocation.arguments[0] as String).takeIf { it in ready }?.let(::readyEntity)
                "downloadModel" -> downloads
                "deviceTotalMemBytes" -> totalMemBytes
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

    private fun readyEntity(id: String) =
        ModelEntity(id, id, ModelType.LLM, "$id.gguf", 1L, "", "", ModelStatus.READY, version = "1", isRequired = false)

    private suspend fun ModelSlotSelection.withModel(id: String, ram: Long = twelveGb) =
        apply { assertTrue(id, pick(ModelType.LLM, id, ModelStatus.READY, ram)) }

    @Test
    fun `Japanese-only models trigger SourceOffer for Korean and keep Japanese`() = runTest {
        val japaneseOnly = listOf(
            Constants.CAT_TRANSLATION_MODEL_ID,
            Constants.CAT_TRANSLATION_14B_MODEL_ID,
            Constants.GEMMA4_E2B_MODEL_ID,
            Constants.GEMMA4_E4B_MODEL_ID,
            Constants.GEMMA4_E2B_UNCENSORED_MODEL_ID,
            Constants.GEMMA4_E4B_UNCENSORED_MODEL_ID,
            Constants.TERNARY_BONSAI_4B_MODEL_ID,
            Constants.TERNARY_BONSAI_8B_MODEL_ID
        )
        for (id in japaneseOnly) {
            storedSource = SourceLanguage.JAPANESE
            prefs.values.clear()
            val selection = newSelection().withModel(id)

            val offer = selection.switchSourceLanguage(SourceLanguage.KOREAN) as LanguageSwitch.SourceOffer

            assertEquals(id, SourceLanguage.KOREAN, offer.language)
            assertEquals(id, id, offer.current?.id)
            assertEquals(id, LlmModelCatalog.recommended(eightGb, TargetLanguage.ENGLISH, SourceLanguage.KOREAN).id, offer.model?.id)
            assertEquals(id, Constants.INDEX_TRANSLATE_2B_SIZE, offer.downloadBytes)
            assertEquals(id, SourceLanguage.JAPANESE, selection.sourceLanguage())
        }
    }

    @Test
    fun `language offers keep a smaller fallback when current limits would reject Index`() = runTest {
        val sixGiB = 6L * 1024 * 1024 * 1024
        prefs.values[ResourceLimit.FIT_BUDGET_PERCENT.key] = 30
        val selection = newSelection(totalMemBytes = sixGiB).withModel(cat, sixGiB)

        assertEquals(index, selection.recommendedId(sixGiB))
        assertFalse(selection.pickable(ModelType.LLM, index, sixGiB))
        val target = selection.switchLanguage(TargetLanguage.FRENCH) as LanguageSwitch.Offer
        val source = selection.switchSourceLanguage(SourceLanguage.KOREAN) as LanguageSwitch.SourceOffer

        assertEquals(qwen, target.model.id)
        assertEquals(qwen, source.model?.id)
        assertTrue(selection.accept(source, sixGiB))
        assertEquals(qwen, selection.pendingId(ModelType.LLM))
    }

    @Test
    fun `Korean-eligible curated models switch to Korean at once`() = runTest {
        val koreanEligible = listOf(
            index,
            Constants.QWEN25_15B_MODEL_ID,
            Constants.QWEN35_08B_MODEL_ID,
            Constants.QWEN35_2B_MODEL_ID,
            Constants.QWEN35_4B_MODEL_ID,
            Constants.QWEN35_9B_MODEL_ID,
            Constants.QWEN35_2B_UNCENSORED_MODEL_ID,
            Constants.QWEN35_4B_UNCENSORED_MODEL_ID,
            Constants.QWEN35_9B_UNCENSORED_MODEL_ID,
            Constants.QWEN3_4B_2507_MODEL_ID,
            Constants.MINISTRAL3_3B_MODEL_ID,
            Constants.MINISTRAL3_8B_MODEL_ID,
            Constants.HY_MT2_18B_MODEL_ID
        )
        for (id in koreanEligible) {
            storedSource = SourceLanguage.JAPANESE
            prefs.values.clear()
            val selection = newSelection().withModel(id)

            assertEquals(id, LanguageSwitch.Done, selection.switchSourceLanguage(SourceLanguage.KOREAN))
            assertEquals(id, SourceLanguage.KOREAN, selection.sourceLanguage())
        }
    }

    @Test
    fun `a Japanese-only pick waiting on its download also needs SourceOffer`() = runTest {
        val selection = newSelection()
        selection.pick(ModelType.LLM, cat, ModelStatus.AVAILABLE, eightGb)

        assertTrue(selection.switchSourceLanguage(SourceLanguage.KOREAN) is LanguageSwitch.SourceOffer)
        assertEquals(SourceLanguage.JAPANESE, selection.sourceLanguage())
    }

    @Test
    fun `network and cloud translators bypass Japanese-only phone models and switch immediately`() = runTest {
        val server = Translator(Translator.NETWORK_ID, "Your server", { true }, lazyOf(Mockito.mock(TranslationSlot::class.java)))
        val cloud = Translator("cloud", "Cloud", { true }, lazyOf(Mockito.mock(TranslationSlot::class.java)))

        for (translator in listOf(server, cloud)) {
            storedSource = SourceLanguage.JAPANESE
            prefs.values.clear()
            val selection = newSelection(extraTranslators = setOf(translator), activeTranslator = translator).withModel(cat)

            assertEquals(translator.id, LanguageSwitch.Done, selection.switchSourceLanguage(SourceLanguage.KOREAN))
            assertEquals(translator.id, SourceLanguage.KOREAN, selection.sourceLanguage())
            assertNull(translator.id, selection.sourceLanguageUnavailable(resources, SourceLanguage.KOREAN, 1L))
        }
    }

    @Test
    fun `custom model outside the curated catalog bypasses source blocks and switches immediately`() = runTest {
        prefs.values[Constants.PREF_LLM_MODEL] = "custom:/storage/user-model.gguf"
        val selection = newSelection()
        val customEntry = SlotDeliverable("custom:/storage/user-model.gguf", "Custom", 1L, "Custom")

        assertNull(ModelSlotSelection.sourceLanguageBlock(resources, customEntry, SourceLanguage.KOREAN))
        assertEquals(LanguageSwitch.Done, selection.switchSourceLanguage(SourceLanguage.KOREAN))
        assertEquals(SourceLanguage.KOREAN, selection.sourceLanguage())
    }

    @Test
    fun `accepting a downloaded offered model switches it and commits Korean at once`() = runTest {
        val selection = newSelection(ready = setOf(index)).withModel(cat)
        val offer = selection.switchSourceLanguage(SourceLanguage.KOREAN) as LanguageSwitch.SourceOffer

        assertEquals(0L, offer.downloadBytes)
        assertTrue(selection.accept(offer, eightGb))

        assertEquals(index, selection.selectedId(ModelType.LLM))
        assertEquals(SourceLanguage.KOREAN, selection.sourceLanguage())
    }

    @Test
    fun `accepting an undownloaded offered model keeps Japanese until the model reaches READY`() = runTest {
        val selection = newSelection().withModel(cat)
        val offer = selection.switchSourceLanguage(SourceLanguage.KOREAN) as LanguageSwitch.SourceOffer

        assertTrue(selection.accept(offer, eightGb))

        assertEquals(index, selection.pendingId(ModelType.LLM))
        assertEquals(SourceLanguage.KOREAN, selection.chosenSourceLanguage())
        assertEquals(SourceLanguage.JAPANESE, selection.sourceLanguage())

        selection.commitPending(mapOf(index to ModelStatus.READY))

        assertEquals(index, selection.selectedId(ModelType.LLM))
        assertEquals(SourceLanguage.KOREAN, selection.sourceLanguage())
    }

    @Test
    fun `direct Japanese switch, another pick, failed download, or cancel drops pending Korean`() = runTest {
        // Direct Japanese switch
        var selection = newSelection().withModel(cat)
        selection.accept(selection.switchSourceLanguage(SourceLanguage.KOREAN) as LanguageSwitch.SourceOffer, eightGb)
        assertEquals(LanguageSwitch.Done, selection.switchSourceLanguage(SourceLanguage.JAPANESE))
        assertEquals(SourceLanguage.JAPANESE, selection.chosenSourceLanguage())
        selection.commitPending(mapOf(index to ModelStatus.READY))
        assertEquals(SourceLanguage.JAPANESE, selection.sourceLanguage())

        // Another pick replacing the offered model
        prefs.values.clear()
        selection = newSelection().withModel(cat)
        selection.accept(selection.switchSourceLanguage(SourceLanguage.KOREAN) as LanguageSwitch.SourceOffer, eightGb)
        selection.pick(ModelType.LLM, Constants.QWEN35_2B_MODEL_ID, ModelStatus.AVAILABLE, eightGb)
        selection.commitPending(mapOf(Constants.QWEN35_2B_MODEL_ID to ModelStatus.READY))
        assertEquals(SourceLanguage.JAPANESE, selection.sourceLanguage())

        // Failed download
        prefs.values.clear()
        selection = newSelection(downloads = false).withModel(cat)
        selection.accept(selection.switchSourceLanguage(SourceLanguage.KOREAN) as LanguageSwitch.SourceOffer, eightGb)
        assertFalse(selection.download(index))
        selection.commitPending(mapOf(index to ModelStatus.READY))
        assertEquals(SourceLanguage.JAPANESE, selection.sourceLanguage())

        // Cancel
        prefs.values.clear()
        selection = newSelection().withModel(cat)
        selection.accept(selection.switchSourceLanguage(SourceLanguage.KOREAN) as LanguageSwitch.SourceOffer, eightGb)
        selection.cancel(index)
        assertNull(selection.pendingId(ModelType.LLM))
        selection.commitPending(mapOf(index to ModelStatus.READY))
        assertEquals(SourceLanguage.JAPANESE, selection.sourceLanguage())
    }

    @Test
    fun `Japanese never needs an offer`() = runTest {
        val selection = newSelection().withModel(cat)

        assertEquals(LanguageSwitch.Done, selection.switchSourceLanguage(SourceLanguage.JAPANESE))
    }

    @Test
    fun `Japanese-only models cannot be picked while source language is Korean`() = runTest {
        val selection = newSelection()
        assertEquals(LanguageSwitch.Done, selection.switchSourceLanguage(SourceLanguage.KOREAN))

        assertFalse(selection.pick(ModelType.LLM, cat, ModelStatus.READY, eightGb))
        assertFalse(selection.pick(ModelType.LLM, Constants.GEMMA4_E2B_MODEL_ID, ModelStatus.READY, eightGb))
        assertFalse(selection.pick(ModelType.LLM, Constants.TERNARY_BONSAI_4B_MODEL_ID, ModelStatus.READY, eightGb))
        assertTrue(selection.pick(ModelType.LLM, Constants.HY_MT2_18B_MODEL_ID, ModelStatus.READY, eightGb))
    }

    @Test
    fun `sourceLanguageBlock names the blocked source language only for ineligible curated deliverables`() {
        val catEntry = SlotDeliverable(cat, "CAT-Translate 0.8B", 1L, "MIT", multilingual = false, sourceLanguages = setOf(SourceLanguage.JAPANESE))
        val qwenEntry = SlotDeliverable(qwen, "Qwen2.5 1.5B", 1L, "Apache-2.0", multilingual = true, sourceLanguages = SourceLanguage.entries.toSet())
        val ocrEntry = SlotDeliverable("ocr", "Hayai OCR", 1L, "Apache-2.0")

        assertEquals("Can't read Korean", ModelSlotSelection.sourceLanguageBlock(resources, catEntry, SourceLanguage.KOREAN))
        assertNull(ModelSlotSelection.sourceLanguageBlock(resources, catEntry, SourceLanguage.JAPANESE))
        assertNull(ModelSlotSelection.sourceLanguageBlock(resources, qwenEntry, SourceLanguage.KOREAN))
        assertNull(ModelSlotSelection.sourceLanguageBlock(resources, ocrEntry, SourceLanguage.KOREAN))
    }

    @Test
    fun `sourceLanguageUnavailable reports when no eligible model fits unless translating off-device`() {
        val catEntry = SlotDeliverable(cat, "CAT-Translate 0.8B", 1L, "MIT", multilingual = false, sourceLanguages = setOf(SourceLanguage.JAPANESE))
        val qwenEntry = SlotDeliverable(qwen, "Qwen2.5 1.5B", 1L, "Apache-2.0", multilingual = true, sourceLanguages = SourceLanguage.entries.toSet())

        assertEquals(
            "No model for Korean fits this phone",
            ModelSlotSelection.sourceLanguageUnavailable(resources, SourceLanguage.KOREAN, listOf(catEntry, qwenEntry), onServer = false) { false }
        )
        assertEquals(
            "No model for Korean fits this phone",
            ModelSlotSelection.sourceLanguageUnavailable(resources, SourceLanguage.KOREAN, listOf(catEntry), onServer = false) { true }
        )
        assertNull(ModelSlotSelection.sourceLanguageUnavailable(resources, SourceLanguage.JAPANESE, listOf(catEntry), onServer = false) { false })
        assertNull(ModelSlotSelection.sourceLanguageUnavailable(resources, SourceLanguage.KOREAN, listOf(catEntry, qwenEntry), onServer = false) { true })
        assertNull(ModelSlotSelection.sourceLanguageUnavailable(resources, SourceLanguage.KOREAN, listOf(catEntry), onServer = true) { false })
        assertNull(newSelection().sourceLanguageUnavailable(resources, SourceLanguage.KOREAN, 0L))
    }

    @Test
    fun `recommendedId skips Japanese-only rungs while source language is Korean`() = runTest {
        val selection = newSelection()
        val japaneseOnlyFloor = listOf(cat, qwen)

        assertEquals(cat, selection.recommendedId(fourGb, japaneseOnlyFloor))

        selection.switchSourceLanguage(SourceLanguage.KOREAN)

        assertEquals(qwen, selection.recommendedId(fourGb, japaneseOnlyFloor))
    }

    @Test
    fun `source language store constructor persists Korean across instances`() = runTest {
        val localPrefs = MapSharedPreferences()
        val llama = Mockito.mock(LlamaTranslationBridge::class.java)
        val translation = TranslationModelSelection(llama, localPrefs, File("models"))
        val pipeline = TranslationPipeline(
            Mockito.mock(BubbleDetector::class.java),
            Mockito.mock(OcrEngine::class.java),
            ContextAssembler(),
            TranslationEngine(translation::current, translation::close),
            Mockito.mock(Typesetter::class.java)
        )
        val models = Mockito.mock(ModelManager::class.java)
        val first = ModelSlotSelection(
            translation,
            ReadingModelSelection(localPrefs),
            pipeline,
            models,
            TargetLanguageStore(localPrefs),
            SourceLanguageStore(localPrefs)
        )

        assertEquals(SourceLanguage.JAPANESE, first.sourceLanguage())
        assertEquals(LanguageSwitch.Done, first.switchSourceLanguage(SourceLanguage.KOREAN))

        val second = ModelSlotSelection(
            translation,
            ReadingModelSelection(localPrefs),
            pipeline,
            models,
            TargetLanguageStore(localPrefs),
            SourceLanguageStore(localPrefs)
        )
        assertEquals(SourceLanguage.KOREAN, second.sourceLanguage())
    }

    @Test
    fun `combined languageBlock reports source block, target block, or both`() {
        val catEntry = SlotDeliverable(cat, "CAT-Translate 0.8B", 1L, "MIT", multilingual = false, sourceLanguages = setOf(SourceLanguage.JAPANESE))
        val qwenEntry = SlotDeliverable(qwen, "Qwen2.5 1.5B", 1L, "Apache-2.0", multilingual = true, sourceLanguages = SourceLanguage.entries.toSet())

        assertNull(ModelSlotSelection.languageBlock(resources, catEntry, SourceLanguage.JAPANESE, TargetLanguage.ENGLISH))
        assertEquals("Can't read Korean", ModelSlotSelection.languageBlock(resources, catEntry, SourceLanguage.KOREAN, TargetLanguage.ENGLISH))
        assertEquals("Can't write French", ModelSlotSelection.languageBlock(resources, catEntry, SourceLanguage.JAPANESE, TargetLanguage.FRENCH))
        assertEquals("Can't read Korean · Can't write French", ModelSlotSelection.languageBlock(resources, catEntry, SourceLanguage.KOREAN, TargetLanguage.FRENCH))
        assertNull(ModelSlotSelection.languageBlock(resources, qwenEntry, SourceLanguage.KOREAN, TargetLanguage.FRENCH))
    }
}
