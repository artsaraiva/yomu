package com.yomu.app.overlay

import android.graphics.RectF

/**
 * The reader's edit of a kept box on the box layer (#605), one touch at a time, in screen pixels: a drag inside [box]
 * moves it.
 */
internal class BoxEdit(start: RectF, private val screen: RectF, private val minSide: Float, private val reach: Float, private val slop: Float) {
    private val current = RectF(start)
    private val before = RectF()
    private var downX = 0f
    private var downY = 0f

    /** The box as the edit has left it so far. */
    val box: RectF get() = RectF(current)

    fun down(x: Float, y: Float) {
        downX = x
        downY = y
        before.set(current)
    }

    fun move(x: Float, y: Float) {
        current.set(before)
        val dx = (x - downX).coerceIn(screen.left - before.left, screen.right - before.right)
        val dy = (y - downY).coerceIn(screen.top - before.top, screen.bottom - before.bottom)
        current.offset(dx, dy)
    }

    /** Ends the touch at ([x], [y]). */
    fun up(x: Float, y: Float): Boolean {
        move(x, y)
        return false
    }
}
