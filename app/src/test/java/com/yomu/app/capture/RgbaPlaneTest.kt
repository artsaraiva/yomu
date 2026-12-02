package com.yomu.app.capture

import com.yomu.app.overlay.OverlayBounds
import com.yomu.app.service.PageFingerprint
import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A frame as the screen mirror holds it: RGBA bytes, each row padded past the frame's width. */
class RgbaPlaneTest {

    /**
     * Auto mode fingerprints the newest frame where it lies, and a translation fingerprints its copy; were the two to
     * differ, every settled page would look new and be translated again (#573).
     */
    @Test
    fun `a frame read in place fingerprints as its copied pixels do`() {
        val pixels = IntArray(WIDTH * HEIGHT) { index ->
            val x = index % WIDTH
            val y = index / WIDTH
            argb(red = x * 5 % 256, green = y * 3 % 256, blue = (x + y) * 7 % 256)
        }

        val inPlace = PageFingerprint.of(RgbaPlane(WIDTH, HEIGHT, padded(pixels), ROW_STRIDE, PIXEL_STRIDE), listOf(STATUS_BAR))
        val copied = PageFingerprint.of(pixels, WIDTH, HEIGHT, listOf(STATUS_BAR))

        assertTrue(inPlace.matches(copied))
        assertEquals(0f, inPlace.changedShare(copied))
    }

    /** Lays [pixels] out as the mirror does, with stray bytes in each row's padding. */
    private fun padded(pixels: IntArray): ByteBuffer {
        val buffer = ByteBuffer.allocate(ROW_STRIDE * HEIGHT)
        repeat(ROW_STRIDE * HEIGHT) { buffer.put(it, PADDING) }
        for (y in 0 until HEIGHT) for (x in 0 until WIDTH) {
            val pixel = pixels[y * WIDTH + x]
            val at = y * ROW_STRIDE + x * PIXEL_STRIDE
            buffer.put(at, (pixel shr 16).toByte())
            buffer.put(at + 1, (pixel shr 8).toByte())
            buffer.put(at + 2, pixel.toByte())
            buffer.put(at + 3, (pixel ushr 24).toByte())
        }
        return buffer
    }

    private fun argb(red: Int, green: Int, blue: Int): Int = (0xFF shl 24) or (red shl 16) or (green shl 8) or blue

    private companion object {
        const val WIDTH = 600
        const val HEIGHT = 1000
        const val PIXEL_STRIDE = 4
        const val ROW_STRIDE = (WIDTH + 24) * PIXEL_STRIDE
        const val PADDING: Byte = 0x7F
        val STATUS_BAR = OverlayBounds(0f, 0f, WIDTH.toFloat(), 40f)
    }
}
