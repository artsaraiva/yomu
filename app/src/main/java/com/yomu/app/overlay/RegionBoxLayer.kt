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
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import kotlin.math.roundToInt

/**
 * The full-screen window a region is drawn on (#575), or a kept box edited on (#605): a dim scrim with what to do on a
 * paper capsule at the top (#618), and the box cut clear of the scrim with a light outline, so the page under it reads.
 * Added after every other overlay, it sits above the floating button and takes every touch, a drag that starts on the
 * button included. It takes no focus, so the back key still reaches the app. With gesture navigation it keeps the middle
 * of each side edge from the Back gesture (#581).
 */
class RegionBoxLayer(private val context: Context, private val windowManager: WindowManager) {
    private var view: View? = null

    /** True from [show] or [edit] until [remove]. */
    val isShowing: Boolean get() = view != null

    /**
     * Shows the layer for one gesture, which reports to [onDrawn] where the finger went down and where it lifted, in
     * screen pixels, or to [onCancelled] when the reader taps Cancel or the system cancels it. A layer already shown goes
     * first, so only this gesture's callbacks hear it. The layer stays until [remove].
     */
    fun show(onDrawn: (start: PointF, end: PointF) -> Unit, onCancelled: () -> Unit) {
        add(DrawBoxView(context, onDrawn, onCancelled))
    }

    /**
     * Shows the layer with [box], in screen pixels, to move and resize as [BoxEdit] does. A tap outside the box reports
     * where the reader left it to [onEdited]; a gesture the system cancels reports to [onCancelled]. A layer already shown
     * goes first. The layer stays until [remove].
     */
    fun edit(box: RectF, onEdited: (RectF) -> Unit, onCancelled: () -> Unit) {
        add(EditBoxView(context, box, onEdited, onCancelled))
    }

    fun remove() {
        view?.let { windowManager.removeView(it) }
        view = null
    }

    private fun add(boxView: View) {
        remove()
        windowManager.addView(boxView, layoutParams())
        view = boxView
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

/** Reports the one drag it takes, the box drawn as it goes. */
@SuppressLint("ViewConstructor")
private class DrawBoxView(
    context: Context,
    private val onDrawn: (start: PointF, end: PointF) -> Unit,
    private val onCancelled: () -> Unit
) : BoxLayerView(context, RegionInstructionView(context, listOf(DRAG_A_BOX), EDGE_NOTE, onCancelled)) {
    private var downOnScreen: PointF? = null
    private val down = PointF()
    override val box = RectF()

    override fun onBoxTouch(event: MotionEvent) {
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
    }

    private companion object {
        const val DRAG_A_BOX = "Drag a box over the text"
        /** Shown with gesture navigation only, where a drag from a side edge outside the claimed middle goes Back (#581). */
        const val EDGE_NOTE = "Start away from the screen edge"
    }
}

/**
 * Moves and resizes [start], in screen pixels, as the reader's touches go, with a handle on each corner, until a tap
 * outside it. Before Android 11 the layer can sit below the status bar or beside a cutout, so the edit works in screen
 * pixels and the box is drawn where the layer sits.
 */
@SuppressLint("ViewConstructor")
private class EditBoxView(
    context: Context,
    private val start: RectF,
    private val onEdited: (RectF) -> Unit,
    private val onCancelled: () -> Unit
) : BoxLayerView(context, RegionInstructionView(context, INSTRUCTION)) {
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val handleFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val handleEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2 * density
        color = HANDLE_EDGE
    }
    private var edit: BoxEdit? = null
    private val onScreen = IntArray(2)
    override val box = RectF(start)

    override fun drawOverBox(canvas: Canvas) {
        drawHandle(canvas, box.left, box.top)
        drawHandle(canvas, box.right, box.top)
        drawHandle(canvas, box.left, box.bottom)
        drawHandle(canvas, box.right, box.bottom)
    }

    /** A white dot with a dark edge, so it shows on white paper and black alike. */
    private fun drawHandle(canvas: Canvas, x: Float, y: Float) {
        canvas.drawCircle(x, y, HANDLE_RADIUS_DP * density, handleFill)
        canvas.drawCircle(x, y, HANDLE_RADIUS_DP * density, handleEdge)
    }

    override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
        getLocationOnScreen(onScreen)
        val (left, top) = onScreen[0].toFloat() to onScreen[1].toFloat()
        val editing = BoxEdit(
            edit?.box ?: start,
            screen = RectF(left, top, left + width, top + height),
            minSide = RegionBox.MIN_SIDE_DP * density,
            reach = HANDLE_REACH_DP * density,
            slop = touchSlop
        )
        edit = editing
        showBox(editing)
        super.onSizeChanged(width, height, oldWidth, oldHeight)
    }

    override fun onBoxTouch(event: MotionEvent) {
        val editing = edit ?: return
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> editing.down(event.rawX, event.rawY)
            MotionEvent.ACTION_MOVE -> editing.move(event.rawX, event.rawY)
            MotionEvent.ACTION_UP -> if (editing.up(event.rawX, event.rawY)) onEdited(editing.box)
            MotionEvent.ACTION_CANCEL -> onCancelled()
        }
        showBox(editing)
        claimEdges()
        invalidate()
    }

    /** Draws the box [editing] has left, moved from screen pixels to the layer's own. */
    private fun showBox(editing: BoxEdit) {
        box.set(editing.box)
        box.offset(-onScreen[0].toFloat(), -onScreen[1].toFloat())
    }

    /**
     * Each handle's square, two to a side edge at most, and the middle band left over, so a handle against a side edge
     * resizes the box rather than going Back (#581).
     */
    override fun edgeClaims(width: Int, height: Int): List<Rect> {
        val reach = (HANDLE_REACH_DP * density).roundToInt()
        val layer = Rect(0, 0, width, height)
        val handles = listOf(box.left to box.top, box.right to box.top, box.left to box.bottom, box.right to box.bottom)
            .mapNotNull { (x, y) ->
                val (cx, cy) = x.roundToInt() to y.roundToInt()
                Rect(cx - reach, cy - reach, cx + reach, cy + reach).takeIf { it.intersect(layer) }
            }
        return handles + middleBand(width, height, EDGE_BAND_DP - 4 * HANDLE_REACH_DP.toInt())
    }

    private companion object {
        val INSTRUCTION = listOf("Drag the box to move it", "Drag a corner to resize it", "Tap outside to finish")
        /** Half a 48 dp touch target, so each handle can be grabbed from a finger's width away. */
        const val HANDLE_REACH_DP = 24f
        const val HANDLE_RADIUS_DP = 7f
        const val HANDLE_EDGE = 0x80000000.toInt()
    }
}
