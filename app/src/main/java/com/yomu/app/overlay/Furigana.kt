package com.yomu.app.overlay

import com.yomu.core.learning.Word

private const val KATAKANA_FIRST = 'ァ'
private const val KATAKANA_LAST = 'ヶ'
private const val KATAKANA_TO_HIRAGANA = 'ァ' - 'ぁ'
private const val LONG_VOWEL = 'ー'

/** Furigana [reading] over `text.substring(start, end)`, a run of kanji in the card's original text (#713). */
internal data class Ruby(val start: Int, val end: Int, val reading: String)

/**
 * Where furigana go over a text broken into [words]: one [Ruby] for each run of kanji, at offsets in the whole text,
 * so kana written in a word stay bare. `食べられた` gets `た` over `食`, and `引き出し` gets `ひ` over `引` and `だ` over
 * `出`. Words without kanji or without a reading get none. When a reading's kana don't line up with the kana written in
 * the word, the reading covers the word's kanji as one run.
 */
internal fun furigana(words: List<Word>): List<Ruby> = words.flatMap { word ->
    val reading = word.reading
    if (reading == null || !word.surface.hasKanji()) emptyList()
    else wordRubies(word.surface, reading).map { it.copy(start = word.start + it.start, end = word.start + it.end) }
}

/** The rubies of one word, at offsets in [surface]. */
private fun wordRubies(surface: String, reading: String): List<Ruby> {
    val written = surface.map(::hiragana).joinToString("")
    fun shared(at: (String, Int) -> Int): Int {
        var count = 0
        while (count < minOf(surface.length, reading.length) && isKana(surface[at(surface, count)]) &&
            written[at(written, count)] == reading[at(reading, count)]
        ) count++
        return count
    }
    val head = shared { _, i -> i }
    val tail = minOf(shared { text, i -> text.length - 1 - i }, surface.length - head, reading.length - head)
    val end = surface.length - tail
    val inner = reading.substring(head, reading.length - tail)
    if (inner.isEmpty() || head >= end) return emptyList()
    return splitAtKana(written, head, end, inner) ?: listOf(Ruby(head, end, inner))
}

/**
 * The rubies of `written[start, end)`, which starts and ends with kanji, split at the kana inside it so each run of kanji
 * gets the part of [reading] up to the next kana; null when the kana are not found in [reading] in that order.
 */
private fun splitAtKana(written: String, start: Int, end: Int, reading: String): List<Ruby>? {
    val runs = mutableListOf<IntRange>()
    var from = start
    for (i in start + 1..end) {
        if (i == end || isKana(written[i]) != isKana(written[from])) {
            runs += from until i
            from = i
        }
    }
    if (isKana(written[runs.first().first]) || isKana(written[runs.last().first])) return null
    val rubies = mutableListOf<Ruby>()
    var at = 0
    for (index in runs.indices step 2) {
        val kana = runs.getOrNull(index + 1)?.let { written.substring(it.first, it.last + 1) }
        val until = if (kana == null) reading.length else reading.indexOf(kana, at + 1)
        if (until <= at) return null
        rubies += Ruby(runs[index].first, runs[index].last + 1, reading.substring(at, until))
        at = until + (kana?.length ?: 0)
    }
    return rubies
}

private fun hiragana(char: Char): Char = if (char in KATAKANA_FIRST..KATAKANA_LAST) char - KATAKANA_TO_HIRAGANA else char

private fun isKana(char: Char): Boolean = char == LONG_VOWEL ||
    Character.UnicodeScript.of(char.code).let { it == Character.UnicodeScript.HIRAGANA || it == Character.UnicodeScript.KATAKANA }

private fun String.hasKanji(): Boolean = any { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.HAN }
