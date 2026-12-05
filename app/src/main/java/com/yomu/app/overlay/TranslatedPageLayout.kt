package com.yomu.app.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import kotlin.math.abs
import kotlin.math.hypot

internal open class TranslatedPageLayout(context: Context) : FrameLayout(context) {
    private val back = CloseOnBack { onGesture(TranslatedPageGestures.Outcome.CloseCard) }

    /** The open bubble card, which system Back closes (#626). */
    var card: View? = null
        set(value) {
            field = value
            if (value != null) back.take(this) else back.release()
        }

    /** While the card's fields are being typed in, a drag that starts on it edits text and dismisses nothing (#553). */
    var typing = false

    /** What the page's window takes from the reading app: Back while a card is open, and the keyboard too while it is typed in. */
    val input: WindowInput
        get() = when {
            card == null -> WindowInput.None
            typing -> WindowInput.Keyboard
            else -> WindowInput.Back
        }

    var drawnBounds: List<OverlayBounds> = emptyList()
    var onGesture: (TranslatedPageGestures.Outcome) -> Unit = {}

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val gestures = TranslatedPageGestures(touchSlop)
    private var outcome: TranslatedPageGestures.Outcome = TranslatedPageGestures.Outcome.None
    private var downX = 0f
    private var downY = 0f
    private var editingCard = false
    private var canScrollCard = false
    private var scrollingCard = false
    private var directionChosen = false

    init {
        // The page holds focus while a card is open, and once a key moves focus the default highlight would grey out all of it.
        defaultFocusHighlightEnabled = false
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        val openCard = card?.let {
            OverlayBounds(it.left.toFloat(), it.top.toFloat(), it.right.toFloat(), it.bottom.toFloat())
        }
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            downX = event.x
            downY = event.y
            editingCard = typing && openCard?.contains(downX, downY) == true
            canScrollCard = openCard?.contains(downX, downY) == true &&
                card?.let { it.canScrollVertically(-1) || it.canScrollVertically(1) } == true
            scrollingCard = false
            directionChosen = false
        }
        val dx = event.x - downX
        val dy = event.y - downY
        if (event.actionMasked == MotionEvent.ACTION_MOVE && !directionChosen && hypot(dx, dy) > touchSlop) {
            scrollingCard = canScrollCard && abs(dy) > abs(dx)
            directionChosen = true
        }
        outcome = if (scrollingCard || editingCard) TranslatedPageGestures.Outcome.None else
            gestures.onTouch(event.actionMasked, event.x, event.y, drawnBounds, openCard)
        if (outcome == TranslatedPageGestures.Outcome.DismissPage) requestDisallowInterceptTouchEvent(false)
        // Dispatch cancellation to a pressed child before the callback removes the window.
        val handled = super.dispatchTouchEvent(event)
        if (outcome != TranslatedPageGestures.Outcome.None) onGesture(outcome)
        return handled
    }

    /** Back closes an open card. Keys reach the page only while its window takes [input] beyond None. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean = back.onKey(event) || super.dispatchKeyEvent(event)

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean =
        outcome == TranslatedPageGestures.Outcome.DismissPage

    // The outcome callback invokes performClick after child dispatch for page dismissal.
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean = true
}
