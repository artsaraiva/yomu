package com.yomu.app.service

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.MessageDigest

/** A model file resumes from the partial a pause, a lost connection or a failure left behind (#664). */
class ResumableDownloadTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val server = MockWebServer().apply { start() }
    private val download = ResumableDownload(OkHttpClient())
    private val content = ByteArray(64 * 1024) { (it % 251).toByte() }
    private val checksum = sha256(content)
    private val file by lazy { File(tmp.root, "model.gguf") }
    private val partial by lazy { ResumableDownload.partialOf(file) }
    private val url by lazy { server.url("/model.gguf").toString() }

    @After
    fun stop() = server.shutdown()

    @Test
    fun `a dropped connection keeps the partial and the next try asks only for the rest with If-Range`() = runBlocking {
        server.enqueue(
            MockResponse().setBody(Buffer().write(content)).setHeader("ETag", "\"v1\"")
                .setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY)
        )
        runCatching { download.fetch(url, file, checksum) {} }.onSuccess { assertFalse(it) }
        server.takeRequest()
        val kept = partial.length()
        assertTrue("some bytes arrived before the drop", kept in 1 until content.size)
        assertFalse(file.exists())

        server.enqueue(rest(kept.toInt()))
        assertTrue(download.fetch(url, file, checksum) {})

        val resumed = server.takeRequest()
        assertEquals("bytes=$kept-", resumed.getHeader("Range"))
        assertEquals("\"v1\"", resumed.getHeader("If-Range"))
        assertArrayEquals(content, file.readBytes())
        assertTrue(ResumableDownload.leftovers(file).none { it.exists() })
    }

    @Test
    fun `progress resumes from the partial's size, not from zero`() = runBlocking {
        partial.writeBytes(content.copyOf(40_000))
        server.enqueue(rest(40_000))
        val reported = mutableListOf<Long>()

        assertTrue(download.fetch(url, file, checksum) { reported += it })

        assertEquals(40_000L, reported.first())
        assertTrue(reported.zipWithNext().all { (a, b) -> b >= a })
        assertEquals(content.size.toLong(), reported.last())
    }

    @Test
    fun `a server that ignores Range sends the whole file, which replaces the partial`() = runBlocking {
        partial.writeBytes(content.copyOf(10_000))
        server.enqueue(MockResponse().setBody(Buffer().write(content)))

        assertTrue(download.fetch(url, file, checksum) {})

        assertEquals("bytes=10000-", server.takeRequest().getHeader("Range"))
        assertArrayEquals(content, file.readBytes())
    }

    @Test
    fun `a file changed since the partial began comes whole, under its new validator`() = runBlocking {
        val changed = ByteArray(content.size) { (it % 13).toByte() }
        partial.writeBytes(content.copyOf(10_000))
        ResumableDownload.validatorOf(file).writeText("\"v1\"")
        // If-Range no longer matches, so the server answers 200 with the new file.
        server.enqueue(MockResponse().setBody(Buffer().write(changed)).setHeader("ETag", "\"v2\""))

        assertTrue(download.fetch(url, file, sha256(changed)) {})

        assertEquals("\"v1\"", server.takeRequest().getHeader("If-Range"))
        assertArrayEquals(changed, file.readBytes())
    }

    @Test
    fun `an unsatisfiable range on a whole partial checks it and keeps it when it matches`() = runBlocking {
        partial.writeBytes(content)
        server.enqueue(MockResponse().setResponseCode(416))

        assertTrue(download.fetch(url, file, checksum) {})

        assertEquals(1, server.requestCount)
        assertArrayEquals(content, file.readBytes())
    }

    @Test
    fun `an unsatisfiable range on a bad partial deletes it and starts over`() = runBlocking {
        partial.writeBytes(ByteArray(content.size + 10))
        server.enqueue(MockResponse().setResponseCode(416))
        server.enqueue(MockResponse().setBody(Buffer().write(content)))

        assertTrue(download.fetch(url, file, checksum) {})

        server.takeRequest()
        assertNull(server.takeRequest().getHeader("Range"))
        assertArrayEquals(content, file.readBytes())
    }

    @Test
    fun `a resumed file that fails its checksum is deleted with its validator`() = runBlocking {
        partial.writeBytes(ByteArray(10_000))
        ResumableDownload.validatorOf(file).writeText("\"v1\"")
        server.enqueue(rest(10_000))

        assertFalse(download.fetch(url, file, checksum) {})

        assertFalse(file.exists())
        assertTrue(ResumableDownload.leftovers(file).none { it.exists() })
    }

    @Test
    fun `without an ETag the resume names Last-Modified`() = runBlocking {
        val lastModified = "Wed, 21 Oct 2026 07:28:00 GMT"
        server.enqueue(
            MockResponse().setBody(Buffer().write(content)).setHeader("Last-Modified", lastModified)
                .setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY)
        )
        runCatching { download.fetch(url, file, checksum) {} }
        val kept = partial.length().toInt()
        server.enqueue(rest(kept))

        assertTrue(download.fetch(url, file, checksum) {})

        server.takeRequest()
        assertEquals(lastModified, server.takeRequest().getHeader("If-Range"))
    }

    @Test
    fun `a finished file that passes its checksum is kept without a request`() = runBlocking {
        file.writeBytes(content)

        assertTrue(download.fetch(url, file, checksum) {})

        assertEquals(0, server.requestCount)
    }

    @Test
    fun `a failed request keeps the partial for the next try`() = runBlocking {
        partial.writeBytes(content.copyOf(10_000))
        server.enqueue(MockResponse().setResponseCode(503))

        assertFalse(download.fetch(url, file, checksum) {})

        assertEquals(10_000L, partial.length())
    }

    @Test
    fun `a 206 that starts somewhere else drops the partial so the next try starts clean`() = runBlocking {
        partial.writeBytes(content.copyOf(10_000))
        ResumableDownload.validatorOf(file).writeText("\"v1\"")
        server.enqueue(rest(20_000))

        assertFalse(download.fetch(url, file, checksum) {})

        assertTrue(ResumableDownload.leftovers(file).none { it.exists() })
    }

    @Test
    fun `a 206 with no Content-Range drops the partial`() = runBlocking {
        partial.writeBytes(content.copyOf(10_000))
        server.enqueue(MockResponse().setResponseCode(206).setBody(Buffer().write(content.copyOfRange(10_000, content.size))))

        assertFalse(download.fetch(url, file, checksum) {})

        assertTrue(ResumableDownload.leftovers(file).none { it.exists() })
    }

    @Test
    fun `a weak ETag is never sent as If-Range`() = runBlocking {
        server.enqueue(
            MockResponse().setBody(Buffer().write(content)).setHeader("ETag", "W/\"v1\"")
                .setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY)
        )
        runCatching { download.fetch(url, file, checksum) {} }
        server.enqueue(rest(partial.length().toInt()))

        assertTrue(download.fetch(url, file, checksum) {})

        server.takeRequest()
        assertNull(server.takeRequest().getHeader("If-Range"))
    }

    @Test
    fun `a validator no header can carry is dropped and the resume goes without If-Range`() = runBlocking {
        partial.writeBytes(content.copyOf(10_000))
        ResumableDownload.validatorOf(file).writeText("\"ünïcode\"")
        server.enqueue(rest(10_000))

        assertTrue(download.fetch(url, file, checksum) {})

        val resumed = server.takeRequest()
        assertEquals("bytes=10000-", resumed.getHeader("Range"))
        assertNull(resumed.getHeader("If-Range"))
    }

    @Test
    fun `a whole-file answer empties the old partial before it records the new validator`() = runBlocking {
        partial.writeBytes(content.copyOf(10_000))
        // A validator that can't be written stands in for a kill between the two steps.
        File(ResumableDownload.validatorOf(file), "blocker").apply { parentFile?.mkdirs() }.writeText("")
        server.enqueue(MockResponse().setBody(Buffer().write(content)).setHeader("ETag", "\"v2\""))

        runCatching { download.fetch(url, file, checksum) {} }

        assertEquals(0L, partial.length())
    }

    @Test
    fun `a finished file drops a validator left beside it`() = runBlocking {
        file.writeBytes(content)
        ResumableDownload.validatorOf(file).writeText("\"v1\"")

        assertTrue(download.fetch(url, file, checksum) {})

        assertFalse(ResumableDownload.validatorOf(file).exists())
    }

    /** The bytes of [content] from [from] on, as a 206. */
    private fun rest(from: Int) = MockResponse().setResponseCode(206)
        .setHeader("Content-Range", "bytes $from-${content.size - 1}/${content.size}")
        .setBody(Buffer().write(content.copyOfRange(from, content.size)))

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
