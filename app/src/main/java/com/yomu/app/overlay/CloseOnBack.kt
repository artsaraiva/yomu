package com.yomu.app.overlay

import android.os.Build
import android.view.KeyEvent
import android.view.View
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.annotation.RequiresApi

/**
 * Calls [close] on system Back while it [take]s Back for an overlay window, such as one showing a bubble card or the
 * reading panel (#626). The window is offered Back only while it takes [WindowInput.Back], and its root view's
 * dispatchKeyEvent hands each key to [onKey] first.
 *
 * Back reaches a window as KEYCODE_BACK, except once predictive back is on for the app, which targetSdk 36 does from
 * Android 16: Back then goes to the window's back callbacks first. So from Android 13 on a callback closes too, and a
 * Back key it has already answered arrives cancelled and closes nothing again.
 */
internal class CloseOnBack(private val close: () -> Unit) {
    private var root: View? = null
    private val callback = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) BackCallback(close) else null

    /** Closes on Back from now on, in the window [root] is the root view of, until [release]. */
    fun take(root: View) {
        if (this.root === root) return
        release()
        this.root = root
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) callback?.follow(root)
    }

    /** Leaves Back to the reading app again. */
    fun release() {
        val root = root ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) callback?.unfollow(root)
        this.root = null
    }

    /** True when [event] is Back while taken: it closes once the key comes up, unless the platform cancelled it. */
    fun onKey(event: KeyEvent): Boolean {
        if (root == null || event.keyCode != KeyEvent.KEYCODE_BACK) return false
        if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) close()
        return true
    }
}

/**
 * Keeps [onBack] registered with the back dispatcher of whichever window the followed view is in. A window put up again,
 * as [HideableWindows] does, has a new dispatcher, so it follows the view's attachment. Where predictive back is off,
 * the platform refuses the callback and Back arrives as a key instead.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class BackCallback(onBack: () -> Unit) : View.OnAttachStateChangeListener {
    private var dispatcher: OnBackInvokedDispatcher? = null

    // The platform posts the call without checking the callback is still registered: one landing after the window is
    // gone must not close, since closing lays out a window the window manager no longer has, and that throws.
    private val callback = OnBackInvokedCallback { if (dispatcher != null) onBack() }

    fun follow(view: View) {
        view.addOnAttachStateChangeListener(this)
        if (view.isAttachedToWindow) onViewAttachedToWindow(view)
    }

    fun unfollow(view: View) {
        view.removeOnAttachStateChangeListener(this)
        onViewDetachedFromWindow(view)
    }

    override fun onViewAttachedToWindow(view: View) {
        dispatcher = view.findOnBackInvokedDispatcher()?.apply {
            registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback)
        }
    }

    override fun onViewDetachedFromWindow(view: View) {
        dispatcher?.unregisterOnBackInvokedCallback(callback)
        dispatcher = null
    }
}
