package com.yomu.app.overlay

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

/**
 * Where the kept box's "×" goes (#627), on a 1080 × 2400 screen at 3 px a dp whose bars take 100 px at the top and 60
 * at the bottom: a 48 dp square of touch round a 14 dp disc, which must stay 3 dp clear of the box.
 */
class KeptBoxRemovePlacementTest {
    private val safe = OverlayBounds(0f, 100f, 1080f, 2340f)
    private val radius = 42f
    private val gap = 9f

    private fun place(box: OverlayBounds) = removeHandleSquare(box, safe, halfTarget = 72f)

    private fun OverlayBounds.centreX() = (left + right) / 2
    private fun OverlayBounds.centreY() = (top + bottom) / 2

    /** The disc reaches nowhere within the gap of the box, so no capture of the box holds it. */
    private fun assertClearOf(box: OverlayBounds, handle: OverlayBounds) {
        val dx = maxOf(box.left - handle.centreX(), 0f, handle.centreX() - box.right)
        val dy = maxOf(box.top - handle.centreY(), 0f, handle.centreY() - box.bottom)
        assertTrue("disc at (${handle.centreX()}, ${handle.centreY()}) is within the gap of $box", hypot(dx, dy) >= radius + gap - 0.01f)
    }

    /** No part of the square of touch lies over the box, so every tap inside the box reaches what is drawn there. */
    private fun assertOutsideOf(box: OverlayBounds, handle: OverlayBounds) {
        val apart = handle.left >= box.right || handle.right <= box.left || handle.top >= box.bottom || handle.bottom <= box.top
        assertTrue("$handle reaches into $box", apart)
    }

    /** The whole square of touch is where a finger can reach it, off the bars. */
    private fun assertOnSafeArea(handle: OverlayBounds) {
        assertTrue("$handle leaves $safe", handle.left >= safe.left && handle.top >= safe.top && handle.right <= safe.right && handle.bottom <= safe.bottom)
    }

    private fun assertTargetSize(handle: OverlayBounds) {
        assertTrue("$handle is no 48 dp square", handle.width() == 144f && handle.height() == 144f)
    }

    @Test
    fun `with room all round, the handle sits up and to the right of the box's top-right corner`() {
        val box = OverlayBounds(300f, 800f, 700f, 1200f)

        val handle = place(box)

        assertTrue(handle.centreX() > box.right && handle.centreY() < box.top)
        assertClearOf(box, handle)
        assertOutsideOf(box, handle)
        assertOnSafeArea(handle)
        assertTargetSize(handle)
    }

    @Test
    fun `a box as wide as the screen takes the handle above it, at its right end`() {
        val box = OverlayBounds(0f, 1000f, 1080f, 1400f)

        val handle = place(box)

        assertTrue(handle.centreY() < box.top && handle.centreX() > box.centreX())
        assertClearOf(box, handle)
        assertOutsideOf(box, handle)
        assertOnSafeArea(handle)
    }

    @Test
    fun `a box against the status bar takes the handle below it`() {
        val box = OverlayBounds(300f, 100f, 700f, 600f)

        val handle = place(box)

        assertTrue(handle.centreY() > box.bottom)
        assertClearOf(box, handle)
        assertOutsideOf(box, handle)
        assertOnSafeArea(handle)
    }

    @Test
    fun `a box as tall as the screen against its right edge takes the handle on its left, near its top`() {
        val box = OverlayBounds(600f, 0f, 1080f, 2400f)

        val handle = place(box)

        assertTrue(handle.centreX() < box.left && handle.centreY() < box.centreY())
        assertClearOf(box, handle)
        assertOutsideOf(box, handle)
        assertOnSafeArea(handle)
    }

    @Test
    fun `a box as tall as the screen against its left edge takes the handle on its right`() {
        val box = OverlayBounds(0f, 0f, 500f, 2400f)

        val handle = place(box)

        assertTrue(handle.centreX() > box.right)
        assertClearOf(box, handle)
        assertOutsideOf(box, handle)
        assertOnSafeArea(handle)
    }

    /** No side leaves room for it, so it goes where the reader can still reach it rather than off the screen. */
    @Test
    fun `a box over the whole screen takes the handle inside its top-right corner, off the bars`() {
        val box = OverlayBounds(0f, 0f, 1080f, 2400f)

        val handle = place(box)

        assertOnSafeArea(handle)
        assertTrue(handle.centreX() > box.centreX() && handle.centreY() < box.centreY())
    }
}
