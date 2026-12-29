package com.yomu.pipeline.typesetting

import android.graphics.Bitmap
import android.graphics.Paint
import com.yomu.pipeline.bubble.bubbleRenderAreas
import com.yomu.pipeline.translation.TranslatedBubble
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
@RunWith(RobolectricTestRunner::class)
class BubbleSpacingTest {
    private val page = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888)
    private val first = floatArrayOf(50f, 50f, 130f, 85f)
    private val sentence = "The competition is about to start, so we had better get moving! ".repeat(3).trim()

    private fun layout(vararg boxes: FloatArray, text: String = sentence, scale: Float = 1f): List<TypesetBubble> {
        val areas = bubbleRenderAreas(page, boxes.indices.associateWith { boxes[it] })
        val setter = Typesetter(fontSizeScale = scale)
        return areas.map { (id, area) ->
            setter.typeset(TranslatedBubble(id, "x", text, answered = true), area)
        }
    }

    @Test
    fun `side by side translations keep a gap even at the largest reading size`() {
        val (left, right) = layout(first, floatArrayOf(140f, 50f, 220f, 85f), scale = 2f)
        assertTrue(left.boundingBox[2] + 6f <= right.boundingBox[0])
        assertEquals(20f, left.fontSize, 0.01f)
        assertTrue(left.textLines.last().endsWith("…"))
        assertEquals(sentence, left.translatedText)
    }

    @Test
    fun `stacked translations share the gap regardless of detection order`() {
        val lower = floatArrayOf(60f, 97f, 140f, 132f)
        val (bottom, top) = layout(lower, first)
        assertTrue(top.boundingBox[3] + 6f <= bottom.boundingBox[1])
        assertTrue(top.boundingBox.contentEquals(layout(first, lower).first().boundingBox))
    }

    @Test
    fun `a stretched sound near a page corner cannot cover a panel`() {
        val sound = "O".repeat(160)
        val bubble = layout(floatArrayOf(369f, 300f, 399f, 400f), text = sound).single()
        val box = bubble.boundingBox
        assertTrue(box[0] >= 349f && box[1] >= 280f && box[2] <= 400f && box[3] <= 400f)
        val paint = Paint().apply { textSize = bubble.fontSize }
        assertTrue(bubble.textLines.all { paint.measureText(it) <= box[2] - box[0] })
        assertTrue(bubble.textLines.last().endsWith("…"))
        assertEquals(sound, bubble.translatedText)
    }

    @Test
    fun `a gap too small for a word shows one complete ellipsis and keeps the full reply`() {
        val text = "WWWWWW"
        val narrow = layout(
            floatArrayOf(0f, 50f, 10f, 150f), floatArrayOf(16f, 50f, 110f, 150f), text = text, scale = 2f
        ).first()
        val short = layout(
            floatArrayOf(50f, 0f, 150f, 10f), floatArrayOf(50f, 16f, 150f, 110f), text = text, scale = 2f
        ).first()

        for (bubble in listOf(narrow, short)) {
            val (left, top, right, bottom) = bubble.boundingBox
            assertEquals(listOf("…"), bubble.textLines)
            assertEquals(text, bubble.translatedText)
            assertTrue(bubble.fontSize > 0f)
            assertTrue(Paint().apply { textSize = bubble.fontSize }.measureText("…") <= right - left)
            assertTrue(bubble.lineHeight <= bottom - top)
        }
        assertTrue(narrow.boundingBox[2] <= 10f)
        assertTrue(short.boundingBox[3] <= 10f)
    }

    @Test
    fun `a grown patch gives unused space back to the art`() {
        val bubble = layout(first, text = "Keep running until you reach the other side of the bridge!").single()
        val paint = Paint().apply { textSize = bubble.fontSize }
        val longest = bubble.textLines.maxOf { paint.measureText(it) }
        val (left, top, right, bottom) = bubble.boundingBox
        assertTrue(right - left <= maxOf(80f, longest + 8.01f))
        assertTrue(bottom - top <= maxOf(35f, bubble.lineHeight * bubble.textLines.size + 8.01f))
    }

    @Test
    fun `a complete line fits by giving up excess padding near an edge`() {
        val text = "Unforgettable"
        val paint = Paint().apply { textSize = 10f }
        val width = paint.measureText(text) + 8.1f
        val box = floatArrayOf(0f, 50f, width - 20f, 85f)
        val bubble = layout(box, text = text).single()
        assertEquals(listOf(text), bubble.textLines)
        assertTrue(bubble.boundingBox[0] >= 0f)
    }
}
