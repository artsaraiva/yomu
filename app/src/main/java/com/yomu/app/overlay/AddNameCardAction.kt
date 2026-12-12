package com.yomu.app.overlay

import com.yomu.app.R

/** Swaps the card's texts for the fields that add a name from the bubble to the glossary (#553). */
internal object AddName : CardAction {
    override val place = CardActionPlace.BELOW
    override val icon = R.drawable.ic_glossary
    override fun label(card: CardBubble) = "Add a name from this bubble"
    override fun run(scope: CardActionScope) {
        val card = scope.card
        val fields = bubbleNameFields(scope.context, card.bubble.originalText, card.source.promptName, scope.host.saveName, scope.back)
        scope.open(fields, true)
    }
}
