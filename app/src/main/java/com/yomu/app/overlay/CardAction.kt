package com.yomu.app.overlay

import android.content.Context
import android.content.res.Resources
import android.view.View
import androidx.annotation.DrawableRes
import com.yomu.core.SourceLanguage
import com.yomu.core.TargetLanguage
import com.yomu.pipeline.typesetting.TypesetBubble

/**
 * One button on a bubble card (ADR-0028). The card draws a list of these instead of laying each button out itself, so a
 * new feature is a new action rather than another branch in the card, and each action can be tested on its own.
 */
internal interface CardAction {
    /** Where on the card its button goes. */
    val place: CardActionPlace

    @get:DrawableRes
    val icon: Int

    /** What the button says, or what a screen reader says for an icon button, in [resources]' language. */
    fun label(resources: Resources, card: CardBubble): String

    /** Whether the card offers it for [card]. */
    fun appliesTo(card: CardBubble): Boolean = true

    /** Does what the button is for. */
    fun run(scope: CardActionScope)

    /** Lets go of anything [run] started, such as speech; called when the card it ran on closes. */
    fun cardClosed() = Unit
}

/** Where a card action's button goes. */
internal enum class CardActionPlace {
    /** An icon button beside the bubble's original text. */
    BESIDE_ORIGINAL,

    /** An icon button beside the translation. */
    BESIDE_TRANSLATION,

    /** A full-width button with icon and label, below both texts. */
    BELOW
}

/**
 * What a bubble card shows: the bubble, the languages its page was read from and translated into, whether [learning] mode
 * applies to it, and its [originalText], the bubble's own until the reader fixes an OCR misread in the card (#715).
 */
internal data class CardBubble(
    val bubble: TypesetBubble,
    val source: SourceLanguage,
    val target: TargetLanguage,
    val learning: Boolean = false,
    val originalText: String = bubble.originalText
)

/** What a running card action can reach. [showOriginal] shows a fixed original text on the card. */
internal class CardActionScope(
    val context: Context,
    card: CardBubble,
    val host: BubbleCardHost,
    /** Swaps the card's texts for [content]; [typing] says whether it needs the keyboard. */
    val open: (content: View, typing: Boolean) -> Unit,
    /** Puts the card's texts back. */
    val back: () -> Unit,
    private val showOriginal: (String) -> Unit = {}
) {
    /** What the card shows now, its original text fixed if the reader has fixed it. */
    var card: CardBubble = card
        private set

    /**
     * Shows [text] as the bubble's original text from now on while the card is open, as when the reader fixes an OCR
     * misread (#715). Only the card changes: the bubble on the page and its translation stay as they are.
     */
    fun fixOriginal(text: String) {
        card = card.copy(originalText = text)
        showOriginal(text)
    }
}

/** The actions every bubble card draws, in the order it draws them. */
internal val bubbleCardActions: List<CardAction> = listOf(CopyOriginal, ReadAloud(), CopyTranslation, EditOriginal, AddName)

/**
 * What a bubble card draws: [bubbleCardActions], then each of [bound], the actions bound in Hilt (#736). A set has no
 * order, so the bound ones are sorted by class name, and a card draws them in the same order every time.
 */
internal fun cardActions(bound: Set<CardAction>): List<CardAction> = bubbleCardActions + bound.sortedBy { it.javaClass.name }
