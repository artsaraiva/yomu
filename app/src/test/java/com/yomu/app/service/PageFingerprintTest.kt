package com.yomu.app.service

import com.yomu.app.overlay.OverlayBounds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A fingerprint taken [within] a kept box (#582) watches only that box, so auto mode turns pages on what it reads. */
class PageFingerprintTest {

    private val width = 256
    private val height = 256
    private val statusBar = OverlayBounds(0f, 0f, width.toFloat(), 24f)
    private val box = OverlayBounds(64f, 64f, 192f, 192f)

    /** Encodes a grayscale level as an opaque ARGB pixel for synthetic captures. */
    private fun gray(level: Int): Int = (0xFF shl 24) or (level shl 16) or (level shl 8) or level

    /** Textured art, with [change] applied to each pixel's level. */
    private fun page(change: (x: Int, y: Int, level: Int) -> Int = { _, _, level -> level }): IntArray =
        IntArray(width * height) { index ->
            val x = index % width
            val y = index / width
            change(x, y, (x * 7 + y * 13) % 200)
        }.map(::gray).toIntArray()

    private fun inBox(region: OverlayBounds, x: Int, y: Int) =
        x >= region.left && x < region.right && y >= region.top && y < region.bottom

    private fun fingerprint(pixels: IntArray, ignored: List<OverlayBounds> = listOf(statusBar), within: OverlayBounds? = box) =
        PageFingerprint.of(pixels, width, height, ignored, within)

    @Test
    fun `a change outside the box is no new page`() {
        val before = fingerprint(page())
        val chromeChanged = fingerprint(page { x, y, level -> if (inBox(box, x, y)) level else 255 - level })

        assertEquals(0f, chromeChanged.changedShare(before))
        assertTrue(chromeChanged.matches(before))
    }

    @Test
    fun `a change over half the box is a new page`() {
        val before = fingerprint(page())
        val lowerHalf = OverlayBounds(box.left, 128f, box.right, box.bottom)
        val turned = fingerprint(page { x, y, level -> if (inBox(lowerHalf, x, y)) 255 - level else level })

        assertEquals(0.5f, turned.changedShare(before), 0.05f)
    }

    @Test
    fun `the floating button over the box still decides nothing`() {
        val button = OverlayBounds(96f, 96f, 128f, 128f)
        val before = fingerprint(page(), ignored = listOf(statusBar, button))
        val buttonRedrawn = fingerprint(page { x, y, level -> if (inBox(button, x, y)) 255 else level }, ignored = listOf(statusBar, button))

        assertEquals(0f, buttonRedrawn.changedShare(before))
    }

    /** Cells straddling the edge of a box narrower than the screen's grid cells would leave nothing to compare. */
    @Test
    fun `a box narrower than a cell of the screen's grid still finds the same page unchanged`() {
        val narrow = OverlayBounds(3f, 40f, 9f, 46f)

        val first = fingerprint(page(), within = narrow)
        val again = fingerprint(page(), within = narrow)

        assertEquals(0f, again.changedShare(first))
    }

    @Test
    fun `without a box the whole screen is watched`() {
        val before = fingerprint(page(), within = null)
        val chromeChanged = fingerprint(page { x, y, level -> if (inBox(box, x, y)) level else 255 - level }, within = null)

        assertTrue(chromeChanged.changedShare(before) > 0.5f)
    }
}
