package com.yomu.app.overlay

import android.os.Build
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager

/**
 * What an overlay window takes from the reading app beyond the touches that land on it (#553, #626). Only the window
 * holding input focus is offered system Back and the keyboard, under gesture and three-button navigation alike, so
 * anything but [None] moves focus from the reading app to the window, and [None] hands it back.
 */
internal enum class WindowInput {
    /** Nothing: focus, Back and the keyboard all stay with the reading app. */
    None,

    /** Back, while the window shows something Back closes ([CloseOnBack]); the keyboard stays the reading app's. */
    Back,

    /** Back and the keyboard, while a field in the window is typed in. */
    Keyboard
}

/**
 * Sets the flags that give a window [input]. Whatever it takes, touches beside the window still reach the windows below
 * it, as they do while it takes nothing.
 */
internal fun WindowManager.LayoutParams.take(input: WindowInput) {
    val focus = when (input) {
        WindowInput.None -> WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        // Focusable, but no target for the keyboard, so it never takes the keyboard from the reading app.
        WindowInput.Back -> WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM
        WindowInput.Keyboard -> 0
    }
    flags = flags and (WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM).inv() or
        focus or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
    val typing = input == WindowInput.Keyboard
    softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
        if (typing) WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE else WindowManager.LayoutParams.SOFT_INPUT_STATE_UNSPECIFIED
    // Lifted clear of the keyboard while typing, so the field stays in sight.
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        fitInsetsTypes = WindowInsets.Type.systemBars() or if (typing) WindowInsets.Type.ime() else 0
    }
}

/**
 * Gives [view]'s window, added with [params], the input [input] names, laying it out again only if that changes it.
 * Typing that ends with the window still taking Back keeps focus here, which alone would leave the keyboard up, so leaving
 * [WindowInput.Keyboard] hides it; call it while the field the keyboard serves is still in the window.
 */
internal fun WindowManager.setInput(view: View, params: WindowManager.LayoutParams, input: WindowInput) {
    val flags = params.flags
    val softInputMode = params.softInputMode
    params.take(input)
    if (params.flags == flags && params.softInputMode == softInputMode) return
    if (WindowManager.LayoutParams.mayUseInputMethod(flags) && input != WindowInput.Keyboard) {
        view.context.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(view.windowToken, 0)
    }
    updateViewLayout(view, params)
}
