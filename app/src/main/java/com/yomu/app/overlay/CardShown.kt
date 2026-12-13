package com.yomu.app.overlay

import android.view.View

/**
 * Calls [shown] with true each time this bubble card comes on screen and false each time it leaves it, whether it is
 * closed, goes with its page, or its page is set aside and put back (#726). Call it before the card is added.
 */
internal fun View.reportShown(shown: (Boolean) -> Unit): View = apply {
    addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(view: View) = shown(true)
        override fun onViewDetachedFromWindow(view: View) = shown(false)
    })
}
