package com.yomu.app.overlay

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.yomu.core.SourceLanguage
import com.yomu.core.TargetLanguage
import com.yomu.pipeline.typesetting.TypesetBubble
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CardActionTest {
    private val resources = ApplicationProvider.getApplicationContext<Context>().resources
    private val bubble = TypesetBubble(1, "Luffy is coming", "ルフィは来る", 16f, listOf("Luffy is coming"), floatArrayOf(0f, 0f, 100f, 100f))

    @Test
    fun `a bubble is offered copy original, read aloud, copy translation and add a name, in that order`() {
        val card = CardBubble(bubble, SourceLanguage.JAPANESE, TargetLanguage.ENGLISH)

        val offered = bubbleCardActions.filter { it.appliesTo(card) }

        assertEquals(listOf("Copy Japanese", "Read Japanese aloud", "Copy English", "Add a name from this bubble"), offered.map { it.label(resources, card) })
    }

    @Test
    fun `with learning mode on a bubble is also offered an edit of its original text, before add a name`() {
        val card = CardBubble(bubble, SourceLanguage.JAPANESE, TargetLanguage.ENGLISH, learning = true)

        val offered = bubbleCardActions.filter { it.appliesTo(card) }

        assertEquals(
            listOf("Copy Japanese", "Read Japanese aloud", "Copy English", "Edit the Japanese text", "Add a name from this bubble"),
            offered.map { it.label(resources, card) }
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

        assertEquals(listOf("Copy Korean", "Copy Spanish"), listOf(CopyOriginal, CopyTranslation).map { it.label(resources, card) })
    }

    @Test
    fun `with nothing bound a card draws the built-in actions alone`() {
        assertEquals(bubbleCardActions, cardActions(emptySet()))
    }

    @Test
    fun `bound actions come after the built-in ones, in the same order whatever order the set holds them in`() {
        val first = cardActions(linkedSetOf(Zebra, Aardvark))
        val second = cardActions(linkedSetOf(Aardvark, Zebra))

        assertEquals(bubbleCardActions + listOf(Aardvark, Zebra), first)
        assertEquals(first, second)
    }

    private object Aardvark : CardAction by AddName
    private object Zebra : CardAction by AddName
}
