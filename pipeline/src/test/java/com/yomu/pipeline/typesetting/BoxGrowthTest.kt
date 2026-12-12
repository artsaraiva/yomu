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
class BoxGrowthTest {

    private val density = 3.5f

    // A wide, short horizontal bubble, as Korean and Chinese pages have, holding an English line
    // several times longer than the source: it can't fit at the smallest size.
    private val wide = floatArrayOf(100f, 100f, 400f, 200f)
    private val text = "As the mayor of the City of Magic, I announce the beginning of the Magic Potion Competition!"

    private fun typeset(box: FloatArray, words: String = text): TypesetBubble =
        Typesetter(pixelsPerSp = density).typeset(
            TranslatedBubble(bubbleId = 1, originalText = "x", translatedText = words, answered = true),
            RenderArea(box = box, shape = null, glyphBox = box)
        )

    private fun width(b: FloatArray) = b[2] - b[0]
    private fun height(b: FloatArray) = b[3] - b[1]

    @Test
    fun `a wide bubble grows wider as well as taller, keeping its shape`() {
        val b = typeset(wide)

        assertTrue(b.grown)
        assertTrue("width ${width(b.boundingBox)} should grow past 300", width(b.boundingBox) > width(wide))
        val ratio = width(b.boundingBox) / height(b.boundingBox)
        assertEquals("grown box keeps the bubble's 3:1 shape", 3f, ratio, 0.6f)
    }

    @Test
    fun `a grown box keeps every word and fits its lines`() {
        val b = typeset(wide)

        assertEquals(text, b.textLines.joinToString(" "))
        val paint = Paint().apply { typeface = Typeface.DEFAULT; textSize = b.fontSize }
        val room = width(b.boundingBox) * 0.8f
        b.textLines.forEach { assertTrue("'$it' overruns $room", paint.measureText(it) <= room + 0.01f) }
        assertTrue(b.lineHeight * b.textLines.size <= height(b.boundingBox) * 0.8f + 0.01f)
    }

    @Test
    fun `a grown box stays centred on its bubble`() {
        val b = typeset(wide)

        assertEquals(250f, (b.boundingBox[0] + b.boundingBox[2]) / 2f, 0.01f)
        assertEquals(150f, (b.boundingBox[1] + b.boundingBox[3]) / 2f, 0.01f)
    }

    @Test
    fun `a bubble the text fits is not grown`() {
        val b = typeset(wide, "Wow!")

        assertFalse(b.grown)
        assertTrue(b.boundingBox.contentEquals(wide))
    }
}
