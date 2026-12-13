package com.yomu.app.export

import com.google.gson.JsonArray
import com.google.gson.JsonParser
import com.yomu.app.db.entities.SavedWordEntity
import com.yomu.app.export.YomitanDictionaryTest.Companion.word
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneOffset
import java.time.ZonedDateTime

class YomitanTermTest {

    private fun terms(vararg words: SavedWordEntity): JsonArray {
        val files = yomitanDictionaryFiles(words.toList(), ZonedDateTime.of(2026, 12, 13, 0, 0, 0, 0, ZoneOffset.UTC)).toMap()
        return JsonParser.parseString(String(files.getValue("term_bank_1.json"), Charsets.UTF_8)).asJsonArray
    }

    private fun term(word: SavedWordEntity): JsonArray = terms(word)[0].asJsonArray

    private fun rules(vararg partsOfSpeech: String, form: String = "食べる") =
        term(word(dictionaryForm = form, partsOfSpeech = partsOfSpeech.toList()))[3].asString

    private fun glossary(word: SavedWordEntity) = term(word)[5].asJsonArray[0].asJsonObject

    @Test
    fun `each saved word is one eight-field term`() {
        val term = term(word())

        assertEquals(8, term.size())
        assertEquals("食べる", term[0].asString)
        assertEquals("たべる", term[1].asString)
        assertEquals("v1 vt", term[2].asString)
        assertEquals("v1", term[3].asString)
        assertEquals(0, term[4].asInt)
        assertEquals(1358280L, term[6].asLong)
        assertEquals("", term[7].asString)
    }

    @Test
    fun `every saved word gets its own term`() {
        assertEquals(listOf("食べる", "特別"), terms(word(), word(dictionaryForm = "特別", reading = "とくべつ")).map { it.asJsonArray[0].asString })
    }

    @Test
    fun `a word written in kana leaves the reading empty`() {
        assertEquals("", term(word(dictionaryForm = "すごい", reading = "すごい"))[1].asString)
    }

    @Test
    fun `godan verb codes deinflect as v5`() {
        assertEquals("v5", rules("v5k", "vi"))
        assertEquals("v5", rules("v5k-s"))
    }

    @Test
    fun `ichidan, kuru, suru and i-adjective codes keep Yomitan's names`() {
        assertEquals("v1", rules("v1-s"))
        assertEquals("vk", rules("vk", form = "来る"))
        assertEquals("vs", rules("vs-i", form = "勉強する"))
        assertEquals("adj-i", rules("adj-i", form = "すごい"))
    }

    @Test
    fun `a noun that takes suru gets no rule, since the saved form has no suru to inflect`() {
        assertEquals("", rules("n", "vs", form = "勉強"))
    }

    @Test
    fun `words that do not inflect get an empty rule`() {
        assertEquals("", rules("n", "adj-na", form = "特別"))
    }

    @Test
    fun `definition tags list each part of speech once`() {
        val word = word(partsOfSpeech = listOf("v1", "vt")).let { it.copy(senses = it.senses + it.senses) }

        assertEquals("v1 vt", term(word)[2].asString)
    }

    @Test
    fun `the glossary lists the senses, then the sentence, then its translation`() {
        val content = glossary(word())["content"].asJsonArray

        assertEquals("structured-content", glossary(word())["type"].asString)
        val senses = content[0].asJsonObject
        assertEquals("ol", senses["tag"].asString)
        assertEquals(listOf("to eat", "to live on; to subsist on"), senses["content"].asJsonArray.map { it.asJsonObject["content"].asString })
        assertEquals(listOf("li", "li"), senses["content"].asJsonArray.map { it.asJsonObject["tag"].asString })
        assertEquals("div", content[1].asJsonObject["tag"].asString)
        assertEquals("ja", content[1].asJsonObject["lang"].asString)
        assertEquals("もう食べた？", content[1].asJsonObject["content"].asString)
        assertEquals("Did you already eat?", content[2].asJsonObject["content"].asString)
    }

    @Test
    fun `line breaks in the sentence and translation become br tags`() {
        val content = glossary(word(sentence = "えっ\nなに？", translation = "Huh?\nWhat?"))["content"].asJsonArray

        assertEquals("""["えっ",{"tag":"br"},"なに？"]""", content[1].asJsonObject["content"].toString())
        assertEquals("""["Huh?",{"tag":"br"},"What?"]""", content[2].asJsonObject["content"].toString())
    }

    @Test
    fun `quotes, backslashes and markup in the sentence survive as text`() {
        val sentence = """「"ok"」 \ <b>&amp;</b> 😀"""
        val translation = """He said "no" \n </script>"""

        val content = glossary(word(sentence = sentence, translation = translation))["content"].asJsonArray

        assertEquals(sentence, content[1].asJsonObject["content"].asString)
        assertEquals(translation, content[2].asJsonObject["content"].asString)
    }

    @Test
    fun `an empty translation leaves only the senses and the sentence`() {
        assertEquals(2, glossary(word(translation = ""))["content"].asJsonArray.size())
    }
}
