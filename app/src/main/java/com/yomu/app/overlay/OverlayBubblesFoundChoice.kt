package com.yomu.app.overlay

import android.content.Context
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import com.yomu.app.R
import com.yomu.app.detection.BubblesFound
import com.yomu.app.detection.DetectionThresholdStore
import com.yomu.app.ui.theme.YomuColors
import com.yomu.app.ui.theme.paperColors

/**
 * The reading panel's bubble detection row: three detection thresholds as one segmented bar, over the value the Pipeline
 * slider stores. Its label asks the question Fewer, Default and More answer, which "Bubbles found" didn't (#625). The chosen
 * one is filled with ink; a threshold that matches none is named Custom and fills nothing.
 * [onChosen] is called for the reader's taps alone; [update] shows a value stored elsewhere without reporting it.
 */
class OverlayBubblesFoundChoice(private val context: Context, private val onChosen: (Float) -> Unit) {
    private var label: TextView? = null
    private val segments = PanelSegments(context, BubblesFound.entries, { context.getString(it.label) }, ::choose)
    private var threshold = DetectionThresholdStore.DEFAULT
    private val density = context.resources.displayMetrics.density

    /** Built afresh each time the panel opens: the label over the three choices, showing the value last passed to [update]. */
    fun createView(): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        addView(TextView(context).apply {
            textSize = 16f
            layoutParams = fullWidth(topMargin = 16)
            ViewCompat.setAccessibilityHeading(this, true)
            label = this
        })
        addView(segments.createView().apply { layoutParams = fullWidth(topMargin = 8) })
        applyColors(context.paperColors())
    }

    fun update(value: Float) {
        threshold = DetectionThresholdStore.snap(value)
        refresh(context.paperColors())
    }

    fun applyColors(colors: YomuColors) {
        label?.setTextColor(colors.ink)
        refresh(colors)
    }

    private fun choose(choice: BubblesFound) {
        threshold = choice.threshold
        refresh(context.paperColors())
        onChosen(threshold)
    }

    private fun refresh(colors: YomuColors) {
        val chosen = BubblesFound.of(threshold)
        label?.setText(if (chosen == null) R.string.overlay_panel_bubbles_found_custom else R.string.overlay_panel_bubbles_found)
        segments.show(chosen, colors)
    }

    private fun fullWidth(topMargin: Int) =
        LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { this.topMargin = dp(topMargin) }

    private fun dp(value: Int): Int = (value * density).toInt()
}
