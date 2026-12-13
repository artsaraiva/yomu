package com.yomu.app.overlay

import android.content.res.Resources
import com.yomu.app.R
import com.yomu.app.ui.label

/** Swaps the card's texts for the fields that add a name from the bubble to the glossary (#553). */
internal object AddName : CardAction {
    override val place = CardActionPlace.BELOW
    override val icon = R.drawable.ic_glossary
    override fun label(resources: Resources, card: CardBubble): String = resources.getString(R.string.overlay_card_add_name)
    override fun run(scope: CardActionScope) {
        val card = scope.card
        val fields = bubbleNameFields(scope.context, card.originalText, scope.context.getString(card.source.label), scope.host.saveName, scope.back)
        scope.open(fields, true)
    }
}
