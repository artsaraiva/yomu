package com.yomu.app.overlay

import kotlin.math.sqrt

/**
 * Where the kept box's "×" goes (#627): its square of touch, [halfTarget] each way from the centre of a disc of [radius],
 * in screen pixels, wholly on the [safe] area the bars and a cutout leave. The disc stays [gap] clear of [box], since a
 * capture of the box would hold it. First choice is up and to the right of the box's top-right corner, where a close
 * mark sits; then above the box, near its right end; then below it the same way; then beside it, near its top, right
 * before left. A box that leaves no room on any side takes it inside its top-right corner, where the reader can still
 * reach it.
 */
internal fun removeHandleSquare(box: OverlayBounds, safe: OverlayBounds, radius: Float, gap: Float, halfTarget: Float): OverlayBounds {
    val clear = radius + gap
    // Off a corner this far each way, the disc is clear of the box by the gap.
    val diagonal = clear / sqrt(2f)
    fun across(x: Float) = x.coerceIn(safe.left + halfTarget, maxOf(safe.left + halfTarget, safe.right - halfTarget))
    fun down(y: Float) = y.coerceIn(safe.top + halfTarget, maxOf(safe.top + halfTarget, safe.bottom - halfTarget))

    val x = across(box.right + diagonal)
    // Pushed back from the corner, the disc must sit wholly above or below the box instead.
    val offCorner = if (x == box.right + diagonal) diagonal else clear
    val above = box.top - offCorner
    val below = box.bottom + offCorner
    val right = box.right + clear
    val left = box.left - clear
    val (centreX, centreY) = when {
        above - halfTarget >= safe.top -> x to above
        below + halfTarget <= safe.bottom -> x to below
        right + halfTarget <= safe.right -> right to down(box.top)
        left - halfTarget >= safe.left -> left to down(box.top)
        else -> across(box.right - halfTarget) to down(box.top + halfTarget)
    }
    return OverlayBounds(centreX - halfTarget, centreY - halfTarget, centreX + halfTarget, centreY + halfTarget)
}
