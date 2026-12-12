package com.yomu.core.learning

import com.yomu.core.SourceLanguage

/**
 * Breaks a bubble's original text into words, each with its reading, dictionary form and dictionary entries
 * (ADR-0028). The bubble card, furigana, saved words and exports read only this, so tests use a fake and
 * another source language is another implementation.
 */
interface WordBreakdown {
    /**
     * The words of [text], in order and without overlap, as [source] splits them. Punctuation and spaces come
     * back as words with no entries. Empty when [text] is blank or [source] has no breakdown. Suspends while
     * the tokenizer and dictionary load, which takes seconds the first time; never call it on the main thread
     * expecting a quick answer.
     */
    suspend fun breakDown(text: String, source: SourceLanguage): List<Word>
}

/**
 * One word of a breakdown.
 *
 * [surface] is the text as written, `text.substring(start, end)` of the text that was broken down, so the card
 * can place furigana over it and make it tappable. [reading] is the whole surface read in hiragana, and null
 * when the surface has no kanji to read or reads as written. [dictionaryForm] is the form looked up, such as
 * `食べる` for `食べられた`. [entries] are the dictionary entries for it, the one matching the reading first;
 * empty for punctuation and for words the dictionary lacks.
 */
data class Word(
    val surface: String,
    val start: Int,
    val end: Int,
    val reading: String?,
    val dictionaryForm: String,
    val entries: List<DictionaryEntry>
)
