package com.yomu.app.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import com.yomu.app.ui.theme.overlayShadow
import com.yomu.app.ui.theme.paperColors
import kotlin.math.roundToInt

/**
 * Shows where a box is kept (#582) and lets the reader let it go (#627): a frame just outside the box, raised paper
 * between two lines of the ink-muted outline every overlay control wears, and beside it a paper "×" that calls
 * [onRemove]. The capture records every overlay, so both sit outside the box, where neither detection nor OCR reads.
 * The frame's window takes no touches and stays translucent enough that Android 12+ passes each tap and swipe on the
 * page through it to the manga app; the "×" has a small window of its own, the one part that keeps a touch.
 *
 * Windows stack in the order they are added. Nothing lifts the "×" again, so a page drawn later lies above it and takes
 * every tap on it, the "×" included, as a tap beside the page's bubbles; once the page is gone, the "×" takes the next.
 */
class KeptBoxMarker(
    private val context: Context,
    private val windowManager: WindowManager,
    /** The status bar's height in pixels, which the "×" keeps off before Android 11, where only the service reads it. */
    private val statusBarHeight: () -> Int,
    /** Puts back above the marker's windows, once they are added, the ones that must stay on top: the floating button (#609). */
    private val keepOnTop: () -> Unit,
    private val onRemove: () -> Unit
) {
    private val density = context.resources.displayMetrics.density
    private var frame: View? = null
    private var handle: View? = null
    private var drawn: List<OverlayBounds> = emptyList()
    private var hidden = false

    /**
     * False while the "×" must stay off the screen though the frame shows, as while the reading panel is open: the layer
     * that takes every tap beside the panel lies below the "×", which would let the box go behind the panel. It holds for
     * every box marked until it is set again.
     */
    var offersRemove = true
        set(value) {
            field = value
            showWhatIsDue()
        }

    /** Marks [box], in screen pixels, in place of any box marked before, and shows it even if the one before was hidden. */
    fun show(box: OverlayBounds) {
        remove()
        hidden = false
        val radius = HANDLE_RADIUS_DP * density
        val square = removeHandleSquare(box, safeArea(), halfTarget = TARGET_DP / 2 * density)
        val params = handleParams(square)
        val frameView = KeptBoxFrameView(context, box)
        val handleView = KeptBoxRemoveHandle(context, radius, onRemove)
        frame = frameView
        handle = handleView
        showWhatIsDue()
        windowManager.addView(frameView, frameParams())
        windowManager.addView(handleView, params)
        drawn = frameBounds(box) + discBounds(params)
        keepOnTop()
    }

    /** Takes the frame and the "×" off the screen, keeping their place, until [reveal]; nothing while no box is marked. */
    fun hide() {
        hidden = true
        showWhatIsDue()
    }

    /** Brings back what [hide] took off the screen. */
    fun reveal() {
        hidden = false
        showWhatIsDue()
    }

    private fun showWhatIsDue() {
        frame?.visibility = if (hidden) View.GONE else View.VISIBLE
        handle?.visibility = if (hidden || !offersRemove) View.GONE else View.VISIBLE
    }

    /** Repaints the frame and the "×" in the day or night paper now chosen. */
    fun updateAppearance() {
        frame?.invalidate()
        handle?.invalidate()
    }

    fun remove() {
        frame?.let { windowManager.removeView(it) }
        handle?.let { windowManager.removeView(it) }
        frame = null
        handle = null
        drawn = emptyList()
    }

    /**
     * Where the frame and the "×" are drawn, in screen pixels, or nothing while no box is marked. Every capture holds
     * them, so a fingerprint leaves these places out; nothing else does, since they lie outside the box that is read.
     */
    fun drawnBounds(): List<OverlayBounds> = drawn

    /** The frame's four sides round [box], each reaching a pixel past the frame's edges, where anti-aliasing does. */
    private fun frameBounds(box: OverlayBounds): List<OverlayBounds> {
        val outer = box.outset(FRAME_DP * density + 1)
        val inner = box.outset(GAP_DP * density - 1)
        return listOf(
            OverlayBounds(outer.left, outer.top, outer.right, inner.top),
            OverlayBounds(outer.left, inner.bottom, outer.right, outer.bottom),
            OverlayBounds(outer.left, inner.top, inner.left, inner.bottom),
            OverlayBounds(inner.right, inner.top, outer.right, inner.bottom)
        )
    }

    /** The "×"'s disc and its shadow, centred in the window [params] lays out, reaching a pixel past their edge. */
    private fun discBounds(params: WindowManager.LayoutParams): OverlayBounds {
        val reach = HANDLE_RADIUS_DP * density + 1
        val shadow = context.overlayShadow()
        val centreX = params.x + params.width / 2f
        val centreY = params.y + params.height / 2f
        return OverlayBounds(centreX - reach, centreY - reach, centreX + reach + shadow.x, centreY + reach + shadow.y)
    }

    /** The part of the screen, in screen pixels, that the system bars and a cutout leave, shown or hidden. */
    private fun safeArea(): OverlayBounds {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val metrics = windowManager.currentWindowMetrics
            val bars = metrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            val screen = metrics.bounds
            return OverlayBounds(
                (screen.left + bars.left).toFloat(), (screen.top + bars.top).toFloat(),
                (screen.right - bars.right).toFloat(), (screen.bottom - bars.bottom).toFloat()
            )
        }
        // Before Android 11 an overlay window stops short of a visible navigation bar, but not of the status bar.
        val metrics = context.resources.displayMetrics
        return OverlayBounds(0f, statusBarHeight().toFloat(), metrics.widthPixels.toFloat(), metrics.heightPixels.toFloat())
    }

    private fun frameParams() = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT
    ).apply {
        // Android 12+ drops a touch passing through overlays more than 0.8 opaque together.
        alpha = WINDOW_ALPHA
        inScreenPixels()
    }

    /** The "×"'s window over [square], in screen pixels: it takes touches, but no focus, so the back key still reaches the app. */
    private fun handleParams(square: OverlayBounds) = WindowManager.LayoutParams(
        square.width().roundToInt(),
        square.height().roundToInt(),
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        x = square.left.roundToInt()
        y = square.top.roundToInt()
        inScreenPixels()
    }

    /** Laid out over the bars and cutouts, as the box layer is, so a view pixel is a screen pixel. */
    private fun WindowManager.LayoutParams.inScreenPixels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            fitInsetsTypes = 0
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
    }

    internal companion object {
        /**
         * Opaque enough that the ink-muted line or the paper stands out 3:1 on a white or a black page in both themes
         * (0.6 left the line at 2.6:1 on white by day), with room under the 0.8 past which touches stop passing.
         */
        const val WINDOW_ALPHA = 0.75f
        const val GAP_DP = 3f
        const val LINE_DP = 2f
        const val PAPER_DP = 4f
        /** From the box to the frame's outer edge: the gap, a line, the paper and a line. */
        const val FRAME_DP = GAP_DP + LINE_DP + PAPER_DP + LINE_DP
        const val HANDLE_RADIUS_DP = 14f
        /**
         * The "×"'s square of touch, 48 dp a side whatever the size of the disc. It never reaches into the box, so the
         * disc, centred 10 dp in from the square's edges, stays clear of the box by more than the gap.
         */
        const val TARGET_DP = 48f
    }
}

