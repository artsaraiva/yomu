package com.yomu.app.overlay

import android.app.Activity
import android.content.ClipboardManager
import android.text.Spanned
import android.text.style.ClickableSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.TextView
import com.yomu.core.SourceLanguage
import com.yomu.core.TargetLanguage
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
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BubbleCardEditTest {
    private val activity = Robolectric.buildActivity(Activity::class.java).setup()
    private val dispatcher = UnconfinedTestDispatcher()
    private val breakdown = FakeWordBreakdown()
    private val typing = mutableListOf<Boolean>()

    @After
    fun tearDown() {
        activity.pause().stop().destroy()
    }

    @Test
    fun `edit is offered only with learning mode on`() {
        assertTrue(labelled(card(on = true), EDIT) != null)
        assertTrue(labelled(card(on = false), EDIT) == null)
    }

    @Test
    fun `edit opens a field with the original text, needing the keyboard`() {
        val card = card()

        click(card, EDIT)

        assertEquals(listOf(MISREAD), fields(card).map { it.text.toString() })
        assertEquals(true, typing.last())
        assertTrue(fields(card).single().hasFocus())
    }

    @Test
    fun `cancel puts the card back as it was`() {
        val card = card()
        click(card, EDIT)
        fields(card).single().setText(FIXED)

        click(card, "Cancel")

        assertEquals(false, typing.last())
        assertTrue(MISREAD in texts(card))
        assertEquals(listOf(MISREAD), breakdown.calls)
    }

    @Test
    fun `saving shows the fixed text and redoes its furigana, without asking for a new translation`() {
        val card = card()
        click(card, EDIT)
        fields(card).single().setText(FIXED)

        click(card, "Save")

        assertEquals(false, typing.last())
        val original = views(card).filterIsInstance<TextView>().first { it.text.toString() == FIXED }
        val furigana = (original.text as Spanned).let { it.getSpans(0, it.length, FuriganaSpan::class.java) }
        assertEquals(listOf("ほん"), furigana.map { it.reading })
        assertEquals(listOf(MISREAD, FIXED), breakdown.calls)
        assertTrue(TRANSLATION in texts(card))
    }

    @Test
    fun `after a fix, copy, add a name and the word panel use the fixed text`() {
        val card = card()
        click(card, EDIT)
        fields(card).single().setText(FIXED)
        click(card, "Save")

        described(card, "Copy Japanese").performClick()
        val clipboard = activity.get().getSystemService(ClipboardManager::class.java)
        assertEquals(FIXED, clipboard.primaryClip?.getItemAt(0)?.text.toString())

        click(card, "Add a name from this bubble")
        assertEquals(FIXED, fields(card).first().text.toString())
        click(card, "Cancel")

        click(card, EDIT)
        assertEquals(FIXED, fields(card).single().text.toString())
    }

    @Test
    fun `after a fix, word lookups use the fixed text`() {
        val card = card()
        click(card, EDIT)
        fields(card).single().setText(FIXED)
        click(card, "Save")

        val original = views(card).filterIsInstance<TextView>().first { it.text.toString() == FIXED }
        val text = original.text as Spanned
        text.getSpans(0, 1, ClickableSpan::class.java).single().onClick(original)

        assertTrue("No dictionary entry for 本" in texts(card))
        assertTrue(FIXED in texts(card))
    }

    @Test
    fun `a blank text cannot be saved`() {
        val card = card()
        click(card, EDIT)

        fields(card).single().setText("  ")

        assertFalse(checkNotNull(labelled(card, "Save")).isEnabled)
    }

    @Test
    @Config(sdk = [28])
    fun `before Android 11 the field goes to the top, clear of the keyboard`() {
        val card = card()
        fun gravity() = (card.layoutParams as FrameLayout.LayoutParams).gravity and Gravity.VERTICAL_GRAVITY_MASK

        click(card, EDIT)
        assertEquals(Gravity.TOP, gravity())

        click(card, "Cancel")
        assertEquals(Gravity.BOTTOM, gravity())
    }

    private fun card(on: Boolean = true): ViewGroup {
        val bubble = TypesetBubble(1, TRANSLATION, MISREAD, 16f, listOf(TRANSLATION), floatArrayOf(0f, 0f, 100f, 100f))
        val host = BubbleCardHost(saveName = { _, _ -> true }, setTyping = { typing += it }, close = {}, closePage = {})
        val learning = CardLearning({ on }, breakdown, CoroutineScope(dispatcher), dispatcher)
        val actions = listOf(CopyOriginal, EditOriginal, AddName)
        val card = bubbleCard(activity.get(), bubble, false, TargetLanguage.ENGLISH, host, SourceLanguage.JAPANESE, actions, learning) as ViewGroup
        activity.get().setContentView(card)
        return card
    }

    private fun click(card: View, label: String) = checkNotNull(labelled(card, label)) { "No $label" }.performClick()

    /** The clickable view showing [label], or null when the card has none. */
    private fun labelled(card: View, label: String): View? {
        val text = views(card).filterIsInstance<TextView>().firstOrNull { it.text.toString() == label } ?: return null
        var view: View = text
        while (!view.isClickable) view = view.parent as View
        return view
    }

    private fun described(card: View, description: String): View = views(card).first { it.contentDescription == description }

    private fun fields(card: View): List<EditText> = views(card).filterIsInstance<EditText>()

    private fun texts(card: View): List<String> = views(card).filterIsInstance<TextView>().map { it.text.toString() }

    private fun views(view: View): List<View> =
        listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { views(view.getChildAt(it)) } else emptyList()

    private class FakeWordBreakdown : WordBreakdown {
        val calls = mutableListOf<String>()

        override suspend fun breakDown(text: String, source: SourceLanguage): List<Word> {
            calls += text
            return if (text == FIXED) listOf(Word("本", 0, 1, "ほん", "本", emptyList()), Word("だ", 1, 2, null, "だ", emptyList())) else emptyList()
        }
    }

    private companion object {
        const val EDIT = "Edit the Japanese text"
        const val MISREAD = "木だ"
        const val FIXED = "本だ"
        const val TRANSLATION = "It's a book."
    }
}
