package com.yomu.app.overlay

import android.util.Log
import com.yomu.app.db.SavedWordDao
import com.yomu.core.SourceLanguage
import com.yomu.core.learning.Word
import com.yomu.core.learning.WordBreakdown
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import kotlin.coroutines.CoroutineContext

/**
 * What learning mode adds to a bubble card (#713, ADR-0028), while [isOn] says it is switched on. Only a Japanese page's
 * card asks [breakdown] for its words, so with learning mode off, or on another page, the tokenizer and dictionary never
 * load. The breakdown runs on [worker], since its first call builds the tokenizer, and its words come back on [scope],
 * the card's thread. With [savedWords], the word panel offers to save a word there, stamped by [now] (#716).
 */
class CardLearning(
    private val isOn: () -> Boolean,
    private val breakdown: WordBreakdown,
    private val scope: CoroutineScope,
    private val worker: CoroutineContext = Dispatchers.Default,
    private val savedWords: SavedWordDao? = null,
    private val now: () -> Long = System::currentTimeMillis
) {
    /** The buttons a word panel draws under the meanings; made at the first card, so no card means no database read. */
    internal val wordActions: List<WordAction> by lazy {
        wordPanelActions + listOfNotNull(savedWords?.let { SaveWord(it, scope, now) })
    }

    /** Whether a card of a [source] page shows furigana now. */
    internal fun appliesTo(source: SourceLanguage): Boolean = source == SourceLanguage.JAPANESE && isOn()

    /**
     * Breaks [text] from a [source] page into words and hands them to [onWords]; null, asking nothing, when learning mode
     * does not apply. A breakdown that fails hands nothing, so the card keeps its plain text.
     */
    internal fun breakDown(text: String, source: SourceLanguage, onWords: (List<Word>) -> Unit): Job? {
        if (!appliesTo(source)) return null
        return scope.launch {
            val words = try {
                withContext(worker) { breakdown.breakDown(text, source) }
            } catch (e: CancellationException) {
                throw e
            } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
                Log.w(TAG, "No word breakdown for the card", e)
                return@launch
            }
            onWords(words)
        }
    }

    private companion object {
        const val TAG = "CardLearning"
    }
}
