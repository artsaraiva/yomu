package com.yomu.app.overlay

import android.app.Activity
import android.text.Spanned
import android.text.style.ClickableSpan
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.yomu.app.db.SavedWordDao
import com.yomu.app.db.entities.SavedWordEntity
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

/** The word panel's Save button (#716). */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SaveWordTest {
    private val activity = Robolectric.buildActivity(Activity::class.java).setup()
    private val dispatcher = UnconfinedTestDispatcher()
    private val savedWords = FakeSavedWords()

    @After
    fun tearDown() {
        activity.pause().stop().destroy()
    }

    @Test
    fun `Save keeps the word's dictionary form, reading, senses, entry, sentence and translation`() {
        val card = card()
        tap(original(card), "読んだ")

        button(card, "Save word").performClick()

        val expected = SavedWordEntity(
            dictionaryForm = "読む",
            reading = "よむ",
            senses = READ.senses,
            entryId = 1467640,
            sentence = TEXT,
            translation = TRANSLATION,
            sourceLanguage = "ja",
            savedAt = NOW
        )
        assertEquals(listOf(expected), savedWords.words.value)
    }

    @Test
    fun `after saving, the button says the word is saved`() {
        val card = card()
        tap(original(card), "読んだ")

        button(card, "Save word").performClick()

        assertTrue("Saved" in texts(card))
        assertFalse("Save word" in texts(card))
        assertTrue("1. to read" in texts(card))
    }

    @Test
    fun `a word saved before shows as saved when its panel opens`() {
        savedWords.words.value = listOf(saved("読む", "よむ"))
        val card = card()

        tap(original(card), "読んだ")

        assertTrue("Saved" in texts(card))
    }

    @Test
    fun `saving a saved word again updates it rather than adding another`() {
        savedWords.words.value = listOf(saved("読む", "よむ"))
        val card = card()
        tap(original(card), "読んだ")

        button(card, "Saved").performClick()

        assertEquals(listOf(TEXT), savedWords.words.value.map { it.sentence })
    }

    @Test
    fun `a kana word is saved with itself as its reading`() {
        val card = card()
        tap(original(card), "を")

        button(card, "Save word").performClick()

        assertEquals(listOf("を" to "を"), savedWords.words.value.map { it.dictionaryForm to it.reading })
    }

    @Test
    fun `Save is offered only for a word the dictionary has`() {
        val card = card()

        tap(original(card), "ルフィ")

        assertFalse("Save word" in texts(card))
    }

    @Test
    fun `a card with no saved words store offers no Save button`() {
        val card = card(store = null)

        tap(original(card), "読んだ")

        assertFalse("Save word" in texts(card))
    }

    private fun card(store: SavedWordDao? = savedWords): ViewGroup {
        val bubble = TypesetBubble(1, TRANSLATION, TEXT, 16f, listOf(TRANSLATION), floatArrayOf(0f, 0f, 100f, 100f))
        val host = BubbleCardHost(saveName = { _, _ -> true }, setTyping = {}, close = {}, closePage = {})
        val learning = CardLearning({ true }, FakeWordBreakdown(), CoroutineScope(dispatcher), dispatcher, store) { NOW }
        val card = bubbleCard(activity.get(), bubble, false, TargetLanguage.ENGLISH, host, SourceLanguage.JAPANESE, emptyList(), learning) as ViewGroup
        activity.get().setContentView(card)
        return card
    }

    private fun saved(form: String, reading: String) =
        SavedWordEntity(form, reading, emptyList(), 1, "前の文。", "An earlier sentence.", "ja", 1)

    private fun tap(view: TextView, surface: String) {
        val text = view.text as Spanned
        text.getSpans(0, text.length, ClickableSpan::class.java)
            .first { text.subSequence(text.getSpanStart(it), text.getSpanEnd(it)).toString() == surface }
            .onClick(view)
    }

    private fun original(card: View): TextView = views(card).filterIsInstance<TextView>().first { it.text.toString() == TEXT }

    private fun button(card: View, label: String): View =
        views(card).last { view -> view is ViewGroup && views(view).any { (it as? TextView)?.text == label } }

    private fun texts(card: View): List<String> = views(card).filterIsInstance<TextView>().map { it.text.toString() }

    private fun views(view: View): List<View> =
        listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { views(view.getChildAt(it)) } else emptyList()

    private class FakeWordBreakdown : WordBreakdown {
        override suspend fun breakDown(text: String, source: SourceLanguage): List<Word> = WORDS
    }

    private class FakeSavedWords : SavedWordDao {
        val words = MutableStateFlow<List<SavedWordEntity>>(emptyList())
        override fun savedWords(): Flow<List<SavedWordEntity>> = words
        override suspend fun save(word: SavedWordEntity) {
            words.value = listOf(word) + words.value.filterNot { it.dictionaryForm == word.dictionaryForm && it.reading == word.reading }
        }
        override suspend fun delete(word: SavedWordEntity) {
            words.value = words.value.filterNot { it.dictionaryForm == word.dictionaryForm && it.reading == word.reading }
        }
    }

    private companion object {
        const val TEXT = "読んだをルフィ。"
        const val TRANSLATION = "I read it."
        const val NOW = 1_700_000_000_000L
        val READ = DictionaryEntry(
            1467640, listOf("読む"), listOf("よむ"), true,
            listOf(
                Sense(listOf("to read"), listOf(DictionaryTag("v5m", "Godan verb with 'mu' ending"), DictionaryTag("vt", "transitive verb"))),
                Sense(listOf("to count"), emptyList(), listOf(DictionaryTag("uk", "word usually written using kana alone")))
            )
        )
        val WORDS = listOf(
            Word("読んだ", 0, 3, "よんだ", "読む", listOf(READ)),
            Word(
                "を", 3, 4, null, "を",
                listOf(DictionaryEntry(2029010, emptyList(), listOf("を"), true, listOf(Sense(listOf("indicates direct object of action"), listOf(DictionaryTag("prt", "particle"))))))
            ),
            Word("ルフィ", 4, 7, null, "ルフィ", emptyList()),
            Word("。", 7, 8, null, "。", emptyList())
        )
    }
}
