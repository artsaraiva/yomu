package com.yomu.app.overlay

import android.content.Context
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioButton
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import com.yomu.app.ui.theme.PaperSegmentsSpec
import com.yomu.app.ui.theme.YomuColors
import com.yomu.app.ui.theme.controls

/**
 * The reading panel's segmented choice, drawn as the app's `PaperSegments`: one outlined bar of [options], the chosen
 * one inked in. [onSelect] is called for the reader's taps alone; [show] decides which segment is inked. Each segment is
 * announced as a radio button, as `PaperSegments` is, checked while it is the chosen one.
 */
internal class PanelSegments<T>(
    private val context: Context,
    private val options: List<T>,
    private val label: (T) -> String,
    private val onSelect: (T) -> Unit
) {
    private var bar: LinearLayout? = null
    private val segments = mutableMapOf<T, Button>()
    private val dividers = mutableListOf<View>()
    private val density = context.resources.displayMetrics.density

    /** Built afresh each time the panel opens; nothing is inked until [show]. */
    fun createView(): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        clipToOutline = true
        segments.clear()
        dividers.clear()
        options.forEachIndexed { index, option ->
            if (index > 0) {
                addView(View(context).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(PaperSegmentsSpec.OUTLINE), LinearLayout.LayoutParams.MATCH_PARENT)
                    dividers.add(this)
                })
            }
            addView(Button(context).apply {
                styleAsPanelControl(label(option)) { onSelect(option) }
                // As tall as its neighbour, whose label may wrap at a large font scale.
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
                ViewCompat.setAccessibilityDelegate(this, AnnouncedAsRadio)
                segments[option] = this
            })
        }
        bar = this
    }

    /** Inks in [selected], or nothing when it is none of the options, in [colors]. */
    fun show(selected: T?, colors: YomuColors) {
        val controls = colors.controls
        bar?.background = outlined(controls.surface, strokeColor = null)
        // The outline goes over the segments, so the inked one doesn't cover its corners.
        bar?.foreground = outlined(fill = null, strokeColor = controls.off)
        dividers.forEach { it.setBackgroundColor(controls.divider) }
        segments.forEach { (option, button) ->
            button.isSelected = option == selected
            button.setTextColor(if (button.isSelected) controls.onMark else controls.label)
            button.background = if (button.isSelected) ColorDrawable(controls.on) else null
        }
    }

    private fun outlined(fill: Int?, strokeColor: Int?) = GradientDrawable().apply {
        cornerRadius = PaperSegmentsSpec.CORNER * density
        fill?.let(::setColor)
        strokeColor?.let { setStroke(dp(PaperSegmentsSpec.OUTLINE), it) }
    }

    private fun dp(value: Float): Int = (value * density).toInt().coerceAtLeast(1)

    /** Tells a screen reader a segment is one radio of a group, checked while it is selected. */
    private object AnnouncedAsRadio : AccessibilityDelegateCompat() {
        override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
            super.onInitializeAccessibilityNodeInfo(host, info)
            info.className = RadioButton::class.java.name
            info.isCheckable = true
            info.isChecked = host.isSelected
            // Checked says it already; "selected" as well would be read twice.
            info.isSelected = false
        }
    }
}
