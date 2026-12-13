package com.yomu.app.overlay

import android.app.Activity
import android.graphics.Color
import android.text.Spanned
import android.text.TextPaint
import android.text.style.BackgroundColorSpan
import android.text.style.ClickableSpan
import android.view.MotionEvent
import android.view.View
import android.widget.TextView
import com.yomu.core.learning.DictionaryEntry
import com.yomu.core.learning.Sense
import com.yomu.core.learning.Word
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WordTextTest {
    private val activity = Robolectric.buildActivity(Activity::class.java).setup()
    private val view = TextView(activity.get())
    private val tapped = mutableListOf<Word>()

    @After
    fun tearDown() {
        activity.pause().stop().destroy()
    }

    @Test
    fun `every word but punctuation is tappable, and a tap hands over the word`() {
        WordText(view).show(TEXT, WORDS, null) { tapped += it }

        val shown = view.text as Spanned
        val taps = shown.getSpans(0, shown.length, ClickableSpan::class.java).sortedBy(shown::getSpanStart)
        assertEquals(listOf("日本語", "を", "読む"), taps.map { shown.subSequence(shown.getSpanStart(it), shown.getSpanEnd(it)).toString() })

        taps.last().onClick(view)

        assertEquals(listOf(WORDS[2]), tapped)
    }

    @Test
    fun `a touch just inside a word's first character opens that word, not the one before`() {
        WordText(view).show(TEXT, WORDS, null) { tapped += it }
        view.measure(View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED)
        view.layout(0, 0, 1000, view.measuredHeight)
        val x = view.layout.getPrimaryHorizontal(4) + 2f
        val y = view.layout.getLineBaseline(0).toFloat()

        listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP).forEach { action ->
            view.dispatchTouchEvent(MotionEvent.obtain(0, 0, action, x, y, 0))
        }

        assertEquals(listOf(WORDS[2]), tapped)
    }

    @Test
    fun `the words keep their furigana`() {
        WordText(view).show(TEXT, WORDS, null) {}

        val shown = view.text as Spanned
        assertEquals(listOf("にほんご", "よ"), shown.getSpans(0, shown.length, FuriganaSpan::class.java).map { it.reading })
    }

    @Test
    fun `words look like the rest of the text, not like links`() {
        WordText(view).show(TEXT, WORDS, null) {}
        val paint = TextPaint().apply { color = Color.BLACK }

        (view.text as Spanned).getSpans(0, TEXT.length, ClickableSpan::class.java).first().updateDrawState(paint)

        assertEquals(Color.BLACK, paint.color)
        assertFalse(paint.isUnderlineText)
    }

    @Test
    fun `the selected word is marked, kanji and kana alike, and no other`() {
        WordText(view).show(TEXT, WORDS, WORDS[2]) {}

        val shown = view.text as Spanned
        val rubies = shown.getSpans(0, shown.length, FuriganaSpan::class.java).sortedBy(shown::getSpanStart)
        assertEquals(Color.TRANSPARENT, rubies[0].mark)
        assertTrue(rubies[1].mark != Color.TRANSPARENT)
        val marks = shown.getSpans(0, shown.length, BackgroundColorSpan::class.java)
        assertEquals(listOf(4 to 6), marks.map { shown.getSpanStart(it) to shown.getSpanEnd(it) })
        assertEquals(rubies[1].mark, marks.single().backgroundColor)
    }

    @Test
    fun `a screen reader gets a look-up action for each tappable word`() {
        WordText(view).show(TEXT, WORDS, null) { tapped += it }

        val actions = view.createAccessibilityNodeInfo().actionList.filter { it.label?.startsWith("Look up") == true }
        assertEquals(listOf("Look up 日本語", "Look up を", "Look up 読む"), actions.map { it.label.toString() })

        view.performAccessibilityAction(actions[0].id, null)

        assertEquals(listOf(WORDS[0]), tapped)
    }

    @Test
    fun `showing another text replaces the look-up actions`() {
        val words = WordText(view)
        words.show(TEXT, WORDS, null) {}

        words.show("読む", listOf(WORDS[2].copy(start = 0, end = 2)), null) {}

        val labels = view.createAccessibilityNodeInfo().actionList.mapNotNull { it.label?.toString() }.filter { it.startsWith("Look up") }
        assertEquals(listOf("Look up 読む"), labels)
    }

    private companion object {
        const val TEXT = "日本語を読む。"
        private val ENTRY = DictionaryEntry(1, listOf("読む"), listOf("よむ"), true, listOf(Sense(listOf("to read"), emptyList())))
        val WORDS = listOf(
            Word("日本語", 0, 3, "にほんご", "日本語", listOf(ENTRY.copy(kanji = listOf("日本語"), readings = listOf("にほんご")))),
            Word("を", 3, 4, null, "を", emptyList()),
            Word("読む", 4, 6, "よむ", "読む", listOf(ENTRY)),
            Word("。", 6, 7, null, "。", emptyList())
        )
    }
}
