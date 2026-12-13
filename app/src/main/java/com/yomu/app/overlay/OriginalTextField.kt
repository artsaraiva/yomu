package com.yomu.app.overlay

import android.content.Context
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import androidx.core.widget.doAfterTextChanged
import com.yomu.app.ui.theme.paperColors

/**
 * The field a bubble card swaps its texts for to fix an OCR misread (#715): [original], the text in [sourceLabel] as the
 * card shows it, there to be corrected. Save hands the fixed text to [save]; [onDone] runs after a save or a cancel. A
 * blank text can't be saved.
 */
internal fun originalTextField(
    context: Context,
    original: String,
    sourceLabel: String,
    save: (String) -> Unit,
    onDone: () -> Unit
): View {
    val colors = context.paperColors()
    val density = context.resources.displayMetrics.density
    fun dp(value: Int): Int = (value * density).toInt()
    val field = EditText(context).apply {
        id = View.generateViewId()
        setText(original)
        textSize = 20f
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        minHeight = dp(48)
        setTextColor(colors.ink)
        inkFocus(colors, dp(2))
    }
    val buttons = fieldButtons(context, onDone) {
        save(field.text.toString())
        onDone()
    }
    field.doAfterTextChanged { buttons.save.isEnabled = field.text.isNotBlank() }
    return LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, dp(8), dp(8), 0)
        addView(cardLabel(context, sourceLabel).apply { labelFor = field.id })
        addView(field)
        addView(buttons.row)
    }
}
