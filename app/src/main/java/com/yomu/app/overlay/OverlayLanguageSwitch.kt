package com.yomu.app.overlay

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import androidx.core.view.ViewCompat
import com.yomu.app.ui.theme.YomuColors
import com.yomu.app.ui.theme.paperButtonBackground
import com.yomu.core.TargetLanguage

/**
 * The reading panel's language button; tapping it unfolds the languages below it (#338), and a screen reader hears whether
 * they are shown. [onChosen] decides what a choice does, then calls [update] once a language is set.
 */
class OverlayLanguageSwitch(
    private val context: Context,
    private val targetLanguage: () -> TargetLanguage,
    private val unavailable: (TargetLanguage) -> String?,
    private val onChosen: (TargetLanguage) -> Unit
) {
    private var chip: TextView? = null
    private var options: RadioGroup? = null
    private val radioButtons = mutableListOf<RadioButton>()
    private val density = context.resources.displayMetrics.density

    /** Built afresh each time the panel opens, so it shows the language as it is now. */
    fun createView(): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        radioButtons.clear()
        val languages = languageOptions()
        addView(Button(context).apply {
            text = chipText()
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            isAllCaps = false
            gravity = Gravity.CENTER_VERTICAL
            minWidth = 0
            minimumWidth = 0
            minHeight = dp(48)
            minimumHeight = dp(48)
            stateListAnimator = null
            background = context.paperButtonBackground()
            setPadding(dp(16), 0, dp(16), 0)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { bottomMargin = dp(4) }
            setOnClickListener { showLanguages(languages.visibility != View.VISIBLE) }
            chip = this
        })
        addView(languages)
        showLanguages(false)
    }

    /** Shows the language now in use and folds the languages away. */
    fun update() {
        chip?.text = chipText()
        showLanguages(false)
    }

    fun applyColors(colors: YomuColors) {
        chip?.setTextColor(colors.ink)
        chip?.background = context.paperButtonBackground(colors)
        val text = ColorStateList(arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()), intArrayOf(colors.inkMuted, colors.ink))
        radioButtons.forEach {
            it.setTextColor(text)
            it.applyPaperColors(colors)
        }
    }

    private fun chipText(): String = "Japanese → ${targetLanguage().promptName}"

    private fun showLanguages(shown: Boolean) {
        options?.visibility = if (shown) View.VISIBLE else View.GONE
        chip?.let { ViewCompat.setStateDescription(it, if (shown) "Expanded" else "Collapsed") }
    }

    private fun languageOptions(): RadioGroup = RadioGroup(context).apply {
        visibility = View.GONE
        val current = targetLanguage()
        TargetLanguage.entries.forEach { language ->
            val reason = unavailable(language)
            addView(RadioButton(context).apply {
                text = listOfNotNull(language.promptName, reason).joinToString(" · ")
                textSize = 14f
                minHeight = dp(48)
                isChecked = language == current
                isEnabled = reason == null
                setOnClickListener { onChosen(language) }
                radioButtons.add(this)
            })
        }
        options = this
    }

    private fun dp(value: Int): Int = (value * density).toInt()
}
