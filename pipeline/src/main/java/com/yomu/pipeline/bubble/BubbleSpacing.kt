package com.yomu.pipeline.bubble

import android.graphics.RectF

private const val GUTTER_DP = 6f
// Allow a few more letters or a line on either side of the recovered interior, even for an
// unbroken word. An unusually long reply must not turn a single bubble into a panel-sized patch.
private const val EXTRA_WIDTH_DP = 20f
private const val EXTRA_HEIGHT_DP = 16f

/** Reserve space before any translation arrives, so a streamed bubble never needs to move. */
internal fun Map<Int, RenderArea>.reserveSpace(
    width: Int,
    height: Int,
    density: Float,
    drawn: List<FloatArray>
): Map<Int, RenderArea> {
    val gutter = GUTTER_DP * density
    val windows = mapValues { (_, area) ->
        val (left, top, right, bottom) = area.box
        val dx = EXTRA_WIDTH_DP * density
        val dy = EXTRA_HEIGHT_DP * density
        RectF(
            maxOf(0f, left - dx), maxOf(0f, top - dy),
            minOf(width.toFloat(), right + dx), minOf(height.toFloat(), bottom + dy)
        )
    }
    return mapValues { (id, area) ->
        val window = windows.getValue(id)
        val room = RectF(window)
        for ((key, other) in this) {
            if (key != id && window.near(windows.getValue(key), gutter)) {
                room.leaveSpace(area.glyphBox, other.glyphBox, gutter, shared = true)
            }
        }
        for (box in drawn) {
            if (window.near(RectF(box[0], box[1], box[2], box[3]), gutter)) {
                room.leaveSpace(area.glyphBox, box, gutter, shared = false)
            }
        }
        area.copy(limits = room)
    }
}

private fun RectF.near(other: RectF, gap: Float): Boolean =
    left < other.right + gap && right + gap > other.left && top < other.bottom + gap && bottom + gap > other.top

// Split the larger gap, using the same axis for both bubbles even on a diagonal. Keep the
// source glyphs covered if the detector left less than a gutter between them.
private fun RectF.leaveSpace(a: FloatArray, b: FloatArray, gap: Float, shared: Boolean) {
    val toRight = b[0] - a[2]
    val toLeft = a[0] - b[2]
    val below = b[1] - a[3]
    val above = a[1] - b[3]
    val distance = maxOf(toRight, toLeft, below, above)
    val spare = (distance - gap).coerceAtLeast(0f)
    val extra = if (shared) spare / 2f else spare
    when (distance) {
        toRight -> right = minOf(right, a[2] + extra)
        toLeft -> left = maxOf(left, a[0] - extra)
        below -> bottom = minOf(bottom, a[3] + extra)
        else -> top = maxOf(top, a[1] - extra)
    }
}
