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
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import kotlin.math.roundToInt

/**
 * The full-screen window a region is drawn on (#575), or a kept box edited on (#605): a dim scrim with a hint along the
 * top, and the box cut clear of it with a light outline, so the page under it reads. Added after every other overlay, it
 * sits above the floating button and takes every touch, a drag that starts on the button included. It takes no focus,
 * so the back key still reaches the app. With gesture navigation it keeps the middle of each side edge from the Back
 * gesture (#581).
 */
class RegionBoxLayer(private val context: Context, private val windowManager: WindowManager) {
    private var view: View? = null

    /** True from [show] or [edit] until [remove]. */
    val isShowing: Boolean get() = view != null

    /**
     * Shows the layer for one gesture, which reports to [onDrawn] where the finger went down and where it lifted, in
     * screen pixels, or to [onCancelled] when the system cancels it. A layer already shown goes first, so only this
     * gesture's callbacks hear it. The layer stays until [remove].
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

/** Draws the scrim, [hintText] and [box] cut clear of the scrim; a subclass takes the touches that shape the box. */
@SuppressLint("ViewConstructor")
private abstract class BoxLayerView(context: Context, private val hintText: String) : View(context) {
    protected val density = resources.displayMetrics.density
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

    /** The box as it stands, in view pixels; empty while there is none. */
    protected abstract val box: RectF

    init {
        contentDescription = hintText
    }

    override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
        val margin = (MARGIN_DP * density).toInt()
        hint = StaticLayout.Builder.obtain(hintText, 0, hintText.length, hintPaint, (width - 2 * margin).coerceAtLeast(1))
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .build()
        claimEdges(width, height)
    }

    /** Keeps [edgeClaims] from gesture navigation, where a drag that starts on a side edge would go Back to the app under the layer. */
    protected fun claimEdges(width: Int = this.width, height: Int = this.height) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) systemGestureExclusionRects = edgeClaims(width, height)
    }

    /**
     * The parts of a [width] × [height] layer to keep from gesture navigation. Android keeps at most 200 dp of each edge for
     * a window, so only the middle is claimed; the hint covers the rest.
     */
    protected open fun edgeClaims(width: Int, height: Int): List<Rect> = listOf(middleBand(width, height, EDGE_BAND_DP))

    /** A band [bandDp] tall across the middle of a [width] × [height] layer. */
    protected fun middleBand(width: Int, height: Int, bandDp: Int): Rect {
        val band = (bandDp * density).toInt()
        val top = (height - band) / 2
        return Rect(0, top, width, top + band)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.save()
        canvas.clipOutRect(box)
        canvas.drawPaint(scrim)
        canvas.restore()
        if (!box.isEmpty) {
            canvas.drawRect(box, outline)
            drawOverBox(canvas)
        }
        val layout = hint ?: return
        canvas.save()
        canvas.translate(MARGIN_DP * density, topInset() + MARGIN_DP * density)
        layout.draw(canvas)
        canvas.restore()
    }

    /** Draws anything that marks the box beyond its outline. */
    protected open fun drawOverBox(canvas: Canvas) = Unit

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
        const val SCRIM = 0x99000000.toInt()
        const val MARGIN_DP = 24
    }
}

/** The most of each side edge Android keeps from gesture navigation for one window. */
private const val EDGE_BAND_DP = 200

/** Reports the one drag it takes, the box drawn as it goes. */
// Touches here draw a box, an action with no click equivalent; a screen reader hears the hint instead.
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
private class DrawBoxView(
    context: Context,
    private val onDrawn: (start: PointF, end: PointF) -> Unit,
    private val onCancelled: () -> Unit
) : BoxLayerView(context, HINT) {
    private var downOnScreen: PointF? = null
    private val down = PointF()
    override val box = RectF()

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

    private companion object {
        const val HINT = "Drag a box over the text · Start away from the edge · Tap to cancel"
    }
}

/**
 * Moves and resizes [start], in screen pixels, as the reader's touches go, with a handle on each corner, until a tap
 * outside it. Before Android 11 the layer can sit below the status bar or beside a cutout, so the edit works in screen
 * pixels and the box is drawn where the layer sits.
 */
// Touches here move and resize a box, actions with no click equivalent; a screen reader hears the hint instead.
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
private class EditBoxView(
    context: Context,
    private val start: RectF,
    private val onEdited: (RectF) -> Unit,
    private val onCancelled: () -> Unit
) : BoxLayerView(context, HINT) {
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

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val editing = edit ?: return true
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> editing.down(event.rawX, event.rawY)
            MotionEvent.ACTION_MOVE -> editing.move(event.rawX, event.rawY)
            MotionEvent.ACTION_UP -> if (editing.up(event.rawX, event.rawY)) onEdited(editing.box)
            MotionEvent.ACTION_CANCEL -> onCancelled()
        }
        showBox(editing)
        claimEdges()
        invalidate()
        return true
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
        const val HINT = "Drag the box to move it · Drag a corner to resize it · Tap outside to finish"
        /** Half a 48 dp touch target, so each handle can be grabbed from a finger's width away. */
        const val HANDLE_REACH_DP = 24f
        const val HANDLE_RADIUS_DP = 7f
        const val HANDLE_EDGE = 0x80000000.toInt()
    }
}
