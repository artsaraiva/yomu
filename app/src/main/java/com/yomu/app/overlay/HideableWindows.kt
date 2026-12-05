package com.yomu.app.overlay

import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.WindowMetrics
import androidx.annotation.RequiresApi

/**
 * The window manager the overlays that belong on the manga page add their windows through (#617). While [hidden], none
 * of those windows is on screen: one already up is taken down, and one added or laid out anew is only remembered.
 * Unhiding puts each back with the layout it last had, in the order they were added, so they stack as they did. An
 * overlay that works through it needs no hidden state of its own, and what it does while hidden shows once unhidden.
 */
class HideableWindows(private val real: WindowManager) : WindowManager by real {
    /** Every window added and not removed since, oldest first, with the layout it was last given. */
    private val windows = LinkedHashMap<View, ViewGroup.LayoutParams>()

    /** Setting it to what it already is does nothing, so no window is taken down or put up twice. On the main thread. */
    var hidden = false
        set(value) {
            if (field == value) return
            field = value
            // Immediate, so a window is gone before an unhide in the same frame adds it again.
            if (value) windows.keys.forEach(real::removeViewImmediate) else windows.forEach(real::addView)
        }

    override fun addView(view: View, params: ViewGroup.LayoutParams) {
        if (!hidden) real.addView(view, params)
        windows[view] = params
    }

    override fun updateViewLayout(view: View, params: ViewGroup.LayoutParams) {
        if (!hidden) real.updateViewLayout(view, params)
        // Kept in its place in the order: a new layout does not restack a window.
        if (view in windows) windows[view] = params
    }

    override fun removeView(view: View) {
        if (windows.remove(view) != null && hidden) return
        real.removeView(view)
    }

    override fun removeViewImmediate(view: View) {
        if (windows.remove(view) != null && hidden) return
        real.removeViewImmediate(view)
    }

    // Kotlin's delegation leaves out an interface's default methods, and these two throw by default.
    @RequiresApi(Build.VERSION_CODES.R)
    override fun getCurrentWindowMetrics(): WindowMetrics = real.currentWindowMetrics

    @RequiresApi(Build.VERSION_CODES.R)
    override fun getMaximumWindowMetrics(): WindowMetrics = real.maximumWindowMetrics
}
