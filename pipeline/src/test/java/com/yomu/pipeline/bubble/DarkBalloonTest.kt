package com.yomu.pipeline.bubble

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import com.yomu.ml.OnnxRuntime
import com.yomu.ml.OnnxRuntime.Detection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DarkBalloonTest {
    private val page = Bitmap.createBitmap(640, 960, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.LTGRAY) }
    private val outline = Detection(OnnxRuntime.BALLOON_LABEL, 0.51f, floatArrayOf(294f, 450f, 346f, 510f))
    private val text = Detection("text_bubble", 0.78f, floatArrayOf(312f, 470f, 328f, 490f))
    private val local = text.copy(bbox = floatArrayOf(88f, 86f, 104f, 106f))
    private val calls = mutableListOf<Bitmap>()

    private fun draw(background: Int, ink: Int) {
        for (y in 450 until 510) for (x in 294 until 346) page.setPixel(x, y, background)
        for (y in 470 until 490) for (x in 312 until 328) {
            if (x == 315 || x == 324 || y == 473 || y == 481) page.setPixel(x, y, ink)
        }
    }

    private fun detect(first: List<Detection>, threshold: Float = 0.25f, retry: () -> List<Detection>): List<Bubble> {
        val runtime = Mockito.mock(OnnxRuntime::class.java) { invocation ->
            when (invocation.method.name) {
                "loadModel" -> true
                "runBitmapInference" -> {
                    assertEquals(threshold, invocation.getArgument<Float>(2))
                    calls.add(invocation.getArgument(1))
                    if (calls.size == 1) first else retry()
                }
                else -> Mockito.RETURNS_DEFAULTS.answer(invocation)
            }
        }
        return BubbleDetector(runtime).run { loadModel("detector"); detect(page, threshold) }
    }

    @Test
    fun `light text missed in a small black balloon is recovered in page coordinates without changing the page`() {
        draw(Color.BLACK, Color.WHITE)
        val recovered = detect(listOf(outline)) { listOf(local) }.single()
        assertEquals(RectF(312f, 470f, 328f, 490f), recovered.boundingBox)
        assertEquals(RectF(294f, 450f, 346f, 510f), recovered.balloonBox)
        assertEquals(local.confidence, recovered.confidence)
        assertEquals(2, calls.size)
        assertTrue(calls.last().isRecycled)
        assertFalse(page.isRecycled)
        assertEquals(Color.WHITE, page.getPixel(315, 480))
        assertEquals(Color.BLACK, page.getPixel(320, 480))
    }

    @Test
    fun `red balloon recovery ignores the neighboring text and keeps one read when zoom boxes repeat`() {
        draw(Color.RED, Color.WHITE)
        val neighbor = text.copy(bbox = floatArrayOf(356f, 470f, 380f, 490f))
        val beside = local.copy(bbox = floatArrayOf(132f, 86f, 156f, 106f))
        val bubbles = detect(listOf(outline, neighbor)) { listOf(beside, local, local.copy(confidence = 0.43f)) }
        assertEquals(listOf(RectF(356f, 470f, 380f, 490f), RectF(312f, 470f, 328f, 490f)), bubbles.map { it.boundingBox })
    }

    @Test
    fun `no extra inference for ordinary balloons or ones already containing text`() {
        draw(Color.WHITE, Color.BLACK)
        assertTrue(detect(listOf(outline)) { error("white paper") }.isEmpty())
        calls.clear()
        draw(Color.BLACK, Color.BLACK)
        assertTrue(detect(listOf(outline)) { error("blank") }.isEmpty())
        calls.clear()
        draw(Color.BLACK, Color.WHITE)
        assertEquals(1, detect(listOf(outline, text)) { error("already read") }.size)
    }

    @Test
    fun `at most one extra inference and no free text or weak answers when a reader raises the threshold`() {
        draw(Color.RED, Color.BLACK)
        val bubbles = detect(listOf(outline, outline.copy(confidence = 0.50f)), threshold = 0.45f) {
            listOf(local.copy(confidence = 0.43f), local.copy(label = "text_free"), outline)
        }
        assertTrue(bubbles.isEmpty())
        assertEquals(2, calls.size)
    }

    @Test
    fun `failed crop inference releases only the crop`() {
        draw(Color.BLACK, Color.WHITE)
        assertThrows(IllegalStateException::class.java) { detect(listOf(outline)) { error("failed") } }
        assertTrue(calls.last().isRecycled)
        assertFalse(page.isRecycled)
    }
}
