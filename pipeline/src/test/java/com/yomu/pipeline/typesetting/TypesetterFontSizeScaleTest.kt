package com.yomu.pipeline.typesetting

import com.yomu.pipeline.translation.TranslatedBubble
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TypesetterFontSizeScaleTest {

    private fun bounds(w: Float, h: Float) = floatArrayOf(0f, 0f, w, h)

    private fun bubble(id: Int, text: String) = TranslatedBubble(
        bubbleId = id,
        originalText = "",
        translatedText = text,
        answered = true
    )

    @Test
    fun `scale 1_0 gives default font size`() {
        val default = Typesetter().typeset(
            listOf(bubble(1, "Hello world this is a test")),
            mapOf(1 to bounds(300f, 200f))
        ).first().fontSize

        val scaled = Typesetter(fontSizeScale = 1.0f).typeset(
            listOf(bubble(1, "Hello world this is a test")),
            mapOf(1 to bounds(300f, 200f))
        ).first().fontSize

        assertEquals(default, scaled, 0.01f)
    }

    @Test
    fun `scale 2_0 gives larger font size`() {
        val default = Typesetter(fontSizeScale = 1.0f).typeset(
            listOf(bubble(1, "Hello world")),
            mapOf(1 to bounds(300f, 200f))
        ).first().fontSize

        val scaled = Typesetter(fontSizeScale = 2.0f).typeset(
            listOf(bubble(1, "Hello world")),
            mapOf(1 to bounds(300f, 200f))
        ).first().fontSize

        assertTrue("Scaled font size should be larger", scaled > default)
    }

    @Test
    fun `scale 0_5 gives smaller font size`() {
        val default = Typesetter(fontSizeScale = 1.0f).typeset(
            listOf(bubble(1, "Hello world")),
            mapOf(1 to bounds(300f, 200f))
        ).first().fontSize

        val scaled = Typesetter(fontSizeScale = 0.5f).typeset(
            listOf(bubble(1, "Hello world")),
            mapOf(1 to bounds(300f, 200f))
        ).first().fontSize

        assertTrue("Scaled font size should be smaller", scaled < default)
    }

    private fun roomySize(scale: Float) = Typesetter(fontSizeScale = scale).typeset(
        listOf(bubble(1, "Hello world")),
        mapOf(1 to bounds(500f, 500f))
    ).first().fontSize

    @Test
    fun `a scale above the largest step is held to it`() {
        assertEquals(roomySize(2.0f), roomySize(100.0f), 0.01f)
    }

    @Test
    fun `a scale below the smallest step is held to it`() {
        assertEquals(roomySize(0.5f), roomySize(0.01f), 0.01f)
    }
}
