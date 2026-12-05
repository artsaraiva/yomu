package com.yomu.app.overlay

import android.graphics.Rect
import android.os.Build
import android.view.WindowInsets

/**
 * What the system keeps of a window laid out over the whole screen: [taken] pixels at each edge for its bars, a cutout
 * and the areas its own gestures start from, and whether a drag from a side edge goes Back ([sidesGoBack]), as it does
 * with gesture navigation.
 */
internal data class SystemEdges(val taken: Rect, val sidesGoBack: Boolean) {
    companion object {
        val NONE = SystemEdges(Rect(), sidesGoBack = false)
    }
}

/** The edges the system keeps under these insets. Before Android 10 there is no gesture navigation to keep a side for. */
internal fun WindowInsets.systemEdges(): SystemEdges {
    val (drawnOn, gestures) = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> {
            val bars = getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            val gestures = getInsets(WindowInsets.Type.systemGestures())
            Rect(bars.left, bars.top, bars.right, bars.bottom) to Rect(gestures.left, gestures.top, gestures.right, gestures.bottom)
        }
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
            @Suppress("DEPRECATION")
            val gestures = systemGestureInsets
            legacyBars() to Rect(gestures.left, gestures.top, gestures.right, gestures.bottom)
        }
        else -> legacyBars().let { it to it }
    }
    val taken = Rect(
        maxOf(drawnOn.left, gestures.left), maxOf(drawnOn.top, gestures.top),
        maxOf(drawnOn.right, gestures.right), maxOf(drawnOn.bottom, gestures.bottom)
    )
    // A bar or a cutout on a side is no gesture area: only a side kept beyond them is where Back starts.
    return SystemEdges(taken, sidesGoBack = gestures.left > drawnOn.left || gestures.right > drawnOn.right)
}

@Suppress("DEPRECATION")
private fun WindowInsets.legacyBars() = Rect(systemWindowInsetLeft, systemWindowInsetTop, systemWindowInsetRight, systemWindowInsetBottom)
