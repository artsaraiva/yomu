package com.yomu.app.ui.theme

import android.graphics.Bitmap
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.core.view.drawToBitmap
import kotlin.math.pow

/**
 * What the node tagged [tag] draws, cut from the activity's content. Drawn in software, because `captureToImage` waits
 * under Robolectric for a frame that never comes.
 */
internal fun AndroidComposeTestRule<*, ComponentActivity>.drawn(tag: String): Bitmap {
    waitForIdle()
    val content = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0).drawToBitmap()
    val bounds = onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
    return Bitmap.createBitmap(content, bounds.left.toInt(), bounds.top.toInt(), bounds.width.toInt(), bounds.height.toInt())
}

/** Every pixel of the bitmap, row by row. */
internal fun Bitmap.pixels(): IntArray = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }

/** The WCAG contrast ratio between two opaque ARGB colours, from 1 to 21. */
internal fun contrast(a: Int, b: Int): Double {
    val (one, other) = luminance(a) to luminance(b)
    return (maxOf(one, other) + 0.05) / (minOf(one, other) + 0.05)
}

private fun luminance(color: Int): Double {
    val channels = listOf(16, 8, 0).map { shift ->
        val value = ((color shr shift) and 255) / 255.0
        if (value <= 0.04045) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
    }
    return channels[0] * 0.2126 + channels[1] * 0.7152 + channels[2] * 0.0722
}
