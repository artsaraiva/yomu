package com.yomu.app.service

import android.content.Context
import com.yomu.app.db.ModelDao
import com.yomu.app.db.entities.ModelEntity
import com.yomu.app.db.entities.ModelStatus
import com.yomu.app.db.entities.ModelType
import com.yomu.app.translation.LlmModelCatalog
import com.yomu.app.translation.MapSharedPreferences
import com.yomu.app.translation.TargetLanguageStore
import com.yomu.app.translation.TranslationModelSelection
import com.yomu.core.Constants
import com.yomu.ml.LlamaTranslationBridge
import com.yomu.pipeline.TranslationPipeline
import com.yomu.pipeline.bubble.BubbleDetector
import com.yomu.pipeline.context.ContextAssembler
import com.yomu.pipeline.ocr.OcrEngine
import com.yomu.pipeline.translation.TranslationEngine
import com.yomu.pipeline.typesetting.Typesetter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.io.File

/** A model's partial files go when it is removed, replaced in its slot, or repinned; nothing else deletes them (#664). */
class ModelManagerPartialsTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val rows = mutableMapOf<String, ModelEntity>()
    private val dao = object : ModelDao {
        override fun getAllModels(): Flow<List<ModelEntity>> = flowOf(rows.values.toList())
        override suspend fun getModelById(id: String) = rows[id]
        override suspend fun getModelsByType(type: String) = rows.values.filter { it.type.name == type }
        override suspend fun getModelsByStatus(status: ModelStatus) = rows.values.filter { it.status == status }
        override suspend fun insertModel(model: ModelEntity) { rows[model.id] = model }
        override suspend fun updateModel(model: ModelEntity) = insertModel(model)
        override suspend fun deleteModel(model: ModelEntity) { rows.remove(model.id) }
        override suspend fun updateModelStatus(id: String, status: ModelStatus, updatedAt: Long) = Unit
        override suspend fun updateDownloadProgress(id: String, progress: Int) = Unit
    }
    private val context = mock(Context::class.java)
    private val manager by lazy {
        `when`(context.filesDir).thenReturn(tmp.root)
        // No room for any download, so downloadModel never reaches the network.
        ModelManager(context, dao, ResumableDownload(OkHttpClient()), roomFor = { false })
    }
    private val llms = ModelManager.REGISTRY.filter { it.type == ModelType.LLM }

    private val prefs = MapSharedPreferences()

    /** A slot selection over [models], on this test's preferences, as a fresh app process builds it. */
    private fun newSlots(models: ModelManager): ModelSlotSelection {
        val translation = TranslationModelSelection(mock(LlamaTranslationBridge::class.java), prefs, File(tmp.root, "llm"))
        val pipeline = TranslationPipeline(
            mock(BubbleDetector::class.java), mock(OcrEngine::class.java), ContextAssembler(),
            TranslationEngine(translation::current, translation::close), mock(Typesetter::class.java)
        )
        return ModelSlotSelection(translation, ReadingModelSelection(prefs), pipeline, models, TargetLanguageStore(prefs))
    }

    /** The partial and validator of each of [model]'s files, written as a paused download leaves them. */
    private fun leavePartials(model: ModelEntity): List<File> = manager.modelFiles(model)
        .flatMap(ResumableDownload::leftovers)
        .onEach { it.parentFile?.mkdirs(); it.writeText("half") }

    @Test
    fun `removing a model deletes its partial files`() = runTest {
        val ocr = ModelManager.REGISTRY.single { it.id == Constants.HAYAI_OCR_MODEL_ID }
        rows[ocr.id] = ocr
        val partials = leavePartials(ocr)

        manager.deleteModel(ocr.id)

        assertTrue(partials.none { it.exists() })
    }

    @Test
    fun `starting another model for the slot and cancelling it keeps the partial the first one left`() = runTest {
        val (paused, other) = llms
        rows[paused.id] = paused
        rows[other.id] = other
        val partials = leavePartials(paused)
        // A server that never ends the file, so the other download runs until it is cancelled, off the network.
        val running = ModelManager(context, dao, ResumableDownload(ModelManagerDownloadTest.endlessClient()), roomFor = { true })
        val otherPartial = ResumableDownload.partialOf(manager.modelFiles(other).single())

        val download = launch(Dispatchers.IO) { running.downloadModel(other.id) }
        while (!otherPartial.exists()) yield()
        download.cancelAndJoin()

        assertTrue(partials.all { it.exists() })
    }

    @Test
    fun `another model refused for lack of space keeps the partial the first one left`() = runTest {
        val (paused, other) = llms
        rows[paused.id] = paused
        rows[other.id] = other
        val partials = leavePartials(paused)

        manager.downloadModel(other.id)

        assertTrue(partials.all { it.exists() })
    }

    @Test
    fun `downloading a model again keeps its own partial`() = runTest {
        val model = llms.first()
        rows[model.id] = model
        val partials = leavePartials(model)

        manager.downloadModel(model.id)

        assertTrue(partials.all { it.exists() })
    }

    @Test
    fun `refresh deletes the partial of a repinned model that was not yet downloaded`() = runTest {
        val model = llms.first()
        rows[model.id] = model.copy(checksum = "the-previous-pin", status = ModelStatus.AVAILABLE)
        val partials = leavePartials(model)

        manager.refreshModelList()

        assertTrue(partials.none { it.exists() })
    }

    @Test
    fun `refresh deletes the partial of a model no longer in the registry`() = runTest {
        val stale = llms.first().copy(id = "retired_model", fileName = "retired.gguf")
        rows[stale.id] = stale
        val partials = leavePartials(stale)

        manager.refreshModelList()

        assertFalse(partials.any { it.exists() })
    }

    @Test
    fun `picking a downloaded model for the slot deletes the partial a cancelled download left`() = runTest {
        val bigModel = llms.first { it.id != LlmModelCatalog.DEFAULT.id }
        val downloaded = llms.single { it.id == LlmModelCatalog.DEFAULT.id }
        rows[bigModel.id] = bigModel
        rows[downloaded.id] = downloaded.copy(status = ModelStatus.READY)
        val partials = leavePartials(bigModel)

        newSlots(manager).pick(ModelType.LLM, downloaded.id, ModelStatus.READY, 64L shl 30)

        assertTrue(partials.none { it.exists() })
    }

    @Test
    fun `a failed download's partial survives the next refresh`() = runTest {
        val picked = llms.first { it.id != LlmModelCatalog.DEFAULT.id }
        rows[picked.id] = picked
        val partials = leavePartials(picked)
        val slots = newSlots(manager)
        slots.pick(ModelType.LLM, picked.id, ModelStatus.AVAILABLE, 64L shl 30)

        // No room fails the download, which drops the pick waiting on it.
        slots.download(picked.id)
        manager.refreshModelList()

        assertTrue(partials.all { it.exists() })
    }

    @Test
    fun `a restart keeps a partial through the refresh`() = runTest {
        val picked = llms.first { it.id != LlmModelCatalog.DEFAULT.id }
        rows[picked.id] = picked
        val partials = leavePartials(picked)
        val restarted = ModelManager(context, dao, ResumableDownload(OkHttpClient()), roomFor = { false })

        newSlots(restarted)
        restarted.refreshModelList()

        assertTrue(partials.all { it.exists() })
    }

    @Test
    fun `a sweep after a cancelled download has unwound deletes that download's partial`() = runTest {
        val model = llms.first()
        rows[model.id] = model
        val file = manager.modelFiles(model).single().apply { parentFile?.mkdirs() }
        val endless = ModelManager(context, dao, ResumableDownload(ModelManagerDownloadTest.endlessClient()))
        val download = launch(Dispatchers.IO) {
            endless.downloadTasks(model.id, listOf(ModelManager.DownloadTask(file, "https://example.com/m", "", 1L)), {})
        }
        while (!ResumableDownload.partialOf(file).exists()) yield()
        download.cancelAndJoin()

        endless.sweepPartials(ModelType.LLM, keep = emptySet())

        assertFalse(ResumableDownload.partialOf(file).exists())
    }

    @Test
    fun `bytes on disk count finished files whole and unfinished ones by their partial`() = runTest {
        val ocr = ModelManager.REGISTRY.single { it.id == Constants.HAYAI_OCR_MODEL_ID }
        rows[ocr.id] = ocr
        val (prefill, decode) = manager.modelFiles(ocr).onEach { it.parentFile?.mkdirs() }
        prefill.writeBytes(ByteArray(100))
        ResumableDownload.partialOf(decode).writeBytes(ByteArray(30))

        assertEquals(130L, manager.bytesOnDisk(ocr.id))
        assertEquals(0L, manager.bytesOnDisk("unknown"))
    }
}
