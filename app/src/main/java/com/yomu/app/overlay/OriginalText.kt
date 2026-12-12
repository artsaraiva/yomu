package com.yomu.app.overlay

import android.widget.TextView
import com.yomu.core.SourceLanguage
import com.yomu.core.learning.Word
import kotlinx.coroutines.Job

/**
 * The bubble card's original text in [view] (#713): plain at once, then, while [learning] applies to the page's [source],
 * with furigana over its kanji once its words are broken down. The card never waits for them.
 */
internal class OriginalText(val view: TextView, private val source: SourceLanguage, private val learning: CardLearning?) {
    /** The words the shown text was broken into, with their ranges in it; empty until they are ready, or without learning mode. */
    var words: List<Word> = emptyList()
        private set
    private var breakingDown: Job? = null

    /** Shows [text] plain, dropping the words of any text shown before, and breaks it down again. */
    fun show(text: String) {
        breakingDown?.cancel()
        words = emptyList()
        view.text = text
        breakingDown = learning?.breakDown(text, source) { found ->
            words = found
            view.text = withFurigana(text, furigana(found), view.paint)
        }
    }

    /** Stops waiting for a breakdown, as the card closes. */
    fun close() {
        breakingDown?.cancel()
    }
}
