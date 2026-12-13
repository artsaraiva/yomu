package com.yomu.app.overlay

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import com.yomu.app.R
import com.yomu.app.ui.theme.YomuColors

/**
 * Builds the reading panel's labels, buttons and rows, and repaints every one it built when the theme changes. The panel
 * is rebuilt each time it opens, so [clear] forgets the last one's views.
 */
internal class PanelViews(private val context: Context) {
    private val inkTexts = mutableListOf<TextView>()
    private val mutedTexts = mutableListOf<TextView>()
    private val shapedButtons = mutableListOf<Button>()
    private val dividers = mutableListOf<View>()
    private val disclosures = mutableListOf<Button>()
    private val density = context.resources.displayMetrics.density

    /** Text in ink at [size] sp. */
    fun label(text: String, size: Float = 16f): TextView = TextView(context).apply {
        this.text = text
        textSize = size
        inkTexts.add(this)
    }

    /** Secondary text in the muted ink, such as the model's name. */
    fun caption(text: String): TextView = TextView(context).apply {
        this.text = text
        textSize = 13f
        mutedTexts.add(this)
    }

    /** A button with the paper outline, so it reads as one over any artwork; it lies flat while disabled. */
    fun shapedButton(label: String, action: () -> Unit): Button = Button(context).apply {
        styleAsPanelControl(label, action)
        shapedButtons.add(this)
    }

    /** A paper button whose label is one [glyph], named [description] for a screen reader. */
    fun glyphButton(glyph: String, description: String, action: () -> Unit): Button = Button(context).apply {
        styleAsPanelGlyph(glyph, action)
        contentDescription = description
        shapedButtons.add(this)
    }

    /**
     * A row labelled [label] that folds [content] away and unfolds it, with a chevron that points the way it will go. It
     * starts folded, and a screen reader hears it as a button, expanded or collapsed. [onUnfolded] is given the row each
     * time it opens.
     */
    fun disclosure(label: String, content: View, onUnfolded: (View) -> Unit = {}): Button = Button(context).apply {
        styleAsPanelControl(label) {}
        textSize = 16f
        typeface = Typeface.DEFAULT
        gravity = Gravity.CENTER_VERTICAL or Gravity.START
        background = null
        setPadding(0, 0, 0, 0)
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = dp(8) }
        fun unfold(open: Boolean) {
            content.visibility = if (open) View.VISIBLE else View.GONE
            setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, if (open) R.drawable.ic_chevron_up else R.drawable.ic_chevron_down, 0)
            ViewCompat.setStateDescription(this, context.getString(if (open) R.string.overlay_state_expanded else R.string.overlay_state_collapsed))
        }
        setOnClickListener {
            val open = content.visibility != View.VISIBLE
            unfold(open)
            if (open) onUnfolded(this)
        }
        unfold(false)
        inkTexts.add(this)
        disclosures.add(this)
    }

    /** A button drawn as its label alone, for the panel's exits. */
    fun textButton(label: String, action: () -> Unit): Button = Button(context).apply {
        styleAsPanelControl(label, action)
        background = null
        inkTexts.add(this)
    }

    /** A hairline across the panel, in the colour of paper edges. */
    fun divider(): View = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1))
        dividers.add(this)
    }

    fun column(): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
    }

    fun row(topMargin: Int = 0): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { this.topMargin = dp(topMargin) }
    }

    fun weighted() = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)

    fun applyColors(colors: YomuColors) {
        inkTexts.forEach { it.setTextColor(colors.ink) }
        mutedTexts.forEach { it.setTextColor(colors.inkMuted) }
        shapedButtons.forEach { it.paintAsPanelButton(colors) }
        dividers.forEach { it.setBackgroundColor(colors.edge) }
        disclosures.forEach { it.compoundDrawableTintList = ColorStateList.valueOf(colors.inkMuted) }
    }

    fun clear() {
        inkTexts.clear()
        mutedTexts.clear()
        shapedButtons.clear()
        dividers.clear()
        disclosures.clear()
    }

    fun dp(value: Int): Int = (value * density).toInt()
}
