package com.yomu.app.service

import android.graphics.Bitmap
import com.yomu.app.capture.FramePixels
import com.yomu.app.overlay.OverlayBounds
import kotlin.math.abs
import kotlin.math.ceil

/**
 * A coarse picture of a captured frame for [PageRecall] and auto mode: the mean luminance of each cell of a
 * [GRID] × [GRID] grid. A cell touching an ignored region is left out, and two frames are compared
 * only on the cells both kept, so the status bar clock or a moved floating button never decides a match.
 */
class PageFingerprint private constructor(
    private val width: Int,
    private val height: Int,
    private val cells: IntArray
) {

    /** Requires equal frame dimensions and at most 4/255 luminance difference in each cell neither frame ignores. */
    fun matches(other: PageFingerprint): Boolean =
        width == other.width && height == other.height && cells.indices.all { cell ->
            cells[cell] == IGNORED || other.cells[cell] == IGNORED || abs(cells[cell] - other.cells[cell]) <= TOLERANCE
        }

    /**
     * The share, 0 to 1, of the cells neither frame ignores that differ by more than 4/255; 1 for frames of different
     * dimensions, or with no cell both kept, since nothing then says they show the same page.
     */
    fun changedShare(other: PageFingerprint): Float {
        if (width != other.width || height != other.height) return 1f
        val compared = cells.indices.filter { cells[it] != IGNORED && other.cells[it] != IGNORED }
        if (compared.isEmpty()) return 1f
        return compared.count { abs(cells[it] - other.cells[it]) > TOLERANCE }.toFloat() / compared.size
    }

    /** True when the frames have equal dimensions and at least one cell neither ignores, so [changedShare] measures a change. */
    fun comparableWith(other: PageFingerprint): Boolean =
        width == other.width && height == other.height && cells.indices.any { cells[it] != IGNORED && other.cells[it] != IGNORED }

    companion object {
        private const val GRID = 32
        private const val SAMPLES = 8
        private const val TOLERANCE = 4
        private const val IGNORED = -1

        /**
         * Builds a fingerprint from [bitmap], or only the part of it [within] a kept box, excluding cells touching
         * [ignored] regions; both are in bitmap pixel coordinates.
         */
        fun of(bitmap: Bitmap, ignored: List<OverlayBounds>, within: OverlayBounds? = null): PageFingerprint {
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            return of(pixels, bitmap.width, bitmap.height, ignored, within)
        }

        /** [pixels] are ARGB, row by row, as `Bitmap.getPixels` fills them; [ignored] and [within] are in the same pixel space. */
        fun of(pixels: IntArray, width: Int, height: Int, ignored: List<OverlayBounds>, within: OverlayBounds? = null): PageFingerprint =
            of(ArgbPixels(width, height, pixels), ignored, within)

        /**
         * Builds a fingerprint of only the part of [frame] [within] a kept box (#582), its grid laid over the box alone,
         * so a box narrower than a cell of the whole screen's grid still has cells to compare. [ignored] is in [frame]'s
         * pixel coordinates. Two such fingerprints of one box differ only where the box does, so auto mode reads a change
         * of chrome outside the box as no new page.
         */
        fun of(frame: FramePixels, ignored: List<OverlayBounds>, within: OverlayBounds?): PageFingerprint {
            if (within == null) return of(frame, ignored)
            val left = within.left.toInt().coerceIn(0, frame.width)
            val top = within.top.toInt().coerceIn(0, frame.height)
            val right = ceil(within.right).toInt().coerceIn(left, frame.width)
            val bottom = ceil(within.bottom).toInt().coerceIn(top, frame.height)
            val shifted = ignored.map { OverlayBounds(it.left - left, it.top - top, it.right - left, it.bottom - top) }
            return of(FramePart(frame, left, top, right - left, bottom - top), shifted)
        }

        /**
         * Builds a fingerprint from [frame], excluding cells touching [ignored] regions in its pixel coordinates. A
         * cell's mean is taken over about [SAMPLES] × [SAMPLES] of its pixels spread evenly across it, so auto mode can
         * check each settled frame where it lies (#573); a frame of at most [GRID] × [SAMPLES] a side is read whole.
         */
        fun of(frame: FramePixels, ignored: List<OverlayBounds>): PageFingerprint {
            val width = frame.width
            val height = frame.height
            val stepX = (width / (GRID * SAMPLES)).coerceAtLeast(1)
            val stepY = (height / (GRID * SAMPLES)).coerceAtLeast(1)
            val sums = LongArray(GRID * GRID)
            val counts = IntArray(GRID * GRID)
            for (y in 0 until height step stepY) {
                val row = y * GRID / height * GRID
                for (x in 0 until width step stepX) {
                    val cell = row + x * GRID / width
                    sums[cell] += luminance(frame.argb(x, y)).toLong()
                    counts[cell]++
                }
            }
            val cells = IntArray(GRID * GRID) { cell -> if (counts[cell] == 0) IGNORED else (sums[cell] / counts[cell]).toInt() }
            for (region in ignored) {
                for (row in cellsCovering(region.top, region.bottom, height)) {
                    for (column in cellsCovering(region.left, region.right, width)) cells[row * GRID + column] = IGNORED
                }
            }
            return PageFingerprint(width, height, cells)
        }

        /** BT.601 luma of an ARGB pixel, 0–255, in integer weights summing to 256. */
        private fun luminance(pixel: Int): Int =
            (77 * (pixel shr 16 and 0xFF) + 150 * (pixel shr 8 and 0xFF) + 29 * (pixel and 0xFF)) shr 8

        /** Maps the pixel interval from [start] inclusive to [end] exclusive to grid cells, clipped to [size]. */
        private fun cellsCovering(start: Float, end: Float, size: Int): IntRange {
            val first = start.toInt().coerceAtLeast(0)
            val last = ceil(end).toInt().coerceAtMost(size) - 1
            return if (first > last) IntRange.EMPTY else first * GRID / size..last * GRID / size
        }
    }
}

/** The [width] × [height] part of [frame] whose top-left pixel is ([left], [top]). */
private class FramePart(
    private val frame: FramePixels,
    private val left: Int,
    private val top: Int,
    override val width: Int,
    override val height: Int
) : FramePixels {
    override fun argb(x: Int, y: Int): Int = frame.argb(left + x, top + y)
}

/** Pixels held row by row as ARGB ints. */
private class ArgbPixels(override val width: Int, override val height: Int, private val pixels: IntArray) : FramePixels {
    override fun argb(x: Int, y: Int): Int = pixels[y * width + x]
}
