package com.yomu.app.capture

import java.nio.ByteBuffer

/** A captured frame's pixels, read one at a time wherever they are held. */
interface FramePixels {
    val width: Int
    val height: Int

    /** The pixel in column [x] of row [y], as ARGB. */
    fun argb(x: Int, y: Int): Int
}

/**
 * The screen mirror's RGBA_8888 plane, read where it lies with no copy: [rowStride] bytes per row, which can run past
 * the frame's width, and [pixelStride] bytes per pixel.
 */
class RgbaPlane(
    override val width: Int,
    override val height: Int,
    private val buffer: ByteBuffer,
    private val rowStride: Int,
    private val pixelStride: Int
) : FramePixels {

    // A fingerprint reads a frame row by row, and one bulk read of a row is far quicker than a read per byte.
    private val rows = buffer.duplicate()
    private val row = ByteArray(width * pixelStride)
    private var rowRead = -1

    override fun argb(x: Int, y: Int): Int {
        if (y != rowRead) {
            rows.position(y * rowStride)
            rows.get(row)
            rowRead = y
        }
        val at = x * pixelStride
        return (byteAt(at + 3) shl 24) or (byteAt(at) shl 16) or (byteAt(at + 1) shl 8) or byteAt(at + 2)
    }

    private fun byteAt(index: Int): Int = row[index].toInt() and 0xFF
}
