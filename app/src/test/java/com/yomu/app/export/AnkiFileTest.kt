package com.yomu.app.export

import com.yomu.app.db.entities.SavedWordEntity
import com.yomu.core.learning.DictionaryTag
import com.yomu.core.learning.Sense
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** The tab-separated file Anki imports (#717). */
class AnkiFileTest {

    @Test
    fun `the file opens with the headers that import into Basic in the Yomu deck`() {
        val lines = ankiFile(listOf(READ)).lines()

        assertEquals(
            listOf(
                "#separator:tab",
                "#html:true",
                "#notetype:Basic",
                "#deck:Yomu",
                "#tags:yomu",
                "#columns:Front\tBack\tGUID",
                "#guid column:3"
            ),
            lines.take(7)
        )
    }

    @Test
    fun `each word is one line of front, back and a stable id`() {
        val lines = ankiFile(listOf(READ, BOOK)).trimEnd('\n').lines().drop(7)

        assertEquals(
            listOf(
                "読む\tよむ<br>1. to read; to recite<br>2. to count<br><br>本を読んだ。<br><i>I read a book.</i>\tyomu-jmdict-1467640",
                "本\tほん<br>book<br><br>本がある。<br><i>There is a book.</i>\tyomu-jmdict-1522150"
            ),
            lines
        )
    }

    @Test
    fun `a kana word leaves out the reading that would repeat it`() {
        val line = ankiFile(listOf(BOOK.copy(dictionaryForm = "ほん"))).lines()[7]

        assertEquals("ほん\tbook<br><br>本がある。<br><i>There is a book.</i>\tyomu-jmdict-1522150", line)
    }

    @Test
    fun `tabs and newlines in a field never split the line or the row`() {
        val word = BOOK.copy(sentence = "本が\tある。\n本だ。\r\nほんと", translation = "A\rbook")

        val rows = ankiFile(listOf(word)).trimEnd('\n').lines().drop(7)

        assertEquals(1, rows.size)
        assertEquals(3, rows[0].split('\t').size)
        assertEquals(
            "ほん<br>book<br><br>本が&#9;ある。<br>本だ。<br>ほんと<br><i>A<br>book</i>",
            rows[0].split('\t')[1]
        )
    }

    @Test
    fun `HTML characters and quotes show as text, so no field starts a quoted one`() {
        val word = BOOK.copy(
            dictionaryForm = "\"本\"",
            senses = listOf(Sense(listOf("<b>book</b> & 'tome'"), emptyList())),
            translation = "\"Book\" <i>"
        )

        val fields = ankiFile(listOf(word)).lines()[7].split('\t')

        assertEquals("&quot;本&quot;", fields[0])
        assertEquals("ほん<br>&lt;b&gt;book&lt;/b&gt; &amp; 'tome'<br><br>本がある。<br><i>&quot;Book&quot; &lt;i&gt;</i>", fields[1])
        assertFalse(fields.any { it.startsWith("\"") })
    }

    @Test
    fun `a word without a sentence or translation ends after its meanings`() {
        val line = ankiFile(listOf(BOOK.copy(sentence = "", translation = ""))).lines()[7]

        assertEquals("本\tほん<br>book\tyomu-jmdict-1522150", line)
    }

    private companion object {
        val READ = SavedWordEntity(
            "読む", "よむ",
            listOf(
                Sense(listOf("to read", "to recite"), listOf(DictionaryTag("v5m", "Godan verb with 'mu' ending"))),
                Sense(listOf("to count"), emptyList())
            ),
            1467640, "本を読んだ。", "I read a book.", "ja", 2
        )
        val BOOK = SavedWordEntity(
            "本", "ほん", listOf(Sense(listOf("book"), emptyList())), 1522150, "本がある。", "There is a book.", "ja", 1
        )
    }
}
