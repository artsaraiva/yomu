package com.yomu.app.overlay

import com.yomu.core.learning.DictionaryEntry
import com.yomu.core.learning.Word

/** The most dictionary entries the word panel shows for one word; JMdict can hold a dozen homographs. */
internal const val MAX_ENTRIES = 3

/** The most senses the word panel shows for one entry, so a common verb's long list doesn't bury the rest. */
internal const val MAX_SENSES = 5

/** One dictionary entry as the word panel (#714) shows it: the [headword], its [reading] when it differs, and its [senses]. */
internal data class EntryLines(val headword: String, val reading: String?, val senses: List<SenseLine>)

/**
 * One numbered sense: its [meaning], the glosses joined with any labels after them, and its [partsOfSpeech], null where
 * they are the same as the sense before, as a dictionary prints them.
 */
internal data class SenseLine(val number: Int, val partsOfSpeech: String?, val meaning: String)

/** What the word panel shows for [word]: its first [MAX_ENTRIES] entries, each with its first [MAX_SENSES] senses. */
internal fun entryLines(word: Word): List<EntryLines> = word.entries.take(MAX_ENTRIES).map { entryLines(it, word.dictionaryForm) }

private fun entryLines(entry: DictionaryEntry, form: String): EntryLines {
    val headword = form.takeIf { it in entry.kanji || it in entry.readings } ?: entry.kanji.firstOrNull() ?: entry.readings.first()
    var previous: String? = null
    val senses = entry.senses.take(MAX_SENSES).mapIndexed { index, sense ->
        val partsOfSpeech = sense.partsOfSpeech.joinToString(", ") { it.description }.ifEmpty { null }
        val shown = partsOfSpeech?.takeIf { it != previous }
        if (partsOfSpeech != null) previous = partsOfSpeech
        val labels = sense.labels.joinToString(", ") { it.description }
        SenseLine(index + 1, shown, sense.glosses.joinToString("; ") + if (labels.isEmpty()) "" else " ($labels)")
    }
    return EntryLines(headword, entry.readings.firstOrNull()?.takeIf { it != headword }, senses)
}
