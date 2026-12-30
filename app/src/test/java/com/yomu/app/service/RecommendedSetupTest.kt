package com.yomu.app.service

import com.yomu.app.db.entities.ModelEntity
import com.yomu.app.db.entities.ModelStatus
import com.yomu.app.db.entities.ModelType
import com.yomu.app.translation.GenerationProfileStore
import com.yomu.app.translation.MapSharedPreferences
import com.yomu.app.translation.ResourceLimit
import com.yomu.app.translation.ResourceLimitsStore
import com.yomu.app.translation.TargetLanguageStore
import com.yomu.app.translation.TranslationModelSelection
import com.yomu.app.translation.Translator
import com.yomu.core.Constants
import com.yomu.core.GenerationBound
import com.yomu.core.TargetLanguage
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

/** "Use recommended for this phone" (#591): back to the recommended model at default Performance, and nothing else. */
class RecommendedSetupTest {

    private val prefs = MapSharedPreferences()
    private val eightGb = 8L * 1024 * 1024 * 1024
    private val index = Constants.INDEX_TRANSLATE_2B_MODEL_ID
    private val qwen2b = Constants.QWEN35_2B_MODEL_ID
    private val ready = mutableSetOf(qwen2b)
    private val models = Mockito.mock(ModelManager::class.java) { invocation ->
        when (invocation.method.name) {
            "getModel" -> (invocation.arguments[0] as String).takeIf { it in ready }?.let(::readyEntity)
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
        TargetLanguageStore(prefs)
    )
    private val recommended = RecommendedSetup(slots, translation, models)

    private fun readyEntity(id: String) =
        ModelEntity(id, id, ModelType.LLM, "$id.gguf", 1L, "", "", ModelStatus.READY, version = "1", isRequired = false)

    private fun deliverable(id: String) = slots.deliverables(ModelType.LLM).single { it.id == id }

    private suspend fun onQwen2bWithOwnLimits() {
        slots.pick(ModelType.LLM, qwen2b, ModelStatus.READY, eightGb)
        ResourceLimitsStore(prefs).apply {
            save(ResourceLimit.THREADS, 1)
            save(ResourceLimit.CONTEXT_TOKENS, 2816)
            save(ResourceLimit.FIT_BUDGET_PERCENT, 75)
        }
    }

    @Test
    fun `using it picks the recommended model and resets the resource limits`() = runTest {
        onQwen2bWithOwnLimits()

        assertTrue(recommended.use(eightGb))

        assertEquals(index, slots.pendingId(ModelType.LLM))
        ResourceLimit.entries.forEach { assertEquals(it.name, it.default, translation.resourceLimit(it)) }
    }

    @Test
    fun `the model in use keeps translating until the recommended one is downloaded`() = runTest {
        onQwen2bWithOwnLimits()

        recommended.use(eightGb)

        assertEquals(qwen2b, slots.selectedId(ModelType.LLM))
    }

    @Test
    fun `a downloaded recommended model takes over at once`() = runTest {
        ready += index
        onQwen2bWithOwnLimits()

        recommended.use(eightGb)

        assertEquals(index, slots.selectedId(ModelType.LLM))
        assertNull(slots.pendingId(ModelType.LLM))
    }

    @Test
    fun `using it leaves sampling, the target language and the server translator alone, and deletes nothing`() = runTest {
        onQwen2bWithOwnLimits()
        GenerationProfileStore(prefs).save(GenerationBound.TEMPERATURE, 0.3f)
        TargetLanguageStore(prefs).save(TargetLanguage.SPANISH)
        prefs.edit().putString(Constants.PREF_TRANSLATOR, Translator.NETWORK_ID).apply()

        recommended.use(eightGb)

        assertEquals(0.3f, prefs.values[GenerationProfileStore.key(GenerationBound.TEMPERATURE)])
        assertEquals(TargetLanguage.SPANISH, slots.targetLanguage())
        assertEquals(Translator.NETWORK_ID, prefs.values[Constants.PREF_TRANSLATOR])
        assertFalse(Mockito.mockingDetails(models).invocations.any { it.method.name == "deleteModel" })
    }

    @Test
    fun `on the recommended model at default Performance nothing changes`() = runTest {
        slots.pick(ModelType.LLM, index, ModelStatus.READY, eightGb)

        assertEquals(Recommendation(index), recommended.recommendation(eightGb, emptyMap()))
        assertTrue(recommended.recommendation(eightGb, emptyMap()).inUse)
    }

    @Test
    fun `another model switches to the recommended one, naming its download`() = runTest {
        slots.pick(ModelType.LLM, qwen2b, ModelStatus.READY, eightGb)

        assertEquals(Recommendation(index, deliverable(index), Constants.INDEX_TRANSLATE_2B_SIZE), recommended.recommendation(eightGb, emptyMap()))
        assertEquals(Recommendation(index, deliverable(index), 0L), recommended.recommendation(eightGb, mapOf(index to ModelStatus.READY)))
        assertFalse(recommended.recommendation(eightGb, emptyMap()).inUse)
    }

    @Test
    fun `a model waiting to take over counts as the reader's`() = runTest {
        slots.pick(ModelType.LLM, qwen2b, ModelStatus.AVAILABLE, eightGb)

        assertEquals(index, recommended.recommendation(eightGb, emptyMap()).switchTo?.id)
    }

    @Test
    fun `a limit off its default resets Performance, and only that, on the recommended model`() = runTest {
        slots.pick(ModelType.LLM, index, ModelStatus.READY, eightGb)
        ResourceLimitsStore(prefs).save(ResourceLimit.THREADS, 1)

        assertEquals(Recommendation(index, resetsLimits = true), recommended.recommendation(eightGb, emptyMap()))
    }

    @Test
    fun `setup's chosen model stands in for the reader's`() {
        assertEquals(index, recommended.recommendation(eightGb, emptyMap(), current = qwen2b).switchTo?.id)
        assertEquals(index, recommended.recommendation(eightGb, emptyMap(), current = null).switchTo?.id)
    }
}
