package com.yomu.app.ui.theme

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import org.junit.Assert.assertTrue
import kotlin.math.abs

/** [color], which may be translucent, laid over the opaque [background], as the screen shows it. */
internal fun over(color: Int, background: Int): Int {
    val alpha = Color.alpha(color)
    fun channel(of: (Int) -> Int) = (of(color) * alpha + of(background) * (255 - alpha) + 127) / 255
    return Color.rgb(channel(Color::red), channel(Color::green), channel(Color::blue))
}

/** Fails unless [actual] is [expected] within a rounding step or two on each channel. */
internal fun assertNear(expected: Int, actual: Int) {
    val near = listOf(Color::red, Color::green, Color::blue).all { abs(it(expected) - it(actual)) <= 2 }
    assertTrue("expected #%06X, got #%06X".format(expected and 0xFFFFFF, actual and 0xFFFFFF), near)
}

/** Everything [view] draws, as the screen would show it. */
internal fun View.drawn(): Bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { draw(Canvas(it)) }
