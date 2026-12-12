package com.yomu.app.overlay

import com.yomu.core.learning.Word
import org.junit.Assert.assertEquals
import org.junit.Test

class FuriganaTest {

    @Test
    fun `a word of kanji alone gets its whole reading`() {
        assertEquals(listOf(Ruby(0, 2, "にほん")), furigana(words("日本" to "にほん")))
    }

    @Test
    fun `kana the surface shares with its reading at either end stay bare`() {
        assertEquals(listOf(Ruby(0, 1, "た")), furigana(words("食べられた" to "たべられた")))
        assertEquals(listOf(Ruby(1, 2, "ちゃ")), furigana(words("お茶" to "おちゃ")))
    }

    @Test
    fun `kana inside a word split it into a ruby for each run of kanji`() {
        assertEquals(listOf(Ruby(0, 1, "ひ"), Ruby(2, 3, "だ")), furigana(words("引き出し" to "ひきだし")))
        assertEquals(listOf(Ruby(0, 1, "き"), Ruby(2, 3, "が")), furigana(words("聞き書き" to "ききがき")))
    }

    @Test
    fun `katakana in the surface matches the hiragana of the reading`() {
        assertEquals(listOf(Ruby(4, 6, "ぎゅうにゅう")), furigana(words("コーヒー牛乳" to "こーひーぎゅうにゅう")))
    }

    @Test
    fun `words without kanji, or without a reading, get no furigana`() {
        assertEquals(emptyList<Ruby>(), furigana(words("ルフィ" to null, "は" to null, "、" to null, "来る" to null)))
        assertEquals(emptyList<Ruby>(), furigana(words("ケーキ" to "けーき")))
    }

    @Test
    fun `offsets are in the whole text, past the words before`() {
        val found = furigana(words("今日" to "きょう", "は" to null, "気になった" to "きになった"))

        assertEquals(listOf(Ruby(0, 2, "きょう"), Ruby(3, 4, "き")), found)
    }

    @Test
    fun `a reading whose kana do not line up with the surface covers the kanji as one run`() {
        assertEquals(listOf(Ruby(0, 3, "あいう")), furigana(words("引き出" to "あいう")))
    }

    /** The words of a text made of [parts] in order, each a surface and its reading. */
    private fun words(vararg parts: Pair<String, String?>): List<Word> {
        var start = 0
        return parts.map { (surface, reading) ->
            Word(surface, start, start + surface.length, reading, surface, emptyList()).also { start += surface.length }
        }
    }
}
