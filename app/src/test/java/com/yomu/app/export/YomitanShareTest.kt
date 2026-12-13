package com.yomu.app.export

import com.google.gson.JsonParser
import com.yomu.app.export.YomitanDictionaryTest.Companion.word
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.zip.ZipInputStream

class YomitanShareTest {

    private val exportedAt = ZonedDateTime.of(2026, 12, 13, 14, 5, 30, 0, ZoneOffset.UTC)

    private fun entries(zip: ByteArray): Map<String, String> {
        val entries = linkedMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(zip)).use { input ->
            generateSequence { input.nextEntry }.forEach { entries[it.name] = input.readBytes().toString(Charsets.UTF_8) }
        }
        return entries
    }

    @Test
    fun `the zip holds exactly the index and the term bank`() {
        assertEquals(listOf("index.json", "term_bank_1.json"), entries(yomitanZip(listOf(word()), exportedAt)).keys.toList())
    }

    @Test
    fun `the zip's term bank carries the saved words`() {
        val terms = entries(yomitanZip(listOf(word()), exportedAt)).getValue("term_bank_1.json")

        assertEquals("食べる", JsonParser.parseString(terms).asJsonArray[0].asJsonArray[0].asString)
    }

    @Test
    fun `the zip is named for the time of the export`() {
        assertEquals("yomu-saved-words-yomitan-20261213-140530.zip", yomitanZipName(exportedAt))
    }
}
