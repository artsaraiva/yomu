package com.yomu.app.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Point
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import com.yomu.app.R

class FloatingButtonOverlay(
    private val context: Context,
    private val windowManager: WindowManager
) {
    private var buttonView: FloatingButtonView? = null
    private var buttonParams: WindowManager.LayoutParams? = null
    private var touchLayer: View? = null
    private var capsuleView: ProgressCapsuleView? = null
    private var capsuleParams: WindowManager.LayoutParams? = null
    private var progress: Pair<String, Int>? = null
    private val margin = (8 * context.resources.displayMetrics.density).toInt()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var heldTap: Runnable? = null

    /**
     * Shows the button. A tap calls [onTap], a long-press [onLongPress], and two taps in quick succession [onDoubleTap],
     * but only while [awaitsDoubleTap] says so (#605): only then does a single tap wait out the double-tap time first.
     */
    fun show(
        initialX: Int,
        initialY: Int,
        onTap: () -> Unit,
        onDragEnd: (x: Int, y: Int) -> Unit,
        onLongPress: (() -> Unit)? = null,
        onPress: (() -> Unit)? = null,
        onDoubleTap: (() -> Unit)? = null,
        awaitsDoubleTap: () -> Boolean = { false }
    ): FloatingButtonView {
        buttonView?.let { return it }

        val sizePx = (56 * context.resources.displayMetrics.density).toInt()
        val available = overlayControlSize(context, windowManager)
        val maxX = (available.x - sizePx - margin).coerceAtLeast(margin)
        val maxY = (available.y - sizePx - margin).coerceAtLeast(margin)

        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = initialX.coerceIn(margin, maxX)
            y = initialY.coerceIn(margin, maxY)
        }

        val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
        val gestureClassifier = TouchGestureClassifier(touchSlop)
        var startX = params.x
        var startY = params.y
        var downRawX = 0f
        var downRawY = 0f

        val view = FloatingButtonView(context).apply {
            setOnClickListener { onTap() }
            // The touch listener takes every touch, so these two are reached only by an accessibility service, which
            // sends the button clicks and never raw touches: neither the hold nor the double-tap gets through (#608).
            onLongPress?.let { open -> setOnLongClickListener { open(); true } }
            onDoubleTap?.let { accessibilityDelegate = AdjustBoxDelegate(it, awaitsDoubleTap) }
            setOnTouchListener { touchedView, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        startX = params.x
                        startY = params.y
                        downRawX = event.rawX
                        downRawY = event.rawY
                        gestureClassifier.onActionDown(event.rawX, event.rawY)
                        // A second press in time makes a held tap wait for how this press ends.
                        heldTap?.let(mainHandler::removeCallbacks)
                        onPress?.invoke()
                    }

                    MotionEvent.ACTION_MOVE -> {
                        if (gestureClassifier.onActionMove(event.rawX, event.rawY)) {
                            val dx = (event.rawX - downRawX).toInt()
                            val dy = (event.rawY - downRawY).toInt()
                            val currentSize = overlayControlSize(context, windowManager)
                            params.x = (startX + dx).coerceIn(margin, (currentSize.x - sizePx - margin).coerceAtLeast(margin))
                            params.y = (startY + dy).coerceIn(margin, (currentSize.y - sizePx - margin).coerceAtLeast(margin))
                            windowManager.updateViewLayout(touchedView, params)
                            placeCapsule()
                        }
                    }

                    MotionEvent.ACTION_UP -> {
                        val gesture = gestureClassifier.onActionUp(event.rawX, event.rawY)
                        val held = heldTap
                        heldTap = null
                        if (held != null && gesture == TouchGestureClassifier.Gesture.TAP) {
                            onDoubleTap?.invoke()
                            return@setOnTouchListener true
                        }
                        // A second press that was no tap leaves the first one a tap.
                        held?.run()
                        when (gesture) {
                            TouchGestureClassifier.Gesture.TAP ->
                                if (onDoubleTap != null && awaitsDoubleTap()) holdTap(touchedView, awaitsDoubleTap) else touchedView.performClick()
                            TouchGestureClassifier.Gesture.DRAG -> onDragEnd(params.x, params.y)
                            TouchGestureClassifier.Gesture.LONG_PRESS -> onLongPress?.invoke()
                        }
                    }
                }
                true
            }
        }

        // Overlay windows stack in the order they are added; the layer and the capsule go first so the button stays above them.
        val layer = View(context).apply { visibility = View.GONE }
        windowManager.addView(layer, WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            // Edge-to-edge apps take taps under the gesture bar and in cutouts too.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                fitInsetsTypes = 0
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
        })
        val capsule = ProgressCapsuleView(context)
        val capsuleLayout = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START }
        windowManager.addView(capsule, capsuleLayout)
        capsuleView = capsule
        capsuleParams = capsuleLayout
        touchLayer = layer
        buttonParams = params
        buttonView = view
        windowManager.addView(view, params)
        return view
    }

    /** Offers [adjust] to accessibility services as an action of the button named [R.string.overlay_adjust_box], but only while [offered]. */
    private class AdjustBoxDelegate(private val adjust: () -> Unit, private val offered: () -> Boolean) : View.AccessibilityDelegate() {
        override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(host, info)
            if (offered()) info.addAction(AccessibilityNodeInfo.AccessibilityAction(ACTION_ID, host.resources.getString(R.string.overlay_adjust_box)))
        }

        override fun performAccessibilityAction(host: View, action: Int, args: Bundle?): Boolean {
            if (action != ACTION_ID) return super.performAccessibilityAction(host, action, args)
            if (!offered()) return false
            adjust()
            return true
        }

        private companion object {
            /** A custom action's id must be a resource id; this one is from the pool androidx keeps for them. */
            val ACTION_ID = androidx.core.R.id.accessibility_custom_action_0
        }
    }

    /**
     * Holds a tap on [button] back for the double-tap time, timed from its lift to the next press as Android's own
     * double-tap is, then clicks it unless a second press came first. It is dropped if [awaitsDoubleTap] no longer holds
     * by then, as when a page started meanwhile, which the late tap would otherwise stop.
     */
    private fun holdTap(button: View, awaitsDoubleTap: () -> Boolean) {
        val held = Runnable {
            heldTap = null
            if (awaitsDoubleTap()) button.performClick()
        }
        heldTap = held
        mainHandler.postDelayed(held, ViewConfiguration.getDoubleTapTimeout().toLong())
    }

    /** Swallows touches everywhere under the button, so they never reach the app below, and calls [onRelease] as each one ends. */
    @SuppressLint("ClickableViewAccessibility")
    fun blockTouchesBelow(onRelease: () -> Unit) {
        touchLayer?.apply {
            setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_UP) onRelease()
                true
            }
            visibility = View.VISIBLE
        }
    }

    fun unblockTouchesBelow() {
        touchLayer?.visibility = View.GONE
    }

    /**
     * Shows [message] as step [step] of the run in a capsule that grows out of the button to the side with room.
     * The capsule takes no touches: the button on its end stays the stop target.
     */
    fun showProgress(message: String, step: Int) {
        // The pipeline reports a stage once per bubble; only a new message needs a new layout.
        if (progress == message to step) return
        progress = message to step
        capsuleView?.show(message, step)
        placeCapsule()
    }

    fun hideProgress() {
        progress = null
        capsuleView?.hide()
    }

    /** Lays the shown capsule over the button where it is now; a hidden capsule waits for its next message. */
    private fun placeCapsule() {
        val capsule = capsuleView?.takeIf { it.visibility == View.VISIBLE } ?: return
        val layout = capsuleParams ?: return
        val button = buttonParams ?: return
        val placement = capsulePlacement(
            Point(button.x, button.y), button.width, overlayControlSize(context, windowManager), margin, capsule::sizeWithin
        )
        // Gravity.START counts x from the right edge in a right-to-left locale, which mirrors both windows.
        val mirrored = context.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
        capsule.buttonAtRight = placement.growsLeft != mirrored
        layout.x = placement.x
        layout.y = placement.y
        layout.width = placement.width
        layout.height = placement.height
        windowManager.updateViewLayout(capsule, layout)
    }

    /**
     * Puts the button back above every overlay window added since it was. Windows stack in the order they are added, and
     * a finished page is added after the button and takes touches, which would keep every gesture from the button (#609).
     */
    fun bringToFront() {
        val view = buttonView ?: return
        // Immediate, so the window is gone before it is added again; both land in one frame.
        windowManager.removeViewImmediate(view)
        windowManager.addView(view, buttonParams)
    }

    /**
     * Hides the button while [hidden], and lets taps through where it was, as while a bubble card is open: the reader can
     * leave the button anywhere, and there it would cover the card's controls (#726). Its window keeps its place in the stack.
     */
    fun setHidden(hidden: Boolean) {
        val view = buttonView ?: return
        val params = buttonParams ?: return
        view.visibility = if (hidden) View.INVISIBLE else View.VISIBLE
        val untouchable = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        params.flags = if (hidden) params.flags or untouchable else params.flags and untouchable.inv()
        windowManager.updateViewLayout(view, params)
    }

    fun keepInBounds() {
        val view = buttonView ?: return
        val params = buttonParams ?: return
        val available = overlayControlSize(context, windowManager)
        params.x = params.x.coerceIn(margin, (available.x - params.width - margin).coerceAtLeast(margin))
        params.y = params.y.coerceIn(margin, (available.y - params.height - margin).coerceAtLeast(margin))
        windowManager.updateViewLayout(view, params)
        placeCapsule()
    }

    fun remove() {
        heldTap?.let(mainHandler::removeCallbacks)
        heldTap = null
        buttonView?.let { windowManager.removeView(it) }
        touchLayer?.let { windowManager.removeView(it) }
        capsuleView?.let { windowManager.removeView(it) }
        buttonView = null
        buttonParams = null
        touchLayer = null
        capsuleView = null
        capsuleParams = null
        progress = null
    }
}
