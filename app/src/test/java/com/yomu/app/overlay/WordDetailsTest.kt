package com.yomu.app.overlay

import com.yomu.core.learning.DictionaryEntry
import com.yomu.core.learning.DictionaryTag
import com.yomu.core.learning.Sense
import com.yomu.core.learning.Word
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WordDetailsTest {

    @Test
    fun `an entry shows the form looked up, its reading and each sense numbered with its glosses joined`() {
        val lines = entryLines(word(TABERU))

        assertEquals(1, lines.size)
        assertEquals("食べる", lines[0].headword)
        assertEquals("たべる", lines[0].reading)
        assertEquals(
            listOf(
                SenseLine(1, "Ichidan verb, transitive verb", "to eat"),
                SenseLine(2, null, "to live on (e.g. a salary); to live off; to subsist on")
            ),
            lines[0].senses
        )
    }

    @Test
    fun `parts of speech show again only where they change`() {
        val entry = entry(
            kanji = listOf("今日"),
            readings = listOf("きょう"),
            Sense(listOf("today"), listOf(NOUN)),
            Sense(listOf("these days"), listOf(NOUN)),
            Sense(listOf("now"), listOf(ADVERB))
        )

        val senses = entryLines(word(entry, form = "今日")).single().senses

        assertEquals(listOf("noun (common)", null, "adverb (fukushi)"), senses.map { it.partsOfSpeech })
    }

    @Test
    fun `a sense's labels follow its meaning`() {
        val entry = entry(
            kanji = listOf("為る"),
            readings = listOf("する"),
            Sense(listOf("to do"), emptyList(), listOf(DictionaryTag("uk", "word usually written using kana alone")))
        )

        assertEquals("to do (word usually written using kana alone)", entryLines(word(entry, form = "する")).single().senses.single().meaning)
    }

    @Test
    fun `a kana-only form has no separate reading`() {
        val entry = entry(kanji = emptyList(), readings = listOf("ケーキ"), Sense(listOf("cake"), listOf(NOUN)))

        val lines = entryLines(word(entry, form = "ケーキ")).single()

        assertEquals("ケーキ", lines.headword)
        assertNull(lines.reading)
    }

    @Test
    fun `the headword is the form the word was looked up by, else the entry's first form`() {
        val entry = entry(kanji = listOf("為る"), readings = listOf("する"), Sense(listOf("to do"), emptyList()))

        assertEquals("する", entryLines(word(entry, form = "する")).single().headword)
        assertEquals("為る", entryLines(word(entry, form = "した")).single().headword)
    }

    @Test
    fun `only the first few entries and the first few senses of each show`() {
        val senses = (1..9).map { Sense(listOf("sense $it"), emptyList()) }.toTypedArray()
        val entries = (1..5).map { entry(listOf("機関"), listOf("きかん"), *senses) }

        val lines = entryLines(Word("機関", 0, 2, "きかん", "機関", entries))

        assertEquals(MAX_ENTRIES, lines.size)
        assertEquals((1..MAX_SENSES).toList(), lines[0].senses.map { it.number })
    }

    @Test
    fun `a word with no entries has no lines`() {
        assertEquals(emptyList<EntryLines>(), entryLines(Word("ぽ", 0, 1, null, "ぽ", emptyList())))
    }

    private fun word(entry: DictionaryEntry, form: String = "食べる") = Word(form, 0, form.length, null, form, listOf(entry))

    private fun entry(kanji: List<String>, readings: List<String>, vararg senses: Sense) =
        DictionaryEntry(1, kanji, readings, true, senses.toList())

    private companion object {
        val NOUN = DictionaryTag("n", "noun (common)")
        val ADVERB = DictionaryTag("adv", "adverb (fukushi)")
        val TABERU = DictionaryEntry(
            1358280,
            listOf("食べる", "喰べる"),
            listOf("たべる"),
            true,
            listOf(
                Sense(listOf("to eat"), listOf(DictionaryTag("v1", "Ichidan verb"), DictionaryTag("vt", "transitive verb"))),
                Sense(
                    listOf("to live on (e.g. a salary)", "to live off", "to subsist on"),
                    listOf(DictionaryTag("v1", "Ichidan verb"), DictionaryTag("vt", "transitive verb"))
                )
            )
        )
    }
}
