package com.yomu.app.overlay

/**
 * Where the kept box's "×" goes (#627): its square of touch, [halfTarget] each way from the centre of its disc, in screen
 * pixels, wholly on the [safe] area the bars and a cutout leave. The square meets [box] at most along an edge and never
 * reaches into it, so every tap inside the box reaches the manga app or a drawn bubble, and a disc smaller than the
 * square by the frame's gap stays clear of the box, where a capture of the box would hold it. First choice is just
 * above the box's top-right corner, where a close mark sits; then below it the same way; then beside it, near its top,
 * right before left. A box that leaves no room on any side takes it inside its top-right corner, where the reader can
 * still reach it.
 */
internal fun removeHandleSquare(box: OverlayBounds, safe: OverlayBounds, halfTarget: Float): OverlayBounds {
    fun across(x: Float) = x.coerceIn(safe.left + halfTarget, maxOf(safe.left + halfTarget, safe.right - halfTarget))
    fun down(y: Float) = y.coerceIn(safe.top + halfTarget, maxOf(safe.top + halfTarget, safe.bottom - halfTarget))

    // A quarter of the square past the box's right edge, so the disc sits over the frame's corner; the screen's edge pushes it back.
    val x = across(box.right + halfTarget / 2)
    val above = box.top - halfTarget
    val below = box.bottom + halfTarget
    val right = box.right + halfTarget
    val left = box.left - halfTarget
    val (centreX, centreY) = when {
        above - halfTarget >= safe.top -> x to above
        below + halfTarget <= safe.bottom -> x to below
        right + halfTarget <= safe.right -> right to down(box.top)
        left - halfTarget >= safe.left -> left to down(box.top)
        else -> across(box.right - halfTarget) to down(box.top + halfTarget)
    }
    return OverlayBounds(centreX - halfTarget, centreY - halfTarget, centreX + halfTarget, centreY + halfTarget)
}
