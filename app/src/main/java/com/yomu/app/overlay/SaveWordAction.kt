package com.yomu.app.overlay

import android.content.res.Resources
import com.yomu.app.R
import com.yomu.app.db.SavedWordDao
import com.yomu.app.db.entities.SavedWordEntity
import com.yomu.core.SourceLanguage
import com.yomu.core.learning.Word
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * The word panel's Save button (#716): keeps the word in [savedWords] with the sentence it was met in, then redraws the
 * panel, where a saved word's button says "Saved". Saving a saved word again updates it. Saves run on [scope], the card's
 * thread, stamped by [now].
 */
internal class SaveWord(
    private val savedWords: SavedWordDao,
    private val scope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis
) : WordAction {
    // Kept current while the overlay runs, so a panel knows at once, without waiting on the database, which words are saved.
    private val saved: StateFlow<Set<SavedKey>> = savedWords.savedWords()
        .map { words -> words.map { SavedKey(it.dictionaryForm, it.reading) }.toSet() }
        .stateIn(scope, SharingStarted.Eagerly, emptySet())

    override val icon = R.drawable.ic_bookmark

    override fun label(resources: Resources, word: Word): String =
        resources.getString(if (savedKey(word) in saved.value) R.string.overlay_word_saved else R.string.overlay_word_save)

    override fun run(scope: WordActionScope) {
        val card = scope.card.card
        val word = savedWord(scope.word, scope.sentence, card.bubble.translatedText, card.source, now())
        this.scope.launch {
            savedWords.save(word)
            saved.first { SavedKey(word.dictionaryForm, word.reading) in it }
            scope.refresh()
        }
    }
}

private data class SavedKey(val dictionaryForm: String, val reading: String)

private fun savedKey(word: Word): SavedKey {
    val shown = entryLines(word).first()
    return SavedKey(shown.headword, shown.reading ?: shown.headword)
}

/**
 * [word] as a saved word: the first entry the word panel shows, with the senses it shows, found in [sentence] of a [source]
 * page, whose bubble reads [translation].
 */
internal fun savedWord(word: Word, sentence: String, translation: String, source: SourceLanguage, savedAt: Long): SavedWordEntity {
    val key = savedKey(word)
    val entry = word.entries.first()
    return SavedWordEntity(
        dictionaryForm = key.dictionaryForm,
        reading = key.reading,
        senses = entry.senses.take(MAX_SENSES),
        entryId = entry.id,
        sentence = sentence,
        translation = translation,
        sourceLanguage = source.code,
        savedAt = savedAt
    )
}