private fun OverlayBounds.outset(by: Float) = OverlayBounds(left - by, top - by, right + by, bottom + by)

/** Draws the frame round [box]: raised paper between two ink-muted lines, so one of them shows on white paper and black alike. */
@SuppressLint("ViewConstructor")
private class KeptBoxFrameView(context: Context, box: OverlayBounds) : View(context) {
    private val density = resources.displayMetrics.density
    private val line = stroke(KeptBoxMarker.LINE_DP)
    private val paper = stroke(KeptBoxMarker.PAPER_DP)
    private val innerLine = box.strokedAt(KeptBoxMarker.GAP_DP + KeptBoxMarker.LINE_DP / 2)
    private val paperBand = box.strokedAt(KeptBoxMarker.GAP_DP + KeptBoxMarker.LINE_DP + KeptBoxMarker.PAPER_DP / 2)
    private val outerLine = box.strokedAt(KeptBoxMarker.FRAME_DP - KeptBoxMarker.LINE_DP / 2)

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onDraw(canvas: Canvas) {
        val colors = context.paperColors()
        paper.color = colors.paperRaised
        line.color = colors.inkMuted
        canvas.drawRect(paperBand, paper)
        canvas.drawRect(innerLine, line)
        canvas.drawRect(outerLine, line)
    }

    /** The rectangle a stroke runs along [dp] outside the box. */
    private fun OverlayBounds.strokedAt(dp: Float): RectF = outset(dp * density).let { RectF(it.left, it.top, it.right, it.bottom) }

    private fun stroke(widthDp: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = widthDp * density
        strokeJoin = Paint.Join.MITER
    }
}
