package com.yomu.app.overlay

import com.yomu.app.R

/**
 * Swaps the card's texts for a field holding the original text, so the reader can fix an OCR misread before looking its
 * words up (#715, ADR-0028). Offered only with learning mode on, where furigana and word lookups depend on the text.
 */
internal object EditOriginal : CardAction {
    override val place = CardActionPlace.BELOW
    override val icon = R.drawable.ic_edit
    override fun label(card: CardBubble) = "Edit the ${card.source.promptName} text"
    override fun appliesTo(card: CardBubble) = card.learning
    override fun run(scope: CardActionScope) {
        val card = scope.card
        val field = originalTextField(scope.context, card.originalText, card.source.promptName, save = scope::fixOriginal, onDone = scope.back)
        scope.open(field, true)
    }
}
