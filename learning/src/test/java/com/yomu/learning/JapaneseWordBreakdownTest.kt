package com.yomu.learning

import com.atilika.kuromoji.ipadic.Tokenizer
import com.yomu.core.SourceLanguage
import com.yomu.core.learning.Word
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** Breakdowns of real sentences, looked up in a database built from a few real JMdict entries. */
@RunWith(RobolectricTestRunner::class)
class JapaneseWordBreakdownTest {
    private var built = 0
    private val fixture = File(System.getProperty("jmdict.fixture").orEmpty())

    private fun TestScope.breakdown(): JapaneseWordBreakdown {
        val dispatcher = StandardTestDispatcher(testScheduler)
        return JapaneseWordBreakdown(JmdictDictionary({ fixture }, dispatcher), { built++; tokenizer }, dispatcher)
    }

    private suspend fun JapaneseWordBreakdown.words(text: String) = breakDown(text, SourceLanguage.JAPANESE)

    private fun List<Word>.word(surface: String) = single { it.surface == surface }

    @Test
    fun `a kanji word gets its reading in hiragana and its entry`() = runTest {
        val today = breakdown().words("今日は晴れ").word("今日")

        assertEquals("きょう", today.reading)
        assertEquals("今日", today.dictionaryForm)
        assertEquals(listOf(1579110L), today.entries.map { it.id })
    }

    @Test
    fun `a conjugated verb is one word found by its dictionary form`() = runTest {
        val ate = breakdown().words("ケーキを食べられた！").word("食べられた")

        assertEquals("食べる", ate.dictionaryForm)
        assertEquals("たべられた", ate.reading)
        assertEquals(listOf(1358280L), ate.entries.map { it.id })
    }

    @Test
    fun `te-iru stays with its verb`() = runTest {
        val moving = breakdown().words("機関が動いている").word("動いている")

        assertEquals("動く", moving.dictionaryForm)
        assertEquals(listOf(1451210L), moving.entries.map { it.id })
    }

    @Test
    fun `an expression over several tokens is one word`() = runTest {
        val words = breakdown().words("今日は気になった。")

        assertEquals(listOf("今日", "は", "気になった", "。"), words.map { it.surface })
        assertEquals("気になる", words.word("気になった").dictionaryForm)
        assertEquals(listOf(1221690L), words.word("気になった").entries.map { it.id })
    }

    @Test
    fun `a topic particle never joins the word before it`() = runTest {
        val words = breakdown().words("今日は")

        assertEquals(listOf("今日", "は"), words.map { it.surface })
    }

    @Test
    fun `the reading picks the matching entry first`() = runTest {
        val engine = breakdown().words("機関が動く").word("機関")

        assertEquals("きかん", engine.reading)
        assertEquals(1220870L, engine.entries.first().id)
    }

    @Test
    fun `a kana verb puts the entry of its part of speech first`() = runTest {
        // 射る, 炒る, 要る and 居る all read いる; only 居る is an ichidan verb usually written in kana.
        val be = breakdown().words("犬がいる").word("いる")

        assertEquals(1577980L, be.entries.first().id)
    }

    @Test
    fun `a kana word puts the entry usually written in kana first`() = runTest {
        // Each has an older entry first in the dictionary: 繰る (a godan verb), 看る (also ichidan), 琴.
        val words = breakdown().words("友達がくる。テレビをみる。そのこと")

        assertEquals(1547720L, words.word("くる").entries.first().id)
        assertEquals(1259290L, words.word("みる").entries.first().id)
        assertEquals(1313580L, words.word("こと").entries.first().id)
    }

    @Test
    fun `a kana word keeps every entry the dictionary has`() = runTest {
        val be = breakdown().words("いる").single()

        assertEquals(setOf(1322180L, 1391500L, 1546640L, 1577980L), be.entries.map { it.id }.toSet())
    }

    @Test
    fun `punctuation and spaces have no reading and no entries`() = runTest {
        val words = breakdown().words("おい、待て！ 今日")

        listOf("、", "！", " ").forEach { mark ->
            val word = words.word(mark)
            assertNull(word.reading)
            assertEquals(mark, word.dictionaryForm)
            assertEquals(emptyList<Long>(), word.entries.map { it.id })
        }
    }

    @Test
    fun `a kana-only word is found but has no reading`() = runTest {
        val words = breakdown().words("ケーキとからくりだ")

        assertNull(words.word("ケーキ").reading)
        assertEquals(listOf(1047860L), words.word("ケーキ").entries.map { it.id })
        assertNull(words.word("からくり").reading)
        assertEquals(listOf(1003010L), words.word("からくり").entries.map { it.id })
    }

    @Test
    fun `a word the dictionary lacks keeps its dictionary form without entries`() = runTest {
        val word = breakdown().words("走った").single()

        assertEquals("走る", word.dictionaryForm)
        assertEquals("はしった", word.reading)
        assertEquals(emptyList<Long>(), word.entries.map { it.id })
    }

    @Test
    fun `words carry their place in the text`() = runTest {
        val text = "今日は、ケーキを食べられた！"

        val words = breakdown().words(text)

        assertEquals(text, words.joinToString("") { it.surface })
        words.forEach { assertEquals(it.surface, text.substring(it.start, it.end)) }
        assertEquals(text.length, words.last().end)
    }

    @Test
    fun `other source languages have no breakdown and build no tokenizer`() = runTest {
        val breakdown = breakdown()

        assertEquals(emptyList<Word>(), breakdown.breakDown("오늘", SourceLanguage.KOREAN))
        assertEquals(emptyList<Word>(), breakdown.breakDown("今天", SourceLanguage.CHINESE))
        assertEquals(0, built)
    }

    @Test
    fun `the tokenizer is built once, on the first breakdown`() = runTest {
        val breakdown = breakdown()
        assertEquals(0, built)

        breakdown.words("今日")
        breakdown.words("気になる")

        assertEquals(1, built)
    }

    @Test
    fun `blank text has no words`() = runTest {
        assertEquals(emptyList<Word>(), breakdown().words("  "))
    }

    private companion object {
        // Building one takes a moment; the tests share it, as the app does.
        val tokenizer by lazy { Tokenizer() }
    }
}
