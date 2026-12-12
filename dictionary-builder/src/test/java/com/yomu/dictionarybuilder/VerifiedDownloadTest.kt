package com.yomu.dictionarybuilder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class VerifiedDownloadTest {
    @get:Rule val folder = TemporaryFolder()

    private val bytes = "jmdict".toByteArray()
    // printf jmdict | shasum -a 256
    private val sha256 = "f1edd0aa3a500f368ff5e359b5c64182eb5846a055c60bcb5b447765af206c25"
    private var fetches = 0
    private val download = VerifiedDownload { fetches++; bytes.inputStream() }

    @Test
    fun `a download that matches the checksum is kept`() {
        val target = File(folder.root, "jmdict.zip")

        download.fetch("https://example.test/jmdict.zip", sha256, target)

        assertEquals("jmdict", target.readText())
    }

    @Test
    fun `a download that does not match the checksum fails and leaves nothing`() {
        val target = File(folder.root, "jmdict.zip")

        val error = assertThrows(IllegalStateException::class.java) {
            download.fetch("https://example.test/jmdict.zip", "0".repeat(64), target)
        }

        assertTrue(error.message.orEmpty().contains(sha256))
        assertFalse(target.exists())
        assertEquals(listOf<String>(), folder.root.list().orEmpty().toList())
    }

    @Test
    fun `a file already there with the right checksum is not fetched again`() {
        val target = File(folder.root, "jmdict.zip").apply { writeBytes(bytes) }

        download.fetch("https://example.test/jmdict.zip", sha256, target)

        assertEquals(0, fetches)
    }

    @Test
    fun `a file already there with the wrong checksum is fetched again`() {
        val target = File(folder.root, "jmdict.zip").apply { writeText("stale") }

        download.fetch("https://example.test/jmdict.zip", sha256, target)

        assertEquals(1, fetches)
        assertEquals("jmdict", target.readText())
    }
}
