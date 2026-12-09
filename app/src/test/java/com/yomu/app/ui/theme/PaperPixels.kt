package com.yomu.app.ui.theme

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onNodeWithTag
import org.junit.Assert.assertTrue
import kotlin.math.abs
import kotlin.math.cbrt
import kotlin.math.pow

/**
 * Everything [this] view draws over [background], as the screen would show it. Drawn in software, so it works under
 * Robolectric. Give a window that is see-through in places, such as a popup's scrim, an opaque [background].
 */
internal fun View.drawn(background: Int = Color.TRANSPARENT): Bitmap =
    Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { Canvas(it).apply { drawColor(background) }.let(::draw) }

/**
 * What the node tagged [tag] draws, cut from the activity's content with [around] pixels of what lies about it on
 * every side, such as its shadow. It is drawn with [View.drawn], because `captureToImage` waits under Robolectric for
 * a frame that never comes.
 */
internal fun AndroidComposeTestRule<*, ComponentActivity>.drawn(tag: String, around: Int = 0): Bitmap {
    waitForIdle()
    val content = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0).drawn()
    val bounds = onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
    return Bitmap.createBitmap(
        content,
        bounds.left.toInt() - around,
        bounds.top.toInt() - around,
        bounds.width.toInt() + 2 * around,
        bounds.height.toInt() + 2 * around
    )
}

/** Every pixel of the bitmap, row by row. */
internal fun Bitmap.pixels(): IntArray = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }

/** [color], which may be translucent, laid over the opaque [background], as the screen shows it. */
internal fun over(color: Int, background: Int): Int {
    val alpha = Color.alpha(color)
    fun channel(of: (Int) -> Int) = (of(color) * alpha + of(background) * (255 - alpha) + 127) / 255
    return Color.rgb(channel(Color::red), channel(Color::green), channel(Color::blue))
}

/** Whether [actual] is [expected] within [tolerance] on each channel: a rounding step or two unless told otherwise. */
internal fun near(expected: Int, actual: Int, tolerance: Int = 2): Boolean =
    listOf(Color::red, Color::green, Color::blue).all { abs(it(expected) - it(actual)) <= tolerance }

/** Fails unless [actual] is [near] [expected]. */
internal fun assertNear(expected: Int, actual: Int, tolerance: Int = 2) {
    assertTrue("expected #%06X, got #%06X".format(expected and 0xFFFFFF, actual and 0xFFFFFF), near(expected, actual, tolerance))
}

/** The WCAG contrast ratio between two opaque ARGB colours, from 1 to 21. */
internal fun contrast(a: Int, b: Int): Double {
    val (one, other) = luminance(a) to luminance(b)
    return (maxOf(one, other) + 0.05) / (minOf(one, other) + 0.05)
}

/**
 * The CIELAB lightness L* of an opaque ARGB colour, from 0 (black) to 100 (white). Equal steps look about equally far
 * apart, in the dark as in the light, which WCAG [contrast] does not: it squeezes every dark pair towards 1.
 */
internal fun lightness(color: Int): Double {
    val y = luminance(color)
    return if (y > LAB_EPSILON) 116 * cbrt(y) - 16 else LAB_KAPPA * y
}

private const val LAB_EPSILON = 216.0 / 24389
private const val LAB_KAPPA = 24389.0 / 27

private fun luminance(color: Int): Double {
    val channels = listOf(16, 8, 0).map { shift ->
        val value = ((color shr shift) and 255) / 255.0
        if (value <= 0.04045) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
    }
    return channels[0] * 0.2126 + channels[1] * 0.7152 + channels[2] * 0.0722
}
