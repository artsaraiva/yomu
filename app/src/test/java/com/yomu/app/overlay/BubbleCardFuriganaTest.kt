package com.yomu.app.overlay

import android.app.Activity
import android.text.Spanned
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.yomu.core.SourceLanguage
import com.yomu.core.TargetLanguage
import com.yomu.core.learning.Word
import com.yomu.core.learning.WordBreakdown
import com.yomu.pipeline.typesetting.TypesetBubble
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class BubbleCardFuriganaTest {
    private val activity = Robolectric.buildActivity(Activity::class.java).setup()
    private val dispatcher = UnconfinedTestDispatcher()
    private val breakdown = FakeWordBreakdown()

    @After
    fun tearDown() {
        activity.pause().stop().destroy()
    }

    @Test
    fun `with learning mode on, a Japanese card shows furigana over the kanji of its original text`() {
        val card = card(learning(on = true))

        val shown = original(card).text as Spanned
        assertEquals(TEXT, shown.toString())
        assertEquals(listOf("にほんご", "よ"), shown.getSpans(0, shown.length, FuriganaSpan::class.java).map { it.reading })
        assertEquals(listOf(TEXT to SourceLanguage.JAPANESE), breakdown.calls)
    }

    @Test
    fun `the plain text shows at once and the furigana replace it when the breakdown is ready`() {
        val ready = CompletableDeferred<Unit>()
        breakdown.waitFor = ready
        val card = card(learning(on = true))

        assertFalse(original(card).text is Spanned)

        ready.complete(Unit)

        assertTrue(original(card).text is Spanned)
    }

    @Test
    fun `with learning mode off, the card is as before and the breakdown is never asked`() {
        val card = card(learning(on = false))

        assertEquals(TEXT, original(card).text)
        assertFalse(original(card).text is Spanned)
        assertEquals(emptyList<Pair<String, SourceLanguage>>(), breakdown.calls)
    }

    @Test
    fun `a Korean or Chinese card is as before with learning mode on, and the breakdown is never asked`() {
        listOf(SourceLanguage.KOREAN, SourceLanguage.CHINESE).forEach { source ->
            val card = card(learning(on = true), source)

            assertFalse(original(card).text is Spanned)
        }
        assertEquals(emptyList<Pair<String, SourceLanguage>>(), breakdown.calls)
    }

    @Test
    fun `a breakdown that fails leaves the plain text`() {
        breakdown.failure = IllegalStateException("no dictionary")

        val card = card(learning(on = true))

        assertEquals(TEXT, original(card).text)
        assertFalse(original(card).text is Spanned)
    }

    @Test
    fun `a card closed before its breakdown is ready stops waiting for it`() {
        val ready = CompletableDeferred<Unit>()
        breakdown.waitFor = ready
        val card = card(learning(on = true))
        val view = original(card)

        (card.parent as ViewGroup).removeView(card)
        ready.complete(Unit)

        assertFalse(view.text is Spanned)
    }

    @Test
    fun `the card keeps the words it broke its original text into`() {
        val original = OriginalText(TextView(activity.get()), SourceLanguage.JAPANESE, learning(on = true))

        original.show(TEXT)

        assertEquals(WORDS, original.words)
    }

    private fun learning(on: Boolean) = CardLearning({ on }, breakdown, CoroutineScope(dispatcher), dispatcher)

    private fun card(learning: CardLearning, source: SourceLanguage = SourceLanguage.JAPANESE): ViewGroup {
        val bubble = TypesetBubble(1, "I read Japanese", TEXT, 16f, listOf("I read Japanese"), floatArrayOf(0f, 0f, 100f, 100f))
        val host = BubbleCardHost(saveName = { _, _ -> true }, setTyping = {}, close = {}, closePage = {})
        val card = bubbleCard(activity.get(), bubble, false, TargetLanguage.ENGLISH, host, source, emptyList(), learning) as ViewGroup
        activity.get().setContentView(card)
        return card
    }

    private fun original(card: View): TextView = views(card).filterIsInstance<TextView>().first { it.text.toString() == TEXT }

    private fun views(view: View): List<View> =
        listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { views(view.getChildAt(it)) } else emptyList()

    private class FakeWordBreakdown : WordBreakdown {
        val calls = mutableListOf<Pair<String, SourceLanguage>>()
        var waitFor: CompletableDeferred<Unit>? = null
        var failure: Exception? = null

        override suspend fun breakDown(text: String, source: SourceLanguage): List<Word> {
            calls += text to source
            waitFor?.await()
            failure?.let { throw it }
            return WORDS
        }
    }

    private companion object {
        const val TEXT = "日本語を読む"
        val WORDS = listOf(
            Word("日本語", 0, 3, "にほんご", "日本語", emptyList()),
            Word("を", 3, 4, null, "を", emptyList()),
            Word("読む", 4, 6, "よむ", "読む", emptyList())
        )
    }
}
