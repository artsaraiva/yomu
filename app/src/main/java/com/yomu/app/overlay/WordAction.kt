package com.yomu.app.overlay

import android.content.res.Resources
import androidx.annotation.DrawableRes
import com.yomu.core.learning.Word

/**
 * One button in the word panel (#714), the way a [CardAction] is one on the card: the panel draws a list of these, so a
 * later feature that does something with a word adds an action instead of editing the panel.
 */
internal interface WordAction {
    @get:DrawableRes
    val icon: Int

    /** What the button says for [word], in [resources]' language. */
    fun label(resources: Resources, word: Word): String

    /** Whether the panel offers it for [word]; by default only for a word the dictionary has. */
    fun appliesTo(word: Word): Boolean = word.entries.isNotEmpty()

    /** Does what the button is for. */
    fun run(scope: WordActionScope)
}

/**
 * What a running word action can reach: the [card] it runs on, the selected [word], and the [sentence] it was found in,
 * the bubble's original text as the card shows it. [refresh] draws the word's panel again, so a label that changed shows.
 */
internal class WordActionScope(val card: CardActionScope, val word: Word, val sentence: String, val refresh: () -> Unit = {})

/** The actions every word panel draws, in the order it draws them. */
internal val wordPanelActions: List<WordAction> = emptyList()
