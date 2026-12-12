package com.yomu.core.learning

import org.junit.Assert.assertEquals
import org.junit.Test

class DictionaryCodecTest {
    private val tags = mapOf("v1" to "Ichidan verb", "vt" to "transitive verb", "uk" to "usually written in kana", "med" to "medicine")

    @Test
    fun `forms come back as they went in`() {
        val forms = listOf("食べる", "喰べる")

        assertEquals(forms, DictionaryCodec.decodeForms(DictionaryCodec.encodeForms(forms)))
    }

    @Test
    fun `no forms come back as none`() {
        assertEquals(emptyList<String>(), DictionaryCodec.decodeForms(DictionaryCodec.encodeForms(emptyList())))
    }

    @Test
    fun `senses come back with their tags described`() {
        val senses = listOf(
            Sense(listOf("to eat"), listOf(tag("v1"), tag("vt")), labels = listOf(tag("uk")), notes = listOf("sometimes rude")),
            Sense(listOf("to live on (e.g. a salary)", "to live off"), listOf(tag("v1")), labels = listOf(tag("med")))
        )

        val encoded = DictionaryCodec.encodeSenses(senses.map { s -> s.copy(partsOfSpeech = s.partsOfSpeech.map { it.copy(description = "") }) })

        assertEquals(senses, DictionaryCodec.decodeSenses(encoded, tags))
    }

    @Test
    fun `a sense with no tags or notes comes back empty there`() {
        val senses = listOf(Sense(listOf("hello"), emptyList()))

        assertEquals(senses, DictionaryCodec.decodeSenses(DictionaryCodec.encodeSenses(senses), tags))
    }

    @Test
    fun `a tag missing from the table is described by its code`() {
        val senses = listOf(Sense(listOf("x"), listOf(DictionaryTag("new-tag", ""))))

        assertEquals(DictionaryTag("new-tag", "new-tag"), DictionaryCodec.decodeSenses(DictionaryCodec.encodeSenses(senses), tags).single().partsOfSpeech.single())
    }

    private fun tag(code: String) = DictionaryTag(code, tags.getValue(code))
}
