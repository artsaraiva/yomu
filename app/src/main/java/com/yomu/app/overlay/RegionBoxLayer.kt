package com.yomu.app.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager

/**
 * The full-screen window a region is drawn on (#575): a dim scrim with a hint along the top, and the box being dragged
 * cut clear of it with a light outline, so the page under it reads. Added after every other overlay, it sits above the
 * floating button and takes every touch, a drag that starts on the button included. It takes no focus, so the back key
 * still reaches the app. With gesture navigation it keeps the middle of each side edge from the Back gesture (#581).
 */
class RegionBoxLayer(private val context: Context, private val windowManager: WindowManager) {
    private var view: View? = null

    /** True from [show] until [remove]. */
    val isShowing: Boolean get() = view != null

    /**
     * Shows the layer for one gesture, which reports to [onDrawn] where the finger went down and where it lifted, in
     * screen pixels, or to [onCancelled] when the system cancels it. A layer already shown goes first, so only this
     * gesture's callbacks hear it. The layer stays until [remove].
     */
    fun show(onDrawn: (start: PointF, end: PointF) -> Unit, onCancelled: () -> Unit) {
        remove()
        val box = RegionBoxView(context, onDrawn, onCancelled)
        windowManager.addView(box, layoutParams())
        view = box
    }

    fun remove() {
        view?.let { windowManager.removeView(it) }
        view = null
    }

    private fun layoutParams() = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT
    ).apply {
        // Over the bars and cutouts too, so a box can reach any bubble the capture holds.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            fitInsetsTypes = 0
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
    }
}

/** Draws the scrim, the hint and the box being dragged, and reports the one drag it takes. */
// Touches here draw a box, an action with no click equivalent; a screen reader hears the hint instead.
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
private class RegionBoxView(
    context: Context,
    private val onDrawn: (start: PointF, end: PointF) -> Unit,
    private val onCancelled: () -> Unit
) : View(context) {
    private val density = resources.displayMetrics.density
    private val scrim = Paint().apply { color = SCRIM }
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2 * density
        color = Color.WHITE
    }
    private val hintPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 16f, resources.displayMetrics)
    }
    private var hint: StaticLayout? = null
    private var downOnScreen: PointF? = null
    private val down = PointF()
    private val box = RectF()

    init {
        contentDescription = HINT
    }

    override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
        val margin = (MARGIN_DP * density).toInt()
        hint = StaticLayout.Builder.obtain(HINT, 0, HINT.length, hintPaint, (width - 2 * margin).coerceAtLeast(1))
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // A drag that starts on a side edge would go Back to the app under the layer. Android keeps at most 200 dp
            // of each edge for a window, so only the middle is claimed; the hint covers the rest.
            val band = (EDGE_BAND_DP * density).toInt()
            val top = (height - band) / 2
            systemGestureExclusionRects = listOf(Rect(0, top, width, top + band))
        }
    }

    override fun onDraw(canvas: Canvas) {
        canvas.save()
        canvas.clipOutRect(box)
        canvas.drawPaint(scrim)
        canvas.restore()
        if (!box.isEmpty) canvas.drawRect(box, outline)
        val layout = hint ?: return
        canvas.save()
        canvas.translate(MARGIN_DP * density, topInset() + MARGIN_DP * density)
        layout.draw(canvas)
        canvas.restore()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downOnScreen = PointF(event.rawX, event.rawY)
                down.set(event.x, event.y)
                box.setEmpty()
            }
            MotionEvent.ACTION_MOVE -> {
                box.set(down.x, down.y, event.x, event.y)
                box.sort()
                invalidate()
            }
            MotionEvent.ACTION_UP -> downOnScreen?.let { onDrawn(it, PointF(event.rawX, event.rawY)) }
            MotionEvent.ACTION_CANCEL -> onCancelled()
        }
        return true
    }

    /** The status bar and any cutout at the top, so the hint sits below them. */
    private fun topInset(): Int {
        val insets = rootWindowInsets ?: return 0
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            insets.getInsets(WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout()).top
        } else {
            @Suppress("DEPRECATION")
            insets.systemWindowInsetTop
        }
    }

    private companion object {
        const val HINT = "Drag a box over the text · Start away from the edge · Tap to cancel"
        const val SCRIM = 0x99000000.toInt()
        const val MARGIN_DP = 24
        const val EDGE_BAND_DP = 200
    }
}
