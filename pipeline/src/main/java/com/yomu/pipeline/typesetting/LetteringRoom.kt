package com.yomu.pipeline.typesetting

import android.graphics.RectF
import com.yomu.pipeline.bubble.RenderArea

internal const val PADDING = 0.1f
private const val CONTENT = 1 - PADDING * 2

/** Fit against the space actually available, including when a page edge forces growth off centre. */
internal class LetteringRoom(area: RenderArea) {
    private val limits = area.limits
    val bounds = if (limits == null) area.box else limits.crop(area.box)
    val shape = area.shape?.takeIf { limits == null || limits.contains(it.bounds[0], it.bounds[1], it.bounds[2], it.bounds[3]) }
    val width = (bounds[2] - bounds[0]) * CONTENT
    val height = (bounds[3] - bounds[1]) * CONTENT
    val maxWidth = limits?.let { it.width() * CONTENT } ?: Float.MAX_VALUE
    val maxHeight = limits?.let { it.height() * CONTENT } ?: Float.MAX_VALUE

    /** Retain the original array when no expansion was needed, for the page report's growth flag. */
    fun grownBounds(textWidth: Float, textHeight: Float): FloatArray {
        val width = maxOf(bounds[2] - bounds[0], textWidth / CONTENT)
        val height = maxOf(bounds[3] - bounds[1], textHeight / CONTENT)
        if (width == bounds[2] - bounds[0] && height == bounds[3] - bounds[1]) return bounds
        val x = (bounds[0] + bounds[2] - width) / 2f
        val y = (bounds[1] + bounds[3] - height) / 2f
        if (limits == null) return floatArrayOf(x, y, x + width, y + height)
        val left = x.coerceAtMost(limits.right - width).coerceAtLeast(limits.left)
        val top = y.coerceAtMost(limits.bottom - height).coerceAtLeast(limits.top)
        return floatArrayOf(left, top, minOf(left + width, limits.right), minOf(top + height, limits.bottom))
    }

    private fun RectF.crop(box: FloatArray) = floatArrayOf(
        maxOf(left, box[0]), maxOf(top, box[1]), minOf(right, box[2]), minOf(bottom, box[3])
    )
}
