package com.yomu.app.overlay

import com.yomu.core.SourceLanguage
import com.yomu.core.TargetLanguage
import com.yomu.pipeline.typesetting.TypesetBubble
import org.junit.Assert.assertEquals
import org.junit.Test

class CardActionTest {
    private val bubble = TypesetBubble(1, "Luffy is coming", "ルフィは来る", 16f, listOf("Luffy is coming"), floatArrayOf(0f, 0f, 100f, 100f))

    @Test
    fun `a bubble is offered copy original, read aloud, copy translation and add a name, in that order`() {
        val card = CardBubble(bubble, SourceLanguage.JAPANESE, TargetLanguage.ENGLISH)

        val offered = bubbleCardActions.filter { it.appliesTo(card) }

        assertEquals(listOf("Copy Japanese", "Read Japanese aloud", "Copy English", "Add a name from this bubble"), offered.map { it.label(card) })
    }

    @Test
    fun `with learning mode on a bubble is also offered an edit of its original text, before add a name`() {
        val card = CardBubble(bubble, SourceLanguage.JAPANESE, TargetLanguage.ENGLISH, learning = true)

        val offered = bubbleCardActions.filter { it.appliesTo(card) }

        assertEquals(
            listOf("Copy Japanese", "Read Japanese aloud", "Copy English", "Edit the Japanese text", "Add a name from this bubble"),
            offered.map { it.label(card) }
        )
    }

    @Test
    fun `a card shows the bubble's own original text until it is fixed`() {
        val card = CardBubble(bubble, SourceLanguage.JAPANESE, TargetLanguage.ENGLISH)

        assertEquals("ルフィは来る", card.originalText)
        assertEquals("ルフィが来る", card.copy(originalText = "ルフィが来る").originalText)
    }

    @Test
    fun `copy and read aloud sit beside their texts, edit and add a name below them`() {
        assertEquals(
            listOf(
                CardActionPlace.BESIDE_ORIGINAL,
                CardActionPlace.BESIDE_ORIGINAL,
                CardActionPlace.BESIDE_TRANSLATION,
                CardActionPlace.BELOW,
                CardActionPlace.BELOW
            ),
            bubbleCardActions.map { it.place }
        )
    }

    @Test
    fun `the copy labels name the languages of the page`() {
        val card = CardBubble(bubble, SourceLanguage.KOREAN, TargetLanguage.SPANISH)

        assertEquals(listOf("Copy Korean", "Copy Spanish"), listOf(CopyOriginal, CopyTranslation).map { it.label(card) })
    }
}
