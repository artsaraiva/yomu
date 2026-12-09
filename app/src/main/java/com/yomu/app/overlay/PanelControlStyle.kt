package com.yomu.app.overlay

import android.content.res.ColorStateList
import android.graphics.Typeface
import android.widget.Button
import android.widget.RadioButton
import android.widget.Switch
import com.yomu.app.ui.theme.PaperSwitchDrawable
import com.yomu.app.ui.theme.PaperSwitchSpec
import com.yomu.app.ui.theme.YomuColors
import com.yomu.app.ui.theme.controls
import com.yomu.app.ui.theme.paperButtonBackground
import com.yomu.app.ui.theme.paperColors

/** Styles a reading panel button: [label] in bold, at least 48 dp a side for a finger, running [action] when tapped. */
internal fun Button.styleAsPanelControl(label: String, action: () -> Unit) {
    val minSide = (48 * resources.displayMetrics.density).toInt()
    val padding = (12 * resources.displayMetrics.density).toInt()
    text = label
    textSize = 14f
    typeface = Typeface.DEFAULT_BOLD
    isAllCaps = false
    minWidth = minSide
    minimumWidth = minSide
    minHeight = minSide
    minimumHeight = minSide
    setPadding(padding, 0, padding, 0)
    stateListAnimator = null
    setOnClickListener { action() }
}

/** Styles a reading panel button whose label is one glyph, such as the text size's − and +, large enough to read at a glance. */
internal fun Button.styleAsPanelGlyph(glyph: String, action: () -> Unit) {
    styleAsPanelControl(glyph, action)
    textSize = 24f
    typeface = Typeface.DEFAULT
}

/**
 * Paints a reading panel button in [colors]: the overlay's paper button with an `ink` label while it acts, sinking when
 * pressed. A disabled one lies flat, as the design system's disabled paper does, with an `ink-muted` label.
 */
internal fun Button.paintAsPanelButton(colors: YomuColors) {
    setTextColor(ColorStateList(arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()), intArrayOf(colors.inkMuted, colors.ink)))
    background = context.paperButtonBackground(colors)
}

/**
 * Dresses a reading panel switch as the paper switch of the app's screens, 48 dp tall for a finger. The drawing stands
 * in for the framework's track and thumb; the widget stays a [Switch], so a screen reader announces it as before.
 */
internal fun Switch.styleAsPanelSwitch(description: String) {
    val density = resources.displayMetrics.density
    minHeight = (48 * density).toInt()
    switchMinWidth = (PaperSwitchSpec.WIDTH * density).toInt()
    thumbDrawable = null
    trackDrawable = PaperSwitchDrawable(density, context.paperColors().controls)
    contentDescription = description
}

/** Redraws a switch dressed by [styleAsPanelSwitch] in [colors], after the theme changes. */
internal fun Switch.applyPaperColors(colors: YomuColors) {
    (trackDrawable as? PaperSwitchDrawable)?.colors = colors.controls
}

/** Draws a reading panel radio as the app's `PaperRadio`: ink when checked, muted when not, fainter when it can't be picked. */
internal fun RadioButton.applyPaperColors(colors: YomuColors) {
    val controls = colors.controls
    buttonTintList = ColorStateList(
        arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf(android.R.attr.state_checked), intArrayOf()),
        intArrayOf(controls.disabled, controls.on, controls.off)
    )
}
