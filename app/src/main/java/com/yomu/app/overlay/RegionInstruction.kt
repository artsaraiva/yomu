package com.yomu.app.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Point
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.StringRes
import com.yomu.app.R
import com.yomu.app.ui.theme.overlayControlPaper
import com.yomu.app.ui.theme.overlayShadow
import com.yomu.app.ui.theme.paperButtonBackground
import com.yomu.app.ui.theme.paperColors

/**
 * What the box layer tells the reader (#618): an overlay control's raised paper with the ink outline, so it reads on
 * any page under the scrim. [lines], string resources, run top to bottom, one thing to do on each; [edgeNote] follows them only while
 * [showsEdgeNote]. With [onCancel] the capsule ends in a Cancel button, the one part of it that keeps a touch: a drag
 * may start on the rest.
 */
@SuppressLint("ViewConstructor")
internal class RegionInstructionView(
    context: Context,
    lines: List<Int>,
    @StringRes edgeNote: Int? = null,
    onCancel: (() -> Unit)? = null
) : LinearLayout(context) {
    private val density = resources.displayMetrics.density
    private val inkLines = lines.map { line(it, 16f) }
    private val edgeLine = edgeNote?.let { line(it, 14f).apply { visibility = GONE } }
    private val cancel = onCancel?.let { action ->
        Button(context).apply {
            styleAsPanelControl(context.getString(R.string.overlay_cancel), action)
            contentDescription = context.getString(R.string.overlay_region_cancel_description)
        }
    }

    /** True while a drag from a side edge would go Back, which is when the reader needs [edgeNote]. */
    var showsEdgeNote = false
        set(value) {
            field = value
            edgeLine?.visibility = if (value) VISIBLE else GONE
        }

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        val text = LinearLayout(context).apply {
            orientation = VERTICAL
            (inkLines + listOfNotNull(edgeLine)).forEach(::addView)
        }
        addView(text, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        cancel?.let { addView(it, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginStart = dp(12) }) }
        applyColors()
    }

    /** The size the capsule takes when it may be at most [maxWidth] wide; its lines wrap before it grows wider. */
    fun sizeWithin(maxWidth: Int): Point {
        measure(MeasureSpec.makeMeasureSpec(maxWidth, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        return Point(measuredWidth, measuredHeight)
    }

    /** A day or night switch repaints the capsule. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyColors()
    }

    private fun applyColors() {
        val colors = context.paperColors()
        inkLines.forEach { it.setTextColor(colors.ink) }
        edgeLine?.setTextColor(colors.inkMuted)
        cancel?.setTextColor(colors.ink)
        cancel?.background = context.paperButtonBackground(colors)
        background = context.overlayControlPaper(colors)
        // A button brings its own 12 dp to the capsule's end; the shadow lies beside the end and bottom padding.
        val shadow = context.overlayShadow()
        setPadding(dp(16), dp(8), dp(if (cancel == null) 16 else 8) + shadow.x, dp(8) + shadow.y)
    }

    private fun line(@StringRes text: Int, size: Float): TextView = TextView(context).apply {
        setText(text)
        textSize = size
    }

    private fun dp(value: Int): Int = (value * density).toInt()
}
