package com.yomu.app.overlay

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import androidx.annotation.StringRes
import androidx.core.widget.doAfterTextChanged
import com.yomu.app.R
import com.yomu.app.ui.theme.paperButtonBackground
import com.yomu.app.ui.theme.YomuColors
import com.yomu.app.ui.theme.paperColors

/**
 * The fields a bubble card swaps its texts for to add a name (#553), the same two as the glossary's own
 * dialog. [original] is the bubble's text in [sourceLabel], there to be cut down to the name. [save] returns false for a
 * name it refuses, which leaves the fields open; [onDone] runs after a save or a cancel.
 */
internal fun bubbleNameFields(
    context: Context,
    original: String,
    sourceLabel: String = context.getString(R.string.overlay_card_original),
    save: (term: String, rendering: String) -> Boolean,
    onDone: () -> Unit
): View {
    val colors = context.paperColors()
    val density = context.resources.displayMetrics.density
    fun dp(value: Int): Int = (value * density).toInt()
    fun field(text: String): EditText = EditText(context).apply {
        id = View.generateViewId()
        setText(text)
        textSize = 16f
        setSingleLine()
        minHeight = dp(48)
        setTextColor(colors.ink)
        inkFocus(colors, dp(2))
    }
    val term = field(original)
    val rendering = field("")
    val buttons = fieldButtons(context, onDone) { if (save(term.text.toString(), rendering.text.toString())) onDone() }
    val refreshSave = { buttons.save.isEnabled = term.text.isNotBlank() && rendering.text.isNotBlank() }
    term.doAfterTextChanged { refreshSave() }
    rendering.doAfterTextChanged { refreshSave() }
    refreshSave()
    return LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, dp(8), dp(8), 0)
        addView(cardLabel(context, sourceLabel).apply { labelFor = term.id })
        addView(term)
        addView(cardLabel(context, context.getString(R.string.overlay_card_always_translate_as)).apply { labelFor = rendering.id })
        addView(rendering)
        addView(buttons.row)
    }
}

/** The Cancel and Save buttons under a card's fields, in their [row]; [save] is there to be enabled only when it can. */
internal class FieldButtons(val row: View, val save: Button)

/** Cancel and Save, at the end of a row under a card's fields, running [onCancel] and [onSave]. */
internal fun fieldButtons(context: Context, onCancel: () -> Unit, onSave: () -> Unit): FieldButtons {
    val colors = context.paperColors()
    val density = context.resources.displayMetrics.density
    fun dp(value: Int): Int = (value * density).toInt()
    fun button(@StringRes label: Int, action: () -> Unit): Button = Button(context).apply {
        setText(label)
        textSize = 14f
        typeface = Typeface.DEFAULT_BOLD
        isAllCaps = false
        minHeight = dp(48)
        stateListAnimator = null
        setPadding(dp(16), 0, dp(16), 0)
        setOnClickListener { action() }
    }
    val save = button(R.string.overlay_save, onSave).apply {
        background = context.paperButtonBackground()
        setTextColor(ColorStateList(arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()), intArrayOf(colors.inkMuted, colors.ink)))
    }
    val row = cardRow(context).apply {
        addView(View(context).apply { layoutParams = LinearLayout.LayoutParams(0, 0, 1f) })
        addView(button(R.string.overlay_cancel, onCancel).apply {
            background = null
            setTextColor(colors.ink)
        })
        addView(save)
    }
    return FieldButtons(row, save)
}

/**
 * Focus, cursor, selection and its handles in ink (#648): the theme's activated colour drew them otherwise, an accent spot
 * on the card. The underline turns from `ink-muted` to ink when the field has focus, so focus stays plain to see.
 */
internal fun EditText.inkFocus(colors: YomuColors, cursorWidth: Int) {
    backgroundTintList = ColorStateList(
        arrayOf(intArrayOf(android.R.attr.state_focused), intArrayOf()),
        intArrayOf(colors.ink, colors.inkMuted)
    )
    highlightColor = Color.argb(SELECTION_ALPHA, Color.red(colors.ink), Color.green(colors.ink), Color.blue(colors.ink))
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        textCursorDrawable = GradientDrawable().apply {
            setColor(colors.ink)
            setSize(cursorWidth, 0)
        }
        listOfNotNull(textSelectHandle, textSelectHandleLeft, textSelectHandleRight).forEach { it.mutate().setTint(colors.ink) }
    }
}

/** The same quarter-ink highlight as the app's own fields: ink text on it keeps more than 4.5:1, day and night. */
internal const val SELECTION_ALPHA = 64
