package com.yomu.app.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.os.Build
import android.view.View
import android.view.WindowManager

/**
 * The faint sign that a box is kept (#582): four thin corners just outside it, so the reader sees which part of each
 * page Yomu reads. The capture records every overlay, so the corners sit outside the box, where neither detection nor
 * OCR reads. The window takes no touches and stays translucent enough that Android 12+ passes each tap and swipe on
 * the page through it to the manga app.
 */
class KeptBoxMarker(private val context: Context, private val windowManager: WindowManager) {
    private var view: View? = null

    /** True from [show] until [remove]. */
    val isShowing: Boolean get() = view != null

    /** Marks [box], in screen pixels, in place of any box marked before. */
    fun show(box: OverlayBounds) {
        remove()
        val corners = KeptBoxCornersView(context, box)
        windowManager.addView(corners, layoutParams())
        view = corners
    }

    fun remove() {
        view?.let { windowManager.removeView(it) }
        view = null
    }

    private fun layoutParams() = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT
    ).apply {
        // Android 12+ drops a touch passing through overlays more than 0.8 opaque together; the faintness is the point anyway.
        alpha = WINDOW_ALPHA
        // Laid out over the bars and cutouts, as the box layer is, so a view pixel is a screen pixel.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            fitInsetsTypes = 0
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
    }

    private companion object {
        const val WINDOW_ALPHA = 0.6f
    }
}

/** Draws an L at each corner of [box], a light line over a dark edge so it shows on white paper and black alike. */
@SuppressLint("ViewConstructor")
private class KeptBoxCornersView(context: Context, box: OverlayBounds) : View(context) {
    private val density = resources.displayMetrics.density
    private val edge = stroke(EDGE_DP, EDGE_COLOR)
    private val line = stroke(LINE_DP, Color.WHITE)
    private val corners = Path().apply {
        // The dark edge's inner side stays GAP_DP clear of the box.
        val out = (GAP_DP + EDGE_DP / 2) * density
        val arm = ARM_DP * density
        corner(box.left - out, box.top - out, arm, arm)
        corner(box.right + out, box.top - out, -arm, arm)
        corner(box.left - out, box.bottom + out, arm, -arm)
        corner(box.right + out, box.bottom + out, -arm, -arm)
    }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawPath(corners, edge)
        canvas.drawPath(corners, line)
    }

    /** An L whose bend is at ([x], [y]), one arm running [dx] across and the other [dy] down. */
    private fun Path.corner(x: Float, y: Float, dx: Float, dy: Float) {
        moveTo(x + dx, y)
        lineTo(x, y)
        lineTo(x, y + dy)
    }

    private fun stroke(widthDp: Float, color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = widthDp * density
        strokeCap = Paint.Cap.BUTT
        strokeJoin = Paint.Join.MITER
        this.color = color
    }

    private companion object {
        const val GAP_DP = 3f
        const val EDGE_DP = 4f
        const val LINE_DP = 2f
        const val ARM_DP = 16f
        const val EDGE_COLOR = 0x80000000.toInt()
    }
}
