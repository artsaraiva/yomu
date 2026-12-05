package com.yomu.pipeline.typesetting

import android.graphics.Paint
import android.graphics.Typeface
import com.yomu.pipeline.bubble.RenderArea
import com.yomu.pipeline.translation.TranslatedBubble
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

// Real text widths, as in ShapedTypesetTest: the legacy shadow Paint measures one pixel per character.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
@RunWith(RobolectricTestRunner::class)
class TypesetterSizeLimitsTest {

    // 320, 480 and 560 dpi.
    private val densities = listOf(2f, 3f, 3.5f)
    private val sentence = "I told you already, I can see them. The dead ones, I mean."

    private fun bubble(text: String, id: Int = 1) =
        TranslatedBubble(bubbleId = id, originalText = "x", translatedText = text, answered = true)

    /** A box of [widthDp] × [heightDp], in the pixels of a screen of [density]. */
    private fun box(widthDp: Float, heightDp: Float, density: Float) =
        floatArrayOf(0f, 0f, widthDp * density, heightDp * density)

    private fun area(box: FloatArray) = RenderArea(box = box, shape = null, glyphBox = box)

    private fun typesetAlone(text: String, box: FloatArray, density: Float, scale: Float = 1f): TypesetBubble =
        Typesetter(fontSizeScale = scale, pixelsPerSp = density).typeset(bubble(text), area(box))

    private fun assertLinesFitBox(b: TypesetBubble) {
        val paint = Paint().apply { typeface = Typeface.DEFAULT; textSize = b.fontSize }
        val width = (b.boundingBox[2] - b.boundingBox[0]) * 0.8f
        val height = (b.boundingBox[3] - b.boundingBox[1]) * 0.8f
        assertTrue("text height", b.lineHeight * b.textLines.size <= height + 0.01f)
        b.textLines.forEach { assertTrue("'$it' fits the width", paint.measureText(it) <= width + 0.01f) }
    }

    @Test
    fun `a roomy bubble is set at the 14sp ceiling on every density`() {
        for (density in densities) {
            val b = typesetAlone("Hi", box(300f, 200f, density), density)

            assertEquals("at density $density", 14f * density, b.fontSize, 0.01f)
            assertFalse(b.grown)
        }
    }

    @Test
    fun `a tight bubble is set at the 10sp floor on every density and its box grows`() {
        for (density in densities) {
            val b = typesetAlone(sentence, box(40f, 30f, density), density)

            assertEquals("at density $density", 10f * density, b.fontSize, 0.01f)
            assertTrue(b.grown)
            assertLinesFitBox(b)
        }
    }

    @Test
    fun `a bubble between the limits gets the same size in sp on every density`() {
        val sp = densities.map { density -> typesetAlone(sentence, box(130f, 110f, density), density).fontSize / density }

        assertTrue("between the limits: $sp", sp.all { it > 10f && it < 14f })
        // The search stops within a pixel of the fit, half an sp on the coarsest screen.
        assertEquals(sp.first(), sp.last(), 0.5f)
        assertEquals(sp.first(), sp[1], 0.5f)
    }

    @Test
    fun `the reader's text size scales both limits`() {
        val density = 3f

        assertEquals(21f * density, typesetAlone("Hi", box(300f, 200f, density), density, scale = 1.5f).fontSize, 0.01f)
        assertEquals(15f * density, typesetAlone(sentence, box(40f, 30f, density), density, scale = 1.5f).fontSize, 0.01f)
        assertEquals(5f * density, typesetAlone(sentence, box(40f, 30f, density), density, scale = 0.5f).fontSize, 0.01f)
    }

    @Test
    fun `a roomy bubble is pulled down toward the sizes already on its page`() {
        val density = 3f
        val typesetter = Typesetter(pixelsPerSp = density)
        val page = PageFontSizes()
        val tight = (1..3).map { typesetter.typeset(bubble(sentence, it), area(box(40f, 30f, density)), page) }

        val roomy = typesetter.typeset(bubble("Hi", 4), area(box(300f, 200f, density)), page)

        val median = tight.first().fontSize
        assertTrue("pulled below the ceiling: ${roomy.fontSize}", roomy.fontSize < 14f * density)
        assertTrue("no further than the band: ${roomy.fontSize} vs $median", roomy.fontSize >= median)
        assertTrue("inside the band: ${roomy.fontSize} vs $median", roomy.fontSize <= median * 1.15f + 0.01f)
    }

    @Test
    fun `the pull keeps the reader's text size`() {
        val density = 3f
        val typesetter = Typesetter(fontSizeScale = 1.5f, pixelsPerSp = density)
        val page = PageFontSizes()
        repeat(3) { typesetter.typeset(bubble(sentence, it), area(box(40f, 30f, density)), page) }

        val roomy = typesetter.typeset(bubble("Hi", 4), area(box(300f, 200f, density)), page)

        assertTrue("above the scaled floor: ${roomy.fontSize}", roomy.fontSize >= 15f * density)
        assertTrue("pulled below the scaled ceiling: ${roomy.fontSize}", roomy.fontSize < 21f * density)
    }

    @Test
    fun `a bubble at or below the page's median keeps its own size`() {
        val density = 3f
        val typesetter = Typesetter(pixelsPerSp = density)
        val page = PageFontSizes()
        repeat(3) { typesetter.typeset(bubble("Hi", it), area(box(300f, 200f, density)), page) }
        val midBox = box(130f, 110f, density)

        val onPage = typesetter.typeset(bubble(sentence, 4), area(midBox), page)
        val tight = typesetter.typeset(bubble(sentence, 5), area(box(40f, 30f, density)), page)

        assertEquals(typesetAlone(sentence, midBox, density).fontSize, onPage.fontSize, 0.01f)
        assertEquals("never below the floor", 10f * density, tight.fontSize, 0.01f)
    }

    @Test
    fun `the first bubble of a page keeps its own size`() {
        val density = 3f

        val first = Typesetter(pixelsPerSp = density).typeset(bubble("Hi"), area(box(300f, 200f, density)), PageFontSizes())

        assertEquals(14f * density, first.fontSize, 0.01f)
    }
}
