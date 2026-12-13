package com.yomu.app.overlay

import android.content.Context
import android.graphics.Typeface
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import com.yomu.app.R
import com.yomu.app.ui.inlineLabel
import com.yomu.app.ui.theme.paperColors
import com.yomu.core.learning.Word

/**
 * The word panel a tapped word opens in the card (#714): the bubble's [original] text again with [word] marked, then the
 * word's dictionary form, reading, parts of speech and numbered senses, and a button for each of [actions] that applies.
 * A tap on another word of the text moves the panel to that word; its close button puts the card's texts back.
 */
internal fun wordPanel(scope: CardActionScope, original: OriginalText, word: Word, actions: List<WordAction>): View {
    val context = scope.context
    val colors = context.paperColors()
    val dp = context.resources.displayMetrics.density
    val sentence = TextView(context).apply {
        textSize = 20f
        setTextColor(colors.ink)
    }
    WordText(sentence).show(original.text, original.words, word) { other ->
        scope.open(wordPanel(scope, original, other, actions), false)
    }
    return LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, 0, (8 * dp).toInt(), 0)
        addView(cardRow(context).apply {
            addView(cardLabel(context, context.getString(R.string.overlay_word_heading, context.getString(scope.card.source.inlineLabel))).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(iconButton(context, R.drawable.ic_close, context.getString(R.string.overlay_word_back), scope.back))
        })
        addView(sentence)
        addView(cardDivider(context))
        addMeanings(context, word)
        actions.filter { it.appliesTo(word) }.forEach { action ->
            addView(wideButton(context, action.icon, action.label(context.resources, word)) {
                action.run(WordActionScope(scope, word, original.text) { scope.open(wordPanel(scope, original, word, actions), false) })
            })
        }
    }
}

private fun LinearLayout.addMeanings(context: Context, word: Word) {
    val colors = context.paperColors()
    val dp = context.resources.displayMetrics.density
    fun line(text: String, size: Float, color: Int = colors.ink, above: Float = 0f) = TextView(context).apply {
        this.text = text
        textSize = size
        setTextColor(color)
        setPadding(0, (above * dp).toInt(), 0, 0)
    }
    val entries = entryLines(word)
    if (entries.isEmpty()) {
        addView(line(context.getString(R.string.overlay_word_no_entry, word.surface), 16f))
        return
    }
    if (word.surface != entries.first().headword) addView(line(context.getString(R.string.overlay_word_written_as, word.surface), 14f, colors.inkMuted))
    entries.forEachIndexed { index, entry ->
        addView(line(entry.headword, 24f, above = if (index == 0) 0f else 16f).apply {
            typeface = Typeface.DEFAULT_BOLD
            ViewCompat.setAccessibilityHeading(this, true)
        })
        entry.reading?.let { addView(line(it, 16f, colors.inkMuted)) }
        entry.senses.forEach { sense ->
            sense.partsOfSpeech?.let { addView(line(it, 12f, colors.inkMuted, above = 8f).apply { setTypeface(typeface, Typeface.ITALIC) }) }
            addView(line(context.getString(R.string.overlay_word_sense, sense.number, sense.meaning), 16f, above = 4f))
        }
    }
    // JMdict has full English only, so the meanings are English whatever the target language.
    addView(line(context.getString(R.string.overlay_word_english_meanings), 12f, colors.inkMuted, above = 12f))
}
