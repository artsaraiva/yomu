package com.yomu.app.service

import android.content.Context
import com.yomu.app.db.ModelDao
import com.yomu.app.db.entities.ModelEntity
import com.yomu.app.db.entities.ModelStatus
import com.yomu.app.db.entities.ModelType
import com.yomu.core.Constants
import com.yomu.core.SourceLanguage
import com.yomu.pipeline.OcrModelSpec
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.io.File

class ChineseOcrRegistryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private class FakeModelDao : ModelDao {
        val rows = MutableStateFlow<Map<String, ModelEntity>>(emptyMap())
        override fun getAllModels(): Flow<List<ModelEntity>> = MutableStateFlow(rows.value.values.toList())
        override suspend fun getModelById(id: String) = rows.value[id]
        override suspend fun getModelsByType(type: String) = rows.value.values.filter { it.type.name == type }
        override suspend fun getModelsByStatus(status: ModelStatus) = rows.value.values.filter { it.status == status }
        override suspend fun insertModel(model: ModelEntity) { rows.value = rows.value + (model.id to model) }
        override suspend fun updateModel(model: ModelEntity) = insertModel(model)
        override suspend fun deleteModel(model: ModelEntity) { rows.value = rows.value - model.id }
        override suspend fun updateModelStatus(id: String, status: ModelStatus, updatedAt: Long) = Unit
        override suspend fun updateDownloadProgress(id: String, progress: Int) = Unit
    }

    private fun managerWith(dao: FakeModelDao = FakeModelDao()): Pair<ModelManager, File> {
        val filesDir = tmp.newFolder()
        val context = mock(Context::class.java)
        `when`(context.filesDir).thenReturn(filesDir)
        return ModelManager(context, dao, OkHttpClient()) to filesDir
    }

    @Test
    fun `pp_ocrv6_zh is registered as an optional OCR pack with exact pinned files and checksums`() {
        val entry = ModelManager.REGISTRY.single { it.id == Constants.PP_OCRV6_ZH_MODEL_ID }
        val extras = ModelManager.additionalFiles(Constants.PP_OCRV6_ZH_MODEL_ID)
        val base = "https://huggingface.co/artsaraiva/pp-ocrv6-zh-onnx/resolve/3a90ff0e4bf23b0fe31de020d0a5240c2be95e0c"

        assertEquals(ModelType.OCR, entry.type)
        assertFalse(entry.isRequired)
        assertEquals(Constants.PP_OCRV6_ZH_DET_MODEL, entry.fileName)
        assertEquals(1_780_590L, entry.fileSize)
        assertEquals("$base/det.onnx", entry.downloadUrl)
        assertEquals("193bab7a04fca699a6c82e6abb5b81bdb28177f0abd4062552b04908dafb19f8", entry.checksum)

        assertEquals(2, extras.size)
        assertEquals(Constants.PP_OCRV6_ZH_REC_MODEL, extras[0].fileName)
        assertEquals(21_159_378L, extras[0].size)
        assertEquals("$base/rec.onnx", extras[0].url)
        assertEquals("5435fd747c9e0efe15a96d0b378d5bd157e9492ed8fd80edf08f30d02fa24634", extras[0].checksum)

        assertEquals(Constants.PP_OCRV6_ZH_DICT_FILE, extras[1].fileName)
        assertEquals(74_947L, extras[1].size)
        assertEquals("$base/dict.txt", extras[1].url)
        assertEquals("b5f2bfe2bdd9448429e3e82b51c789775d9b42f2403d082b00662eb77e401c5d", extras[1].checksum)

        assertEquals(23_014_915L, ModelManager.totalSizeBytes(Constants.PP_OCRV6_ZH_MODEL_ID))
    }

    @Test
    fun `ocrModelIdFor derives pp_ocrv6_zh for Chinese and Hayai for Japanese and Korean`() {
        assertEquals(Constants.HAYAI_OCR_MODEL_ID, ModelManager.ocrModelIdFor(SourceLanguage.JAPANESE))
        assertEquals(Constants.HAYAI_OCR_MODEL_ID, ModelManager.ocrModelIdFor(SourceLanguage.KOREAN))
        assertEquals(Constants.PP_OCRV6_ZH_MODEL_ID, ModelManager.ocrModelIdFor(SourceLanguage.CHINESE))
    }

    @Test
    fun `ocrSpecFor returns PpOcrV6 spec only when READY and all three files exist on disk`() = runTest {
        val dao = FakeModelDao()
        val (manager, _) = managerWith(dao)
        val zh = ModelManager.REGISTRY.single { it.id == Constants.PP_OCRV6_ZH_MODEL_ID }
        dao.insertModel(zh)

        assertNull(manager.ocrSpecFor(SourceLanguage.CHINESE))

        dao.insertModel(zh.copy(status = ModelStatus.READY))
        assertNull("missing files on disk must not return a spec", manager.ocrSpecFor(SourceLanguage.CHINESE))

        val files = manager.modelFiles(zh).onEach { it.parentFile?.mkdirs(); it.writeText("data") }
        assertEquals(
            OcrModelSpec.PpOcrV6(files[0].absolutePath, files[1].absolutePath, files[2].absolutePath),
            manager.ocrSpecFor(SourceLanguage.CHINESE)
        )
    }

    @Test
    fun `ocrSpecFor returns Hayai spec for Japanese and Korean when READY on disk`() = runTest {
        val dao = FakeModelDao()
        val (manager, _) = managerWith(dao)
        val hayai = ModelManager.REGISTRY.single { it.id == Constants.HAYAI_OCR_MODEL_ID }
        dao.insertModel(hayai.copy(status = ModelStatus.READY))
        val files = manager.modelFiles(hayai).onEach { it.parentFile?.mkdirs(); it.writeText("data") }
        val expected = OcrModelSpec.Hayai(
            files[0].absolutePath,
            files[1].absolutePath,
            files[2].absolutePath,
            files[3].absolutePath
        )

        assertEquals(expected, manager.ocrSpecFor(SourceLanguage.JAPANESE))
        assertEquals(expected, manager.ocrSpecFor(SourceLanguage.KOREAN))
    }

    @Test
    fun `slotDeliverables includes pp_ocrv6_zh with Apache-2_0 licence and full pack size`() {
        val zh = slotDeliverables(ModelType.OCR).single { it.id == Constants.PP_OCRV6_ZH_MODEL_ID }

        assertEquals(23_014_915L, zh.sizeBytes)
        assertEquals("Apache-2.0 (PP-OCRv6)", zh.licence)
    }
}
