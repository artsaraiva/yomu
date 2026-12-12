package com.yomu.core.learning

/**
 * One dictionary entry: a word as JMdict records it.
 *
 * [kanji] holds the written forms and [readings] the kana forms, both in the dictionary's order, with
 * search-only spellings left out. [common] is true when any of those forms is marked common.
 */
data class DictionaryEntry(
    val id: Long,
    val kanji: List<String>,
    val readings: List<String>,
    val common: Boolean,
    val senses: List<Sense>
)

/**
 * One meaning of an entry: its English [glosses], its [partsOfSpeech], the [labels] worth showing beside
 * it (usage such as "usually written in kana", a field such as "medicine", a dialect), and free-text
 * [notes].
 */
data class Sense(
    val glosses: List<String>,
    val partsOfSpeech: List<DictionaryTag>,
    val labels: List<DictionaryTag> = emptyList(),
    val notes: List<String> = emptyList()
)

/** A JMdict tag: its short [code], such as `v1`, and the [description] to show, such as "Ichidan verb". */
data class DictionaryTag(val code: String, val description: String)
