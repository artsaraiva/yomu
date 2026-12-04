package com.yomu.app.overlay

import android.graphics.RectF
import kotlin.math.abs

/** What the reading panel's row and the floating button's accessibility action call the edit of a kept box (#608). */
internal const val ADJUST_BOX = "Adjust the box"

/**
 * The reader's edit of a kept box on the box layer (#605), one touch at a time, in screen pixels: a drag inside [box]
 * moves it, a drag that starts within [reach] of a corner resizes it from that corner, a drag outside both draws a
 * fresh box in its place, and a tap outside both finishes the edit. A touch that stays within [slop] of where it went
 * down is a tap and moves nothing.
 */
internal class BoxEdit(start: RectF, private val screen: RectF, private val minSide: Float, private val reach: Float, private val slop: Float) {
    // Before Android 11 the layer can leave out a cutout the kept box reaches into.
    private val current = RectF(start).apply { if (!intersect(screen)) set(screen) }
    private val before = RectF()
    private var downX = 0f
    private var downY = 0f
    private val gesture = TouchGestureClassifier(slop)
    private var corner: Corner? = null
    private var inside = false

    /** The box as the edit has left it so far. */
    val box: RectF get() = RectF(current)

    fun down(x: Float, y: Float) {
        downX = x
        downY = y
        before.set(current)
        corner = cornerAt(x, y)
        inside = current.contains(x, y)
        gesture.onActionDown(x, y)
    }

    fun move(x: Float, y: Float) {
        if (!gesture.onActionMove(x, y)) return
        current.set(before)
        val grabbed = corner
        when {
            grabbed != null -> resize(grabbed, x - downX, y - downY)
            inside -> shift(x - downX, y - downY)
            else -> freshBox(x, y)
        }
    }

    /** Ends the touch at ([x], [y]); true when it was a tap outside the box and its corners, which finishes the edit. */
    fun up(x: Float, y: Float): Boolean {
        move(x, y)
        val dragged = gesture.onActionUp(x, y) == TouchGestureClassifier.Gesture.DRAG
        val outside = corner == null && !inside
        // A fresh box too small to read is no box (#575), so the one before it stays.
        if (outside && dragged && (current.width() < minSide || current.height() < minSide)) current.set(before)
        return outside && !dragged
    }

    /** Sets the box to run from where the touch went down to ([x], [y]), cut to the screen. */
    private fun freshBox(x: Float, y: Float) {
        current.set(minOf(downX, x), minOf(downY, y), maxOf(downX, x), maxOf(downY, y))
        current.intersect(screen)
    }

    private fun shift(dx: Float, dy: Float) {
        current.offset(
            dx.coerceIn(screen.left - before.left, screen.right - before.right),
            dy.coerceIn(screen.top - before.top, screen.bottom - before.bottom)
        )
    }

    /**
     * Moves [grabbed] by ([dx], [dy]), no closer than [minSide] to the edges opposite and no further than the screen; the
     * screen wins for a box the screen already cut narrower than that.
     */
    private fun resize(grabbed: Corner, dx: Float, dy: Float) {
        if (grabbed.left) {
            current.left = maxOf(screen.left, minOf(before.left + dx, before.right - minSide))
        } else {
            current.right = minOf(screen.right, maxOf(before.right + dx, before.left + minSide))
        }
        if (grabbed.top) {
            current.top = maxOf(screen.top, minOf(before.top + dy, before.bottom - minSide))
        } else {
            current.bottom = minOf(screen.bottom, maxOf(before.bottom + dy, before.top + minSide))
        }
    }

    /**
     * The corner nearest ([x], [y]) within [reach] of it, or null. Inside the box a corner reaches at most a third of the
     * shorter side, so the middle of even the smallest box is left to move it.
     */
    private fun cornerAt(x: Float, y: Float): Corner? {
        val within = if (current.contains(x, y)) minOf(reach, minOf(current.width(), current.height()) / 3) else reach
        return Corner.entries
            .map { it to maxOf(abs(x - it.x(current)), abs(y - it.y(current))) }
            .filter { (_, distance) -> distance <= within }
            .minByOrNull { (_, distance) -> distance }
            ?.first
    }

    private enum class Corner(val left: Boolean, val top: Boolean) {
        TOP_LEFT(true, true), TOP_RIGHT(false, true), BOTTOM_LEFT(true, false), BOTTOM_RIGHT(false, false);

        fun x(box: RectF) = if (left) box.left else box.right
        fun y(box: RectF) = if (top) box.top else box.bottom
    }
}
