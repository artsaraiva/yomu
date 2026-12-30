package com.yomu.app.service

import com.yomu.app.db.entities.ModelEntity
import com.yomu.app.db.entities.ModelStatus
import com.yomu.app.db.entities.ModelType
import com.yomu.app.translation.LlmModelCatalog
import com.yomu.app.translation.MapSharedPreferences
import com.yomu.app.translation.TargetLanguageStore
import com.yomu.app.translation.TranslationModelSelection
import com.yomu.core.Constants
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
import org.junit.Assert.assertNull
import org.junit.Test
import org.mockito.Mockito

/** After a crash (#594): which smaller rung Yomu offers, and what accepting or declining it does. */
class CrashRecoveryTest {

    private val prefs = MapSharedPreferences()
    private val eightGb = 8L * 1024 * 1024 * 1024
    private val qwen = LlmModelCatalog.DEFAULT.id
    private val qwen08b = Constants.QWEN35_08B_MODEL_ID
    private val qwen4b = Constants.QWEN35_4B_MODEL_ID
    private val ladder = listOf(qwen08b, qwen)
    private val ready = mutableSetOf(qwen, qwen4b)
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
    private val net = CrashNet(prefs, { false }, 30) { 1_000L }
    private val recovery = CrashRecovery(net, slots, models)

    private fun readyEntity(id: String) =
        ModelEntity(id, id, ModelType.LLM, "$id.gguf", 1L, "", "", ModelStatus.READY, version = "1", isRequired = false)

    private fun statuses() = ready.associateWith { ModelStatus.READY }

    /** [id] is the reader's model, and it closed Yomu while it loaded; then Yomu launches again. */
    private suspend fun crashed(id: String) {
        slots.pick(ModelType.LLM, id, ModelStatus.READY, eightGb)
        net.loading(File("models", requireNotNull(LlmModelCatalog.fromId(id)).ggufFileName).path)
        net.checkLastRun()
    }

    @Test
    fun `when Index crashes recovery offers Qwen that is already installed`() = runTest {
        crashed(Constants.INDEX_TRANSLATE_2B_MODEL_ID)
        val offer = recovery.offer(eightGb, statuses())
        assertEquals(qwen, offer?.switchTo?.id)
        assertEquals(0L, offer?.downloadBytes)
        assertEquals(qwen, recovery.answer(true, eightGb))
        assertEquals(qwen, slots.selectedId(ModelType.LLM))
    }

    @Test
    fun `after a larger model fails Index can be offered for download`() = runTest {
        crashed(qwen4b)
        val offer = recovery.offer(eightGb, statuses())
        assertEquals(Constants.INDEX_TRANSLATE_2B_MODEL_ID, offer?.switchTo?.id)
        assertEquals(Constants.INDEX_TRANSLATE_2B_SIZE, offer?.downloadBytes)
        assertEquals(Constants.INDEX_TRANSLATE_2B_MODEL_ID, recovery.answer(true, eightGb))
        assertEquals(Constants.INDEX_TRANSLATE_2B_MODEL_ID, slots.pendingId(ModelType.LLM))
    }

    @Test
    fun `it offers the highest rung that needs less memory than the model that crashed`() = runTest {
        crashed(qwen4b)

        val offer = recovery.offer(eightGb, statuses(), ladder)

        assertEquals(qwen4b, offer?.crashed?.id)
        assertEquals(CrashCause.LOADING, offer?.cause)
        assertEquals(qwen, offer?.switchTo?.id)
    }

    @Test
    fun `when the recommended model crashed, it offers the rung below it`() = runTest {
        crashed(qwen)

        assertEquals(qwen08b, recovery.offer(eightGb, statuses(), ladder)?.switchTo?.id)
    }

    @Test
    fun `with no smaller rung it says what happened and offers nothing to switch to`() = runTest {
        crashed(qwen08b)

        val offer = recovery.offer(eightGb, statuses(), ladder)

        assertEquals(qwen08b, offer?.crashed?.id)
        assertNull(offer?.switchTo)
    }

    @Test
    fun `a rung that can't write the reader's language is not offered`() = runTest {
        TargetLanguageStore(prefs).save(TargetLanguage.SPANISH)
        crashed(qwen)

        assertNull(recovery.offer(eightGb, statuses(), listOf(Constants.CAT_TRANSLATION_MODEL_ID, qwen))?.switchTo)
    }

    @Test
    fun `the offer counts the download its rung needs`() = runTest {
        crashed(qwen)

        assertEquals(LlmModelCatalog.fromId(qwen08b)?.sizeBytes, recovery.offer(eightGb, statuses(), ladder)?.downloadBytes)
        ready += qwen08b
        assertEquals(0L, recovery.offer(eightGb, statuses(), ladder)?.downloadBytes)
    }

    @Test
    fun `accepting picks the rung through the pending pick, and the model in use keeps translating meanwhile`() = runTest {
        crashed(qwen)

        assertEquals(qwen08b, recovery.answer(accept = true, eightGb, ladder))

        assertEquals(qwen08b, slots.pendingId(ModelType.LLM))
        assertEquals(qwen, slots.selectedId(ModelType.LLM))
        assertNull(recovery.offer(eightGb, statuses(), ladder))
    }

    @Test
    fun `accepting a downloaded rung switches to it at once`() = runTest {
        ready += qwen08b
        crashed(qwen)

        recovery.answer(accept = true, eightGb, ladder)

        assertEquals(qwen08b, slots.selectedId(ModelType.LLM))
    }

    @Test
    fun `declining keeps the model and puts the prompt away`() = runTest {
        crashed(qwen)

        assertNull(recovery.answer(accept = false, eightGb, ladder))

        assertEquals(qwen, slots.selectedId(ModelType.LLM))
        assertNull(slots.pendingId(ModelType.LLM))
        assertNull(recovery.offer(eightGb, statuses(), ladder))
    }

    @Test
    fun `without a crash there is nothing to offer`() = runTest {
        slots.pick(ModelType.LLM, qwen, ModelStatus.READY, eightGb)

        assertNull(recovery.offer(eightGb, statuses(), ladder))
    }

    @Test
    fun `a crash of a model the reader has since left is not shown`() = runTest {
        crashed(qwen4b)
        slots.pick(ModelType.LLM, qwen, ModelStatus.READY, eightGb)

        assertNull(recovery.offer(eightGb, statuses(), ladder))
    }
}
