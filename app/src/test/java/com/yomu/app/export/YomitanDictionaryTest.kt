package com.yomu.app.export

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.yomu.app.db.entities.SavedWordEntity
import com.yomu.core.learning.DictionaryTag
import com.yomu.core.learning.Sense
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneOffset
import java.time.ZonedDateTime

class YomitanDictionaryTest {

    private val exportedAt = ZonedDateTime.of(2026, 12, 13, 14, 5, 30, 0, ZoneOffset.ofHours(9))

    private fun index(words: List<SavedWordEntity> = emptyList()): JsonObject =
        JsonParser.parseString(file(words, "index.json")).asJsonObject

    private fun file(words: List<SavedWordEntity>, name: String): String =
        String(yomitanDictionaryFiles(words, exportedAt).toMap().getValue(name), Charsets.UTF_8)

    @Test
    fun `the index is format 3 with the export time in its title and as its revision`() {
        val index = index()

        assertEquals(3, index["format"].asInt)
        assertEquals("Yomu saved words 2026-12-13 14:05", index["title"].asString)
        assertEquals("2026-12-13T05:05:30Z", index["revision"].asString)
        assertEquals(false, index["sequenced"].asBoolean)
        assertEquals("Yomu", index["author"].asString)
        assertEquals("ja", index["sourceLanguage"].asString)
        assertEquals("en", index["targetLanguage"].asString)
    }

    @Test
    fun `the index credits JMdict and describes the words`() {
        val index = index()

        assertEquals(true, index["attribution"].asString.contains("JMdict"))
        assertEquals(true, index["attribution"].asString.contains("EDRDG"))
        assertEquals(true, index["description"].asString.isNotBlank())
    }

    @Test
    fun `the dictionary is exactly an index and one term bank`() {
        assertEquals(listOf("index.json", "term_bank_1.json"), yomitanDictionaryFiles(emptyList(), exportedAt).map { it.first })
    }

    @Test
    fun `no saved words make an empty term bank`() {
        assertEquals(JsonArray(), JsonParser.parseString(file(emptyList(), "term_bank_1.json")))
    }

    companion object {
        fun word(
            dictionaryForm: String = "食べる",
            reading: String = "たべる",
            partsOfSpeech: List<String> = listOf("v1", "vt"),
            sentence: String = "もう食べた？",
            translation: String = "Did you already eat?",
            entryId: Long = 1358280
        ) = SavedWordEntity(
            dictionaryForm = dictionaryForm,
            reading = reading,
            senses = listOf(
                Sense(listOf("to eat"), partsOfSpeech.map { DictionaryTag(it, "description of $it") }),
                Sense(listOf("to live on", "to subsist on"), emptyList())
            ),
            entryId = entryId,
            sentence = sentence,
            translation = translation,
            sourceLanguage = "ja",
            savedAt = 0
        )
    }
}
