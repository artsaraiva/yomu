package com.yomu.app.overlay

import android.app.Activity
import android.content.res.Resources
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ClickableSpan
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import com.yomu.app.R
import com.yomu.core.SourceLanguage
import com.yomu.core.TargetLanguage
import com.yomu.core.learning.DictionaryEntry
import com.yomu.core.learning.DictionaryTag
import com.yomu.core.learning.Sense
import com.yomu.core.learning.Word
import com.yomu.core.learning.WordBreakdown
import com.yomu.pipeline.typesetting.TypesetBubble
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
class BubbleCardWordsTest {
    private val activity = Robolectric.buildActivity(Activity::class.java).setup()
    private val dispatcher = UnconfinedTestDispatcher()
    private val typing = mutableListOf<Boolean>()

    @After
    fun tearDown() {
        activity.pause().stop().destroy()
    }

    @Test
    fun `tapping a word shows its dictionary form, reading, parts of speech and numbered senses, in English`() {
        val card = card()

        tap(original(card), "読んだ")

        val texts = texts(card)
        assertTrue("読む" in texts)
        assertTrue("よむ" in texts)
        assertTrue("Godan verb with 'mu' ending, transitive verb" in texts)
        assertTrue("1. to read" in texts)
        assertTrue("2. to count (word usually written using kana alone)" in texts)
        assertTrue(ENGLISH_NOTE in texts)
        assertTrue("Written here as 読んだ" in texts)
        assertFalse(TRANSLATION in texts)
        assertEquals(false, typing.last())
    }

    @Test
    fun `the panel's sentence marks the selected word, and tapping another moves the selection`() {
        val card = card()
        tap(original(card), "読んだ")

        assertEquals("読んだ", marked(sentence(card)))

        tap(sentence(card), "本")

        assertEquals("本", marked(sentence(card)))
        assertTrue("1. book" in texts(card))
        assertFalse("1. to read" in texts(card))
    }

    @Test
    fun `a word with no dictionary entry says so`() {
        val card = card()

        tap(original(card), "を")

        assertTrue("No dictionary entry for を" in texts(card))
        assertFalse(ENGLISH_NOTE in texts(card))
    }

    @Test
    fun `closing the word panel returns to the bubble`() {
        val card = card()
        tap(original(card), "本")

        described(card, "Back to the bubble").performClick()

        assertTrue(TRANSLATION in texts(card))
        assertFalse("1. book" in texts(card))
    }

    @Test
    fun `a screen reader opens a word through the original text's look-up action`() {
        val card = card()
        val action = original(card).createAccessibilityNodeInfo().actionList.first { it.label?.toString() == "Look up 本" }

        original(card).performAccessibilityAction(action.id, null)

        assertTrue("1. book" in texts(card))
    }

    @Test
    fun `the panel draws a button for each word action that applies, which runs on the word and its bubble`() {
        val ran = mutableListOf<WordActionScope>()
        val keep = object : WordAction {
            override val icon = R.drawable.ic_glossary
            override fun label(resources: Resources, word: Word) = "Keep ${word.dictionaryForm}"
            override fun run(scope: WordActionScope) {
                ran += scope
            }
        }
        val card = card(wordActions = listOf(keep))

        tap(original(card), "を")
        assertFalse("Keep を" in texts(card))
        described(card, "Back to the bubble").performClick()
        tap(original(card), "本")
        val button = views(card).last { view -> view is ViewGroup && views(view).any { (it as? TextView)?.text == "Keep 本" } }
        assertEquals(Button::class.java.name, button.createAccessibilityNodeInfo().className)
        button.performClick()

        val scope = ran.single()
        assertEquals(WORDS[0], scope.word)
        assertEquals(TEXT, scope.sentence)
        assertEquals(TRANSLATION, scope.card.card.bubble.translatedText)
    }

    @Test
    fun `with learning mode off no word is tappable`() {
        val card = card(on = false)

        assertFalse(original(card).text is Spanned)
    }

    private fun card(on: Boolean = true, wordActions: List<WordAction> = emptyList()): ViewGroup {
        val bubble = TypesetBubble(1, TRANSLATION, TEXT, 16f, listOf(TRANSLATION), floatArrayOf(0f, 0f, 100f, 100f))
        val host = BubbleCardHost(saveName = { _, _ -> true }, setTyping = { typing += it }, close = {}, closePage = {})
        val learning = CardLearning({ on }, FakeWordBreakdown(), CoroutineScope(dispatcher), dispatcher)
        val card = bubbleCard(
            activity.get(), bubble, false, TargetLanguage.ENGLISH, host, SourceLanguage.JAPANESE, emptyList(), learning, wordActions
        ) as ViewGroup
        activity.get().setContentView(card)
        return card
    }

    private fun tap(view: TextView, surface: String) {
        val text = view.text as Spanned
        text.getSpans(0, text.length, ClickableSpan::class.java)
            .first { text.subSequence(text.getSpanStart(it), text.getSpanEnd(it)).toString() == surface }
            .onClick(view)
    }

    private fun marked(view: TextView): String {
        val text = view.text as Spanned
        val mark = text.getSpans(0, text.length, BackgroundColorSpan::class.java).single()
        return text.subSequence(text.getSpanStart(mark), text.getSpanEnd(mark)).toString()
    }

    private fun original(card: View): TextView = views(card).filterIsInstance<TextView>().first { it.text.toString() == TEXT }

    private fun sentence(card: View): TextView = original(card)

    private fun texts(card: View): List<String> = views(card).filterIsInstance<TextView>().map { it.text.toString() }

    private fun described(card: View, description: String): View = views(card).first { it.contentDescription == description }

    private fun views(view: View): List<View> =
        listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { views(view.getChildAt(it)) } else emptyList()

    private class FakeWordBreakdown : WordBreakdown {
        override suspend fun breakDown(text: String, source: SourceLanguage): List<Word> = WORDS
    }

    private companion object {
        const val TEXT = "本を読んだ。"
        const val TRANSLATION = "I read a book."
        const val ENGLISH_NOTE = "Meanings are in English, from JMdict."
        val WORDS = listOf(
            Word(
                "本", 0, 1, "ほん", "本",
                listOf(DictionaryEntry(1522150, listOf("本"), listOf("ほん"), true, listOf(Sense(listOf("book"), listOf(DictionaryTag("n", "noun (common)"))))))
            ),
            Word("を", 1, 2, null, "を", emptyList()),
            Word(
                "読んだ", 2, 5, "よんだ", "読む",
                listOf(
                    DictionaryEntry(
                        1467640, listOf("読む"), listOf("よむ"), true,
                        listOf(
                            Sense(listOf("to read"), listOf(DictionaryTag("v5m", "Godan verb with 'mu' ending"), DictionaryTag("vt", "transitive verb"))),
                            Sense(listOf("to count"), emptyList(), listOf(DictionaryTag("uk", "word usually written using kana alone")))
                        )
                    )
                )
            ),
            Word("。", 5, 6, null, "。", emptyList())
        )
    }
}
