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
import com.yomu.core.SourceLanguage
import com.yomu.core.TargetLanguage

/**
 * The reading panel's language button; tapping it unfolds Read from above Translate into (#338, #679), and a screen
 * reader hears whether they are shown. [onSourceChosen] and [onChosen] decide what each choice does, then call
 * [update] once a language is set.
 */
class OverlayLanguageSwitch(
    private val context: Context,
    private val targetLanguage: () -> TargetLanguage,
    private val unavailable: (TargetLanguage) -> String?,
    private val onChosen: (TargetLanguage) -> Unit,
    private val sourceLanguage: () -> SourceLanguage = { SourceLanguage.JAPANESE },
    private val sourceUnavailable: (SourceLanguage) -> String? = { null },
    private val sourceHint: (SourceLanguage) -> String? = { null },
    private val onSourceChosen: (SourceLanguage) -> Unit = {}
) {
    private var chip: TextView? = null
    private var options: LinearLayout? = null
    private val headings = mutableListOf<TextView>()
    private val radioButtons = mutableListOf<RadioButton>()
    private val sourceButtons = mutableMapOf<SourceLanguage, RadioButton>()
    private val targetButtons = mutableMapOf<TargetLanguage, RadioButton>()
    private val density = context.resources.displayMetrics.density

    /** Built afresh each time the panel opens, so it shows the languages as they are now. */
    fun createView(): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        headings.clear()
        radioButtons.clear()
        sourceButtons.clear()
        targetButtons.clear()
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

    /** Shows the languages now in use and folds the lists away. */
    fun update() {
        chip?.text = chipText()
        val currentSource = sourceLanguage()
        sourceButtons.forEach { (language, button) -> button.isChecked = language == currentSource }
        val currentTarget = targetLanguage()
        targetButtons.forEach { (language, button) -> button.isChecked = language == currentTarget }
        showLanguages(false)
    }

    fun applyColors(colors: YomuColors) {
        chip?.setTextColor(colors.ink)
        chip?.background = context.paperButtonBackground(colors)
        headings.forEach { it.setTextColor(colors.inkMuted) }
        val text = ColorStateList(arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()), intArrayOf(colors.inkMuted, colors.ink))
        radioButtons.forEach {
            it.setTextColor(text)
            it.applyPaperColors(colors)
        }
    }

    private fun chipText(): String = "${sourceLanguage().promptName} → ${targetLanguage().promptName}"

    private fun showLanguages(shown: Boolean) {
        options?.visibility = if (shown) View.VISIBLE else View.GONE
        chip?.let { ViewCompat.setStateDescription(it, if (shown) "Expanded" else "Collapsed") }
    }

    private fun languageOptions(): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        visibility = View.GONE
        addView(sectionHeading("Read from", topMarginDp = 4))
        addView(sourceOptions())
        addView(sectionHeading("Translate into", topMarginDp = 8))
        addView(targetOptions())
        options = this
    }

    private fun sectionHeading(title: String, topMarginDp: Int): TextView = TextView(context).apply {
        text = title
        textSize = 13f
        typeface = Typeface.DEFAULT_BOLD
        ViewCompat.setAccessibilityHeading(this, true)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(topMarginDp) }
        headings.add(this)
    }

    private fun sourceOptions(): RadioGroup = RadioGroup(context).apply {
        val current = sourceLanguage()
        SourceLanguage.entries.forEach { language ->
            val reason = sourceUnavailable(language)
            val detail = reason ?: sourceHint(language)
            addView(optionRadio(language.promptName, detail, enabled = reason == null, checked = language == current) {
                onSourceChosen(language)
            }.also {
                sourceButtons[language] = it
            })
        }
    }

    private fun targetOptions(): RadioGroup = RadioGroup(context).apply {
        val current = targetLanguage()
        TargetLanguage.entries.forEach { language ->
            val reason = unavailable(language)
            addView(optionRadio(language.promptName, reason, enabled = reason == null, checked = language == current) {
                onChosen(language)
            }.also {
                targetButtons[language] = it
            })
        }
    }

    private fun optionRadio(label: String, detail: String?, enabled: Boolean, checked: Boolean, onTap: () -> Unit): RadioButton =
        RadioButton(context).apply {
            text = listOfNotNull(label, detail).joinToString(" · ")
            textSize = 14f
            minHeight = dp(48)
            isChecked = checked
            isEnabled = enabled
            setOnClickListener { onTap() }
            radioButtons.add(this)
        }

    private fun dp(value: Int): Int = (value * density).toInt()
}
