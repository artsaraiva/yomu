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
    private val density = context.resources.displayMetrics.density
    private var view: View? = null
    private var corners: List<Corner> = emptyList()

    /** Marks [box], in screen pixels, in place of any box marked before. */
    fun show(box: OverlayBounds) {
        remove()
        // The dark edge's inner side stays GAP_DP clear of the box.
        val outset = (GAP_DP + EDGE_DP / 2) * density
        val arm = ARM_DP * density
        corners = listOf(
            Corner(box.left - outset, box.top - outset, arm, arm),
            Corner(box.right + outset, box.top - outset, -arm, arm),
            Corner(box.left - outset, box.bottom + outset, arm, -arm),
            Corner(box.right + outset, box.bottom + outset, -arm, -arm)
        )
        val cornersView = KeptBoxCornersView(context, corners)
        windowManager.addView(cornersView, layoutParams())
        view = cornersView
    }

    /** Takes the corners off the screen, keeping their place, until [reveal]; nothing while no box is marked. */
    fun hide() {
        view?.visibility = View.GONE
    }

    /** Brings back the corners [hide] took off the screen. */
    fun reveal() {
        view?.visibility = View.VISIBLE
    }

    fun remove() {
        view?.let { windowManager.removeView(it) }
        view = null
        corners = emptyList()
    }

    /**
     * Where the corners are drawn, in screen pixels, or nothing while no box is marked. Every capture holds them, so a
     * fingerprint leaves these places out; nothing else does, since they lie outside the box that is read.
     */
    fun drawnBounds(): List<OverlayBounds> {
        // The dark edge reaches half its width past the path, its mitred bend as far, and anti-aliasing a pixel more.
        val reach = EDGE_DP / 2 * density + 1
        return corners.map { corner ->
            OverlayBounds(
                minOf(corner.x, corner.x + corner.dx) - reach,
                minOf(corner.y, corner.y + corner.dy) - reach,
                maxOf(corner.x, corner.x + corner.dx) + reach,
                maxOf(corner.y, corner.y + corner.dy) + reach
            )
        }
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

    internal companion object {
        const val WINDOW_ALPHA = 0.6f
        const val GAP_DP = 3f
        const val EDGE_DP = 4f
        const val LINE_DP = 2f
        const val ARM_DP = 16f
    }
}

/** An L whose bend is at ([x], [y]), one arm running [dx] across and the other [dy] down, in screen pixels. */
private class Corner(val x: Float, val y: Float, val dx: Float, val dy: Float)

/** Draws each of [corners], a light line over a dark edge so it shows on white paper and black alike. */
@SuppressLint("ViewConstructor")
private class KeptBoxCornersView(context: Context, corners: List<Corner>) : View(context) {
    private val density = resources.displayMetrics.density
    private val edge = stroke(KeptBoxMarker.EDGE_DP, EDGE_COLOR)
    private val line = stroke(KeptBoxMarker.LINE_DP, Color.WHITE)
    private val path = Path().apply {
        corners.forEach { corner ->
            moveTo(corner.x + corner.dx, corner.y)
            lineTo(corner.x, corner.y)
            lineTo(corner.x, corner.y + corner.dy)
        }
    }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawPath(path, edge)
        canvas.drawPath(path, line)
    }

    private fun stroke(widthDp: Float, color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = widthDp * density
        strokeCap = Paint.Cap.BUTT
        strokeJoin = Paint.Join.MITER
        this.color = color
    }

    private companion object {
        const val EDGE_COLOR = 0x80000000.toInt()
    }
}
