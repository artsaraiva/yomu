package com.yomu.app.overlay

import android.content.Context
import android.content.res.ColorStateList
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import com.yomu.app.service.AutoModeStore
import com.yomu.app.ui.theme.YomuColors

/**
 * The reading panel's auto mode row (#573): the same switch as Settings → Reading, over the same stored value, with
 * what it does under it. [translatesOnServer] is read each time the panel opens; [onFlipped] is called for the reader's taps
 * alone, and [update] shows a value stored elsewhere without reporting it.
 */
class OverlayAutoModeSwitch(
    private val context: Context,
    private val translatesOnServer: () -> Boolean,
    private val onFlipped: (Boolean) -> Unit
) {
    private var label: TextView? = null
    private var description: TextView? = null
    private var switch: Switch? = null
    private var on = AutoModeStore.DEFAULT
    private val density = context.resources.displayMetrics.density

    /** Built afresh each time the panel opens, showing the value last passed to [update]. */
    fun createView(): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, dp(16), 0, 0)
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(TextView(context).apply {
                text = "Auto mode"
                textSize = 16f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                label = this
            })
            addView(Switch(context).apply {
                isChecked = on
                minHeight = dp(48)
                contentDescription = "Auto mode"
                setOnCheckedChangeListener { _, checked -> flipped(checked) }
                switch = this
            })
        })
        addView(TextView(context).apply {
            text = AutoModeStore.description(translatesOnServer())
            textSize = 13f
            description = this
        })
    }

    fun update(on: Boolean) {
        this.on = on
        switch?.isChecked = on
    }

    fun applyColors(colors: YomuColors) {
        label?.setTextColor(colors.ink)
        description?.setTextColor(colors.inkMuted)
        switch?.thumbTintList = ColorStateList.valueOf(colors.ink)
        switch?.trackTintList = ColorStateList.valueOf(colors.inkMuted)
    }

    private fun flipped(checked: Boolean) {
        if (checked == on) return
        on = checked
        onFlipped(checked)
    }

    private fun dp(value: Int): Int = (value * density).toInt()
}
