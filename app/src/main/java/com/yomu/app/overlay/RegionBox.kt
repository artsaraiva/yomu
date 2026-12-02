package com.yomu.app.overlay

import android.graphics.PointF
import android.graphics.RectF
import kotlin.math.ceil
import kotlin.math.floor

/** Where a box the reader drags over the screen lies in the frame captured before the drag. */
internal object RegionBox {
    /** A box with a side on screen shorter than this, a tap included, is no box. */
    private const val MIN_SIDE_DP = 32f

    /**
     * The box dragged from [start] to [end], in screen pixels, in the pixels of a [frameWidth] × [frameHeight] capture
     * that the display shows [scaleX] and [scaleY] times as large: grown to whole pixels, then cut to the frame. Null when
     * either side of what is left, as it shows on screen, is under 32 dp at [density].
     */
    fun inCapture(start: PointF, end: PointF, scaleX: Float, scaleY: Float, frameWidth: Int, frameHeight: Int, density: Float): RectF? {
        val box = RectF(
            minOf(start.x, end.x) / scaleX,
            minOf(start.y, end.y) / scaleY,
            maxOf(start.x, end.x) / scaleX,
            maxOf(start.y, end.y) / scaleY
        )
        val whole = RectF(
            floor(box.left).coerceIn(0f, frameWidth.toFloat()),
            floor(box.top).coerceIn(0f, frameHeight.toFloat()),
            ceil(box.right).coerceIn(0f, frameWidth.toFloat()),
            ceil(box.bottom).coerceIn(0f, frameHeight.toFloat())
        )
        val minSide = MIN_SIDE_DP * density
        return whole.takeIf { it.width() * scaleX >= minSide && it.height() * scaleY >= minSide }
    }
}
