package com.yomu.app.overlay

import android.content.res.Resources
import com.yomu.app.R
import com.yomu.app.ui.inlineLabel
import com.yomu.app.ui.label

/**
 * Swaps the card's texts for a field holding the original text, so the reader can fix an OCR misread before looking its
 * words up (#715, ADR-0028). Offered only with learning mode on, where furigana and word lookups depend on the text.
 */
internal object EditOriginal : CardAction {
    override val place = CardActionPlace.BELOW
    override val icon = R.drawable.ic_edit
    override fun label(resources: Resources, card: CardBubble): String =
        resources.getString(R.string.overlay_card_edit_original, resources.getString(card.source.inlineLabel))
    override fun appliesTo(card: CardBubble) = card.learning
    override fun run(scope: CardActionScope) {
        val card = scope.card
        val field = originalTextField(scope.context, card.originalText, scope.context.getString(card.source.label), save = scope::fixOriginal, onDone = scope.back)
        scope.open(field, true)
    }
}
