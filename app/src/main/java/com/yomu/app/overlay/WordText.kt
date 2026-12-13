package com.yomu.app.overlay

import android.graphics.Color
import android.text.Spannable
import android.text.SpannableString
import android.text.TextPaint
import android.text.method.LinkMovementMethod
import android.text.style.BackgroundColorSpan
import android.text.style.ClickableSpan
import android.view.MotionEvent
import android.view.View
import android.widget.TextView
import androidx.core.view.ViewCompat
import com.yomu.app.R
import com.yomu.app.ui.theme.paperColors
import com.yomu.core.learning.Word

/**
 * A text in [view] whose words can be tapped (#714): furigana over their kanji, and a tap on each word that can be looked
 * up. A screen reader can't tap inside a text, so each such word is also an accessibility action on the view.
 */
internal class WordText(val view: TextView) {
    private var lookUps: List<Int> = emptyList()

    /**
     * Shows [text], broken into [words], with [selected] marked; a tap on a word, or its accessibility action, hands it
     * to [onWord]. Punctuation and spaces aren't tappable; with no [words] the text is plain, as before any breakdown.
     */
    fun show(text: String, words: List<Word>, selected: Word?, onWord: (Word) -> Unit) {
        val tappable = words.filter { it.canLookUp }
        val withFurigana = withFurigana(text, furigana(words), view.paint)
        if (tappable.isEmpty()) {
            view.text = withFurigana
        } else {
            val spans = SpannableString(withFurigana)
            tappable.forEach { spans.setSpan(WordTap(it, onWord), it.start, it.end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE) }
            if (selected != null) mark(spans, selected)
            view.highlightColor = Color.TRANSPARENT
            view.movementMethod = WordTouch
            view.text = spans
        }
        lookUps.forEach { ViewCompat.removeAccessibilityAction(view, it) }
        lookUps = tappable.map { word ->
            ViewCompat.addAccessibilityAction(view, view.context.getString(R.string.overlay_word_look_up, word.surface)) { _, _ ->
                onWord(word)
                true
            }
        }.filter { it != View.NO_ID }
    }

    private fun mark(spans: SpannableString, word: Word) {
        val ink = view.context.paperColors().ink
        val mark = Color.argb(SELECTION_ALPHA, Color.red(ink), Color.green(ink), Color.blue(ink))
        spans.setSpan(BackgroundColorSpan(mark), word.start, word.end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        spans.getSpans(word.start, word.end, FuriganaSpan::class.java).forEach { it.mark = mark }
    }
}

/** Whether a tap on this word shows something: its entries, or that it has none. Punctuation and spaces show nothing. */
internal val Word.canLookUp: Boolean get() = entries.isNotEmpty() || surface.any { it.isLetter() }

/**
 * Opens the word under a touch. A link's own touch rounds to the nearest character edge, so a touch on the left half of a
 * word's first character opened the word before it; this takes the character the touch is inside.
 */
private object WordTouch : LinkMovementMethod() {
    override fun onTouchEvent(widget: TextView, buffer: Spannable, event: MotionEvent): Boolean {
        if (event.action != MotionEvent.ACTION_DOWN && event.action != MotionEvent.ACTION_UP) return super.onTouchEvent(widget, buffer, event)
        val tap = tapAt(widget, buffer, event.x, event.y) ?: return false
        if (event.action == MotionEvent.ACTION_UP) tap.onClick(widget)
        return true
    }

    private fun tapAt(widget: TextView, buffer: Spannable, touchX: Float, touchY: Float): WordTap? {
        val layout = widget.layout ?: return null
        val x = touchX - widget.totalPaddingLeft + widget.scrollX
        val line = layout.getLineForVertical((touchY - widget.totalPaddingTop + widget.scrollY).toInt())
        if (x < layout.getLineLeft(line) || x > layout.getLineRight(line)) return null
        var offset = layout.getOffsetForHorizontal(line, x)
        if (offset > layout.getLineStart(line) && layout.getPrimaryHorizontal(offset) > x) offset--
        return buffer.getSpans(offset, offset + 1, WordTap::class.java)
            .firstOrNull { buffer.getSpanStart(it) <= offset && offset < buffer.getSpanEnd(it) }
    }
}

private class WordTap(private val word: Word, private val onWord: (Word) -> Unit) : ClickableSpan() {
    override fun onClick(widget: View) = onWord(word)

    // A link's colour and underline on every word would cover the bubble's text in links.
    override fun updateDrawState(ds: TextPaint) = Unit
}
