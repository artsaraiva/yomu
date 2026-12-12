package com.yomu.app.service

import android.content.Context
import com.yomu.app.db.ModelDao
import com.yomu.app.db.entities.ModelEntity
import com.yomu.app.db.entities.ModelStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import okio.buffer
import okio.source
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class ModelManagerDownloadTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val dao = RecordingModelDao()

    private val endlessDownload = endlessClient()

    private val context = mock(Context::class.java)
    // Without the app's logger: a resumed request logs its answer, and android.util.Log throws in a unit test.
    private val manager = ModelManager(context, dao, ResumableDownload(endlessDownload))

    @Test
    fun `a download does not check which network is connected`() = runBlocking<Unit> {
        manager.downloadModel("model")

        verify(context, never()).getSystemService(Context.CONNECTIVITY_SERVICE)
    }

    @Test
    fun `cancelling a download keeps its partial file for the next try and makes the model available again`() = runBlocking {
        val primary = File(tmp.root, "model.onnx")
        val tasks = listOf(ModelManager.DownloadTask(primary, "https://example.com/model.onnx", "", 1_000L))
        val started = CompletableDeferred<Unit>()

        val download = launch { manager.downloadTasks("model", tasks) { if (it.bytesDownloaded > 0) started.complete(Unit) } }
        started.await()
        withTimeout(5_000) { download.cancelAndJoin() }

        assertTrue(ResumableDownload.partialOf(primary).length() > 0)
        assertFalse(primary.exists())
        assertEquals(ModelStatus.AVAILABLE, dao.statuses["model"])
    }

    @Test
    fun `a cancel that lands while a finished file is checked keeps the verified file`() = runBlocking {
        val server = MockWebServer().apply {
            enqueue(MockResponse().setBody("weights"))
            start()
        }
        val first = File(tmp.root, "model.onnx")
        val second = File(tmp.root, "decoder.onnx")
        lateinit var download: Job
        // The checksum blocks; the cancel takes effect at the next suspending call after it, as a pause does.
        val checking = ModelManager(context, dao, ResumableDownload(OkHttpClient(), checksumOf = { file ->
            download.cancel()
            ResumableDownload.sha256(file)
        }))
        val tasks = listOf(
            ModelManager.DownloadTask(first, server.url("/model.onnx").toString(), WEIGHTS_SHA256, 7L),
            ModelManager.DownloadTask(second, server.url("/decoder.onnx").toString(), WEIGHTS_SHA256, 7L)
        )

        download = launch(Dispatchers.IO) { checking.downloadTasks("model", tasks) {} }
        withTimeout(5_000) { download.join() }

        assertEquals("weights", first.readText())
        assertEquals(ModelStatus.AVAILABLE, dao.statuses["model"])
        server.shutdown()
    }

    @Test
    fun `a resumed model reports progress from the bytes already on disk`() = runBlocking {
        val server = MockWebServer().apply {
            enqueue(
                MockResponse().setResponseCode(206).setHeader("Content-Range", "bytes 4-6/7").setBody("hts")
            )
            start()
        }
        val first = File(tmp.root, "model.onnx").apply { writeText("finished") }
        val second = File(tmp.root, "decoder.onnx")
        ResumableDownload.partialOf(second).writeText("weig")
        val tasks = listOf(
            ModelManager.DownloadTask(first, server.url("/model.onnx").toString(), "", 8L),
            ModelManager.DownloadTask(second, server.url("/decoder.onnx").toString(), "", 7L)
        )
        val reported = mutableListOf<Long>()

        assertTrue(ModelManager(context, dao, ResumableDownload(OkHttpClient())).downloadTasks("model", tasks) { reported += it.bytesDownloaded })

        assertEquals(12L, reported.first())
        assertEquals(15L, reported.last())
        assertEquals("weights", second.readText())
        server.shutdown()
    }

    @Test
    fun `a second download of a model already downloading waits for it and then finds the file finished`() = runBlocking {
        // Seven bytes, one every 100 ms: the first download is still running when the second one asks.
        val server = MockWebServer().apply {
            enqueue(MockResponse().setBody("weights").throttleBody(1, 100, TimeUnit.MILLISECONDS))
            start()
        }
        val resumable = ModelManager(context, dao, ResumableDownload(OkHttpClient()))
        val file = File(tmp.root, "model.onnx")
        val tasks = listOf(ModelManager.DownloadTask(file, server.url("/model.onnx").toString(), WEIGHTS_SHA256, 7L))
        val started = CompletableDeferred<Unit>()
        val first = async(Dispatchers.IO) { resumable.downloadTasks("model", tasks) { if (it.bytesDownloaded > 0) started.complete(Unit) } }
        withTimeout(5_000) { started.await() }

        val second = withTimeout(5_000) { resumable.downloadTasks("model", tasks) {} }

        assertTrue(withTimeout(5_000) { first.await() })
        assertTrue(second)
        assertEquals(1, server.requestCount)
        assertEquals("weights", file.readText())
        server.shutdown()
    }

    @Test
    fun `a download waiting on a cancelled one marks the model downloading once it runs`() = runBlocking {
        val file = File(tmp.root, "model.onnx")
        val tasks = listOf(ModelManager.DownloadTask(file, "https://example.com/model.onnx", "", 1_000L))
        val firstStarted = CompletableDeferred<Unit>()
        val secondStarted = CompletableDeferred<Unit>()
        val first = launch(Dispatchers.IO) { manager.downloadTasks("model", tasks) { if (it.bytesDownloaded > 0) firstStarted.complete(Unit) } }
        withTimeout(5_000) { firstStarted.await() }
        // The endless server ignores the Range and sends the whole file, so the partial restarts from zero. Bytes after
        // that restart come from the second download's own response, past every step that could fail it.
        var restarted = false
        val second = launch(Dispatchers.IO) {
            manager.downloadTasks("model", tasks) {
                if (it.bytesDownloaded == 0L) restarted = true
                if (restarted && it.bytesDownloaded > 0) secondStarted.complete(Unit)
            }
        }

        withTimeout(5_000) { first.cancelAndJoin() }
        withTimeout(5_000) { secondStarted.await() }

        assertTrue(second.isActive)
        assertEquals(ModelStatus.DOWNLOADING, dao.statuses["model"])
        withTimeout(5_000) { second.cancelAndJoin() }
    }

    @Test
    fun `a download waiting on one that finished the model returns without checking its files again`() = runBlocking {
        val server = MockWebServer().apply {
            enqueue(MockResponse().setBody("weights").throttleBody(1, 100, TimeUnit.MILLISECONDS))
            start()
        }
        var checks = 0
        val counting = ModelManager(context, dao, ResumableDownload(OkHttpClient(), checksumOf = { checks++; ResumableDownload.sha256(it) }))
        val file = File(tmp.root, "model.onnx")
        val tasks = listOf(ModelManager.DownloadTask(file, server.url("/model.onnx").toString(), WEIGHTS_SHA256, 7L))
        val started = CompletableDeferred<Unit>()
        val first = async(Dispatchers.IO) { counting.downloadTasks("model", tasks) { if (it.bytesDownloaded > 0) started.complete(Unit) } }
        withTimeout(5_000) { started.await() }

        assertTrue(withTimeout(5_000) { counting.downloadTasks("model", tasks) {} })

        assertTrue(withTimeout(5_000) { first.await() })
        assertEquals(1, checks)
        server.shutdown()
    }

    @Test
    fun `cancelling a download stalled on the network stops it without waiting for the read timeout`() = runBlocking<Unit> {
        // A lost network leaves the read blocked: one byte arrives, then nothing for longer than the test allows.
        val server = MockWebServer().apply {
            enqueue(MockResponse().setBody(Buffer().write(ByteArray(1_000))).throttleBody(1, 60, TimeUnit.SECONDS))
            start()
        }
        val stalled = ModelManager(context, dao, OkHttpClient.Builder().readTimeout(60, TimeUnit.SECONDS).build())
        val partial = File(tmp.root, "model.onnx")
        val tasks = listOf(ModelManager.DownloadTask(partial, server.url("/model.onnx").toString(), "", 1_000L))
        val started = CompletableDeferred<Unit>()

        val download = launch(Dispatchers.IO) { stalled.downloadTasks("model", tasks) { if (it.bytesDownloaded > 0) started.complete(Unit) } }
        withTimeout(5_000) { started.await() }
        withTimeout(2_000) { download.cancelAndJoin() }

        // The broken read ends as a cancellation, not a failure: the partial file stays and the model is available again.
        assertEquals(1L, ResumableDownload.partialOf(partial).length())
        assertEquals(ModelStatus.AVAILABLE, dao.statuses["model"])
        // Its throttled writer sleeps past the wait shutdown allows, which is the server's to give up on, not the download's.
        runCatching { server.shutdown() }
    }

    companion object {
        /** A server whose file never ends, so a download runs until it is cancelled. */
        fun endlessClient(): OkHttpClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(EndlessStream().source().buffer().asResponseBody())
                    .build()
            }
            .build()

        private val WEIGHTS_SHA256 = sha256Hex("weights".toByteArray())

        private fun sha256Hex(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    }

    private class EndlessStream : InputStream() {
        override fun read(): Int = 0
        override fun read(b: ByteArray, off: Int, len: Int): Int = len
    }

    private class RecordingModelDao : ModelDao {
        // Downloads write these on IO threads while the test reads them.
        val statuses = ConcurrentHashMap<String, ModelStatus>()
        val progress = ConcurrentHashMap<String, Int>()

        override fun getAllModels(): Flow<List<ModelEntity>> = flowOf(emptyList())
        /** A row for each model a download has given a status, so a waiting download can see one turn READY. */
        override suspend fun getModelById(id: String): ModelEntity? =
            statuses[id]?.let { ModelManager.REGISTRY.first().copy(id = id, status = it) }
        override suspend fun getModelsByType(type: String): List<ModelEntity> = emptyList()
        override suspend fun getModelsByStatus(status: ModelStatus): List<ModelEntity> = emptyList()
        override suspend fun insertModel(model: ModelEntity) = Unit
        override suspend fun updateModel(model: ModelEntity) = Unit
        override suspend fun deleteModel(model: ModelEntity) = Unit
        override suspend fun updateModelStatus(id: String, status: ModelStatus, updatedAt: Long) {
            statuses[id] = status
        }
        override suspend fun updateDownloadProgress(id: String, progress: Int) {
            this.progress[id] = progress
        }
    }
}
