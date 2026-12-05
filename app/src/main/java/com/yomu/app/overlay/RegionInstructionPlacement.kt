package com.yomu.app.overlay

import android.graphics.Point
import android.graphics.Rect

/** The instruction capsule's place on the box layer, in the layer's pixels. */
internal data class InstructionFrame(val x: Int, val y: Int, val width: Int, val height: Int)

/**
 * Places the box layer's instruction (#618) on a [layer] the system takes [taken] pixels of at each edge. The capsule
 * sits at the top of what is left, [margin] clear of it, centred and at most [maxWidth] wide: under the status bar a
 * manga app keeps its own toolbar and a page its margin, so a drag over a bubble is least likely to start there.
 * [sizeWithin] returns the size the capsule takes when it may be at most that wide.
 */
internal fun instructionFrame(layer: Point, taken: Rect, margin: Int, maxWidth: Int, sizeWithin: (maxWidth: Int) -> Point): InstructionFrame {
    val roomAcross = (layer.x - taken.left - taken.right - 2 * margin).coerceAtLeast(1)
    val roomDown = (layer.y - taken.top - taken.bottom - 2 * margin).coerceAtLeast(1)
    val widest = minOf(roomAcross, maxWidth)
    val size = sizeWithin(widest)
    val width = size.x.coerceIn(1, widest)
    return InstructionFrame(
        x = taken.left + margin + (roomAcross - width) / 2,
        y = taken.top + margin,
        width = width,
        height = size.y.coerceIn(1, roomDown)
    )
}
