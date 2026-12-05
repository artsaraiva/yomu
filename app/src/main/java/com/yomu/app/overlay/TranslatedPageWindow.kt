package com.yomu.app.overlay

import android.graphics.PixelFormat
import android.os.Build
import android.view.WindowInsets
import android.view.WindowManager

/** A transparent, full-screen overlay window that leaves input focus with the reading app until it takes a [WindowInput]. */
internal fun translatedPageWindowParams(): WindowManager.LayoutParams = WindowManager.LayoutParams(
    WindowManager.LayoutParams.MATCH_PARENT,
    WindowManager.LayoutParams.MATCH_PARENT,
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
    else
        WindowManager.LayoutParams.TYPE_PHONE,
    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
    PixelFormat.TRANSPARENT
).apply {
    // A reader that hides the status bar puts bubbles beside the camera cutout (#377). Bars are
    // fitted only while shown, so a bubble card never sits under the clock.
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        fitInsetsTypes = WindowInsets.Type.systemBars()
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
    }
}
