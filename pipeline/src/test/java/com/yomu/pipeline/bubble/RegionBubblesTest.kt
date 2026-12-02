package com.yomu.pipeline.bubble

import android.graphics.RectF
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RegionBubblesTest {

    private val region = RectF(100f, 400f, 500f, 900f)
    private val statusBar = RectF(0f, 0f, 1080f, 100f)
    private val floatingButton = RectF(120f, 430f, 200f, 510f)

    @Test
    fun `a bubble detected in the crop moves into frame coordinates, text and balloon boxes alike`() {
        val inCrop = Bubble(1, RectF(10f, 20f, 60f, 120f), 0.8f, textRegion = RectF(10f, 20f, 60f, 120f), balloonBox = RectF(0f, 5f, 80f, 150f))

        val found = regionBubbles(region, listOf(inCrop), ignored = emptyList())

        val inFrame = Bubble(1, RectF(110f, 420f, 160f, 520f), 0.8f, textRegion = RectF(110f, 420f, 160f, 520f), balloonBox = RectF(100f, 405f, 180f, 550f))
        assertEquals(RegionBubbles(listOf(inFrame), RegionFound.DETECTED), found)
    }

    @Test
    fun `a bubble centred in an ignored region of the frame is dropped, and one only the crop would put there is kept`() {
        // Centred at (160, 470) in the frame, on the floating button.
        val onButton = Bubble(1, RectF(30f, 40f, 90f, 100f), 0.9f)
        // Centred at (320, 30) in the crop, which would be the status bar's, but at (420, 430) in the frame.
        val nearCropTop = Bubble(2, RectF(300f, 10f, 340f, 50f), 0.9f)

        val found = regionBubbles(region, listOf(onButton, nearCropTop), listOf(statusBar, floatingButton))

        assertEquals(listOf(2), found.bubbles.map { it.id })
        assertEquals(RegionFound.DETECTED, found.found)
    }

    @Test
    fun `with nothing detected the region is read as one bubble equal to the box, with no balloon box`() {
        val found = regionBubbles(region, emptyList(), ignored = emptyList())

        assertEquals(RegionFound.FALLBACK, found.found)
        val bubble = found.bubbles.single()
        assertEquals(region, bubble.boundingBox)
        assertNull(bubble.balloonBox)
    }

    @Test
    fun `a region whose every detection is ignored falls back to the box`() {
        val onButton = Bubble(1, RectF(30f, 40f, 90f, 100f), 0.9f, balloonBox = RectF(0f, 0f, 200f, 200f))

        val found = regionBubbles(region, listOf(onButton), listOf(floatingButton))

        assertEquals(RegionFound.FALLBACK, found.found)
        assertEquals(listOf(region), found.bubbles.map { it.boundingBox })
        assertNull(found.bubbles.single().balloonBox)
    }
}
