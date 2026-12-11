package com.yomu.app.service

import android.content.Context
import com.yomu.app.db.ModelDao
import com.yomu.app.db.entities.ModelEntity
import com.yomu.app.db.entities.ModelStatus
import com.yomu.app.db.entities.ModelType
import com.yomu.core.Constants
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.robolectric.RobolectricTestRunner
import java.io.File

/** A model's partial files go when it is removed, replaced in its slot, or repinned; nothing else deletes them (#664). */
@RunWith(RobolectricTestRunner::class)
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
        ModelManager(context, dao, OkHttpClient())
    }
    private val llms = ModelManager.REGISTRY.filter { it.type == ModelType.LLM }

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
    fun `downloading another model for the slot deletes the partial the previous one left`() = runTest {
        val (previous, next) = llms
        rows[previous.id] = previous
        rows[next.id] = next
        val partials = leavePartials(previous)

        manager.downloadModel(next.id)

        assertTrue(partials.none { it.exists() })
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
}
