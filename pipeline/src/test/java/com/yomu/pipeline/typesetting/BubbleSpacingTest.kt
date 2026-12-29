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
}
