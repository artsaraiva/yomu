package com.yomu.app.overlay

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.yomu.app.detection.BubblesFound
import com.yomu.app.detection.DetectionThresholdStore
import com.yomu.app.ui.theme.YomuColors
import com.yomu.app.ui.theme.paperBackground
import com.yomu.app.ui.theme.paperColors

/**
 * The reading panel's "Bubbles found" row: three detection thresholds, over the value the Pipeline slider stores. The
 * chosen one is filled with ink; a threshold that matches none is named Custom and fills nothing. [onChosen] is called
 * for the reader's taps alone; [update] shows a value stored elsewhere without reporting it.
 */
class OverlayBubblesFoundChoice(private val context: Context, private val onChosen: (Float) -> Unit) {
    private var label: TextView? = null
    private val buttons = mutableMapOf<BubblesFound, Button>()
    private var threshold = DetectionThresholdStore.DEFAULT
    private val density = context.resources.displayMetrics.density

    /** Built afresh each time the panel opens: the label over the three choices, showing the value last passed to [update]. */
    fun createView(): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        buttons.clear()
        addView(TextView(context).apply {
            textSize = 16f
            layoutParams = fullWidth(topMargin = 16)
            label = this
        })
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = fullWidth(topMargin = 8)
            BubblesFound.entries.forEachIndexed { index, choice ->
                addView(Button(context).apply {
                    styleAsPanelControl(choice.label) { choose(choice) }
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                        .apply { if (index > 0) marginStart = dp(8) }
                    buttons[choice] = this
                })
            }
        })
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
        label?.text = if (chosen == null) "Bubbles found · Custom" else "Bubbles found"
        buttons.forEach { (choice, button) ->
            button.isSelected = choice == chosen
            button.setTextColor(if (button.isSelected) colors.paperRaised else colors.ink)
            button.background = if (button.isSelected) {
                GradientDrawable().apply {
                    cornerRadius = 20f * density
                    setColor(colors.ink)
                }
            } else {
                context.paperBackground()
            }
        }
    }

    private fun fullWidth(topMargin: Int) =
        LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { this.topMargin = dp(topMargin) }

    private fun dp(value: Int): Int = (value * density).toInt()
}
