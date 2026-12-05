package com.yomu.app.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Point
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.yomu.app.ui.theme.paperBackground
import com.yomu.app.ui.theme.paperColors

/**
 * What the box layer tells the reader (#618): raised paper with the ink outline over an offset shadow, so it reads on
 * any page under the scrim. [lines] run top to bottom, one thing to do on each; [edgeNote] follows them only while
 * [showsEdgeNote]. With [onCancel] the capsule ends in a Cancel button, the one part of it that keeps a touch: a drag
 * may start on the rest.
 */
@SuppressLint("ViewConstructor")
internal class RegionInstructionView(
    context: Context,
    lines: List<String>,
    edgeNote: String? = null,
    onCancel: (() -> Unit)? = null
) : LinearLayout(context) {
    private val density = resources.displayMetrics.density
    private val inkLines = lines.map { line(it, 16f) }
    private val edgeLine = edgeNote?.let { line(it, 14f).apply { visibility = GONE } }
    private val cancel = onCancel?.let { action ->
        Button(context).apply {
            styleAsPanelControl(CANCEL, action)
            contentDescription = CANCEL_DESCRIPTION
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
        cancel?.background = context.paperBackground()
        val offset = dp(SHADOW_OFFSET_DP)
        val shadow = GradientDrawable().apply {
            cornerRadius = CORNER_DP * density
            setColor(SHADOW)
        }
        background = LayerDrawable(arrayOf(shadow, context.paperBackground())).apply {
            setLayerInset(0, 0, offset, 0, 0)
            setLayerInset(1, 0, 0, 0, offset)
        }
        // A button brings its own 12 dp to the capsule's end; the shadow lies under the bottom padding.
        setPadding(dp(16), dp(8), dp(if (cancel == null) 16 else 8), dp(8) + offset)
    }

    private fun line(text: String, size: Float): TextView = TextView(context).apply {
        this.text = text
        textSize = size
    }

    private fun dp(value: Int): Int = (value * density).toInt()

    private companion object {
        const val CANCEL = "Cancel"
        const val CANCEL_DESCRIPTION = "Cancel translating part of the screen"
        /** The corner [paperBackground] gives the paper, so the shadow under it has the same shape. */
        const val CORNER_DP = 20f
        const val SHADOW_OFFSET_DP = 3
        const val SHADOW = 0x66000000
    }
}
