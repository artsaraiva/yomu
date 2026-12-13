package com.yomu.app.export

import com.google.gson.JsonParser
import com.yomu.app.export.YomitanDictionaryTest.Companion.word
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.zip.ZipFile

class YomitanShareTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val exportedAt = ZonedDateTime.of(2026, 12, 13, 14, 5, 30, 0, ZoneOffset.UTC)

    @Test
    fun `the zip holds exactly the index and the term bank`() {
        val zip = writeYomitanZip(listOf(word()), exportedAt, File(folder.root, "exports"))

        ZipFile(zip).use { file ->
            assertEquals(listOf("index.json", "term_bank_1.json"), file.entries().toList().map { it.name })
            val terms = file.getInputStream(file.getEntry("term_bank_1.json")).reader(Charsets.UTF_8).readText()
            assertEquals("食べる", JsonParser.parseString(terms).asJsonArray[0].asJsonArray[0].asString)
        }
    }

    @Test
    fun `the zip is named for the export and lands in the folder, which it creates`() {
        val exports = File(folder.root, "exports")

        val zip = writeYomitanZip(emptyList(), exportedAt, exports)

        assertEquals(exports, zip.parentFile)
        assertEquals("yomu-saved-words-yomitan-20261213-140530.zip", zip.name)
    }

    @Test
    fun `a new zip removes the earlier one but leaves other exports alone`() {
        val exports = File(folder.root, "exports").apply { mkdirs() }
        val earlier = writeYomitanZip(emptyList(), exportedAt.minusDays(1), exports)
        val other = File(exports, "another-export.txt").apply { writeText("not ours") }

        val next = writeYomitanZip(emptyList(), exportedAt, exports)

        assertNotEquals(earlier.name, next.name)
        assertEquals(listOf(next.name, other.name).sorted(), exports.list()?.sorted())
    }
}
