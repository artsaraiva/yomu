package com.yomu.app.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Point
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import android.os.Build
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowInsets
import kotlin.math.hypot

/**
 * Draws the scrim and [box] cut clear of it, under [instruction], which sits where [instructionFrame] puts it and gets out
 * of the way while a finger drags. A subclass takes the touches that shape the box.
 */
// Touches here shape a box, an action with no click equivalent; a screen reader reads the instruction instead.
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
internal abstract class BoxLayerView(context: Context, private val instruction: RegionInstructionView) : ViewGroup(context) {
    protected val density = resources.displayMetrics.density
    private val dragSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val scrim = Paint().apply { color = SCRIM }
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2 * density
        color = Color.WHITE
    }
    private var edges = SystemEdges.NONE
    private var frame = InstructionFrame(0, 0, 0, 0)
    private val down = PointF()

    /** The box as it stands, in view pixels; empty while there is none. */
    protected abstract val box: RectF

    init {
        setWillNotDraw(false)
        addView(instruction)
    }

    /** Takes one touch of a gesture that shapes the box. */
    protected abstract fun onBoxTouch(event: MotionEvent)

    final override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> down.set(event.x, event.y)
            // The capsule would cover what the finger is dragging over; a tap's jitter leaves it be.
            MotionEvent.ACTION_MOVE -> if (hypot(event.x - down.x, event.y - down.y) > dragSlop) instruction.visibility = INVISIBLE
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> instruction.visibility = VISIBLE
        }
        onBoxTouch(event)
        return true
    }

    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        edges = insets.systemEdges()
        instruction.showsEdgeNote = edges.sidesGoBack
        requestLayout()
        return super.onApplyWindowInsets(insets)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(getDefaultSize(suggestedMinimumWidth, widthMeasureSpec), getDefaultSize(suggestedMinimumHeight, heightMeasureSpec))
        frame = instructionFrame(Point(measuredWidth, measuredHeight), edges.taken, (MARGIN_DP * density).toInt(), (MAX_WIDTH_DP * density).toInt(), instruction::sizeWithin)
        instruction.measure(MeasureSpec.makeMeasureSpec(frame.width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(frame.height, MeasureSpec.EXACTLY))
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        instruction.layout(frame.x, frame.y, frame.x + frame.width, frame.y + frame.height)
    }

    override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
        claimEdges(width, height)
    }

    /** Keeps [edgeClaims] from gesture navigation, where a drag that starts on a side edge would go Back to the app under the layer. */
    protected fun claimEdges(width: Int = this.width, height: Int = this.height) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) systemGestureExclusionRects = edgeClaims(width, height)
    }

    /**
     * The parts of a [width] × [height] layer to keep from gesture navigation. Android keeps at most 200 dp of each edge for
     * a window, so only the middle is claimed; the instruction covers the rest.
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
    }

    /** Draws anything that marks the box beyond its outline. */
    protected open fun drawOverBox(canvas: Canvas) = Unit

    private companion object {
        const val SCRIM = 0x99000000.toInt()
        const val MARGIN_DP = 16
        const val MAX_WIDTH_DP = 360
    }
}

/** The most of each side edge Android keeps from gesture navigation for one window. */
internal const val EDGE_BAND_DP = 200
