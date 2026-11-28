package com.yomu.app.ui.settings

import kotlin.math.roundToInt

/** The Text size stepper on the Settings root: 10% steps between 50% and 200% of the fitted size. */
internal object TextSize {
    private const val MIN_TENTHS = 5
    private const val MAX_TENTHS = 20

    /** [scale] snapped to its nearest step, then moved one step, never past either end. */
    fun step(scale: Float, up: Boolean): Float = ((tenths(scale) + if (up) 1 else -1).coerceIn(MIN_TENTHS, MAX_TENTHS)) / 10f

    fun canStep(scale: Float, up: Boolean): Boolean = if (up) tenths(scale) < MAX_TENTHS else tenths(scale) > MIN_TENTHS

    fun label(scale: Float): String = "${(scale * 100).roundToInt()}%"

    private fun tenths(scale: Float) = (scale * 10).roundToInt()
}
