package com.yomu.app.overlay

import android.graphics.Typeface
import android.widget.Button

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
