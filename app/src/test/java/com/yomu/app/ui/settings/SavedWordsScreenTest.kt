package com.yomu.app.ui.settings

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.yomu.app.db.SavedWordDao
import com.yomu.app.db.entities.SavedWordEntity
import com.yomu.app.export.AnkiDroid
import com.yomu.app.export.AnkiNoteType
import com.yomu.app.export.AnkiSend
import com.yomu.app.export.AnkiSender
import com.yomu.app.ui.theme.DayPaper
import com.yomu.app.ui.theme.YomuTheme
import com.yomu.core.learning.DictionaryTag
import com.yomu.core.learning.Sense
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Saved words screen (#716) and its exports (#717). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h1200dp-xhdpi")
class SavedWordsScreenTest {
    @get:Rule val compose = createComposeRule()
    private val deleted = mutableListOf<SavedWordEntity>()
    private val picked = mutableListOf<String>()
    private val exports = listOf(
        SavedWordsExport("Send to Anki", "Adds them to AnkiDroid") { picked += "anki" },
        SavedWordsExport("Anki file (.txt)", "For Anki") { picked += "file" }
    )

    @Test
    fun `long definitions and sentences are readable in full`() {
        val sentence = "本を読んだ。".repeat(12)
        val definition = "to read a book from cover to cover, including all of the footnotes"
        show(listOf(READ.copy(sentence = sentence, senses = listOf(Sense(listOf(definition), emptyList())))))
        for (text in listOf(definition, sentence)) {
            val layout = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(text).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(layout)
            assertEquals(false, layout.single().hasVisualOverflow)
        }
    }

    @Test
    fun `with nothing saved the screen says how to save a word`() {
        show(emptyList())

        compose.onNodeWithText("No saved words yet", substring = true).assertIsDisplayed()
    }

    @Test
    fun `each row shows the word, its reading, its first meaning and its sentence`() {
        show(listOf(READ))

        compose.onNodeWithText("読む").assertIsDisplayed()
        compose.onNodeWithText("よむ").assertIsDisplayed()
        compose.onNodeWithText("to read; to recite").assertIsDisplayed()
        compose.onNodeWithText("本を読んだ。").assertIsDisplayed()
        compose.onNodeWithText("to count").assertDoesNotExist()
    }

    @Test
    fun `a kana word shows no separate reading`() {
        show(listOf(READ.copy(dictionaryForm = "よむ")))

        compose.onAllNodesWithText("よむ").assertCountEquals(1)
    }

    @Test
    fun `delete asks first, then deletes that word`() {
        show(listOf(READ, BOOK))

        compose.onNodeWithContentDescription("Delete 本").performClick()
        compose.onNodeWithText("Delete 本?").assertIsDisplayed()
        compose.onNodeWithText("Delete").performClick()

        assertEquals(listOf(BOOK), deleted)
    }

    @Test
    fun `keeping the word deletes nothing`() {
        show(listOf(READ))

        compose.onNodeWithContentDescription("Delete 読む").performClick()
        compose.onNodeWithText("Keep").performClick()

        assertEquals(emptyList<SavedWordEntity>(), deleted)
        compose.onNodeWithText("Delete 読む?").assertDoesNotExist()
    }

    @Test
    fun `the screen lists what the saved words store holds`() {
        val dao = object : SavedWordDao {
            override fun savedWords(): Flow<List<SavedWordEntity>> = flowOf(listOf(BOOK))
            override suspend fun save(word: SavedWordEntity) = Unit
            override suspend fun delete(word: SavedWordEntity) = Unit
        }
        val viewModel = SavedWordsViewModel(dao, AnkiSender(NoAnkiDroid))

        compose.setContent { YomuTheme(DayPaper) { SavedWordsScreen(viewModel, onBack = {}) } }

        compose.onNodeWithText("本がある。").assertIsDisplayed()
    }

    @Test
    fun `with nothing saved there is nothing to export`() {
        show(emptyList())

        compose.onNodeWithText("Export").assertDoesNotExist()
    }

    @Test
    fun `Export opens a sheet of the export choices, in order`() {
        show(listOf(READ))

        compose.onNodeWithText("Export").performClick()

        compose.onNodeWithText("Send to Anki").assertIsDisplayed()
        compose.onNodeWithText("Anki file (.txt)").assertIsDisplayed()
        assertTrue(
            compose.onNodeWithText("Send to Anki").fetchSemanticsNode().boundsInRoot.top <
                compose.onNodeWithText("Anki file (.txt)").fetchSemanticsNode().boundsInRoot.top
        )
    }

    @Test
    fun `picking a choice runs it and closes the sheet`() {
        show(listOf(READ))

        compose.onNodeWithText("Export").performClick()
        compose.onNodeWithText("Anki file (.txt)").performClick()

        assertEquals(listOf("file"), picked)
        compose.onNodeWithText("Send to Anki").assertDoesNotExist()
    }

    @Test
    fun `a send that reached AnkiDroid says how many were added, with only OK`() {
        var dismissed = false
        compose.setContent { YomuTheme(DayPaper) { AnkiSendDialog(AnkiSend.Sent(2, 1), onShareFile = {}, onDismiss = { dismissed = true }) } }

        compose.onNodeWithText("Added 2 words", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Share file").assertDoesNotExist()
        compose.onNodeWithText("OK").performClick()
        assertTrue(dismissed)
    }

    @Test
    fun `a send that didn't reach AnkiDroid offers the file`() {
        var shared = false
        compose.setContent { YomuTheme(DayPaper) { AnkiSendDialog(AnkiSend.Refused, onShareFile = { shared = true }, onDismiss = {}) } }

        compose.onNodeWithText("Without AnkiDroid's permission", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Share file").performClick()
        assertTrue(shared)
    }

    @Test
    fun `Send to Anki without AnkiDroid says so and offers the file`() {
        val dao = object : SavedWordDao {
            override fun savedWords(): Flow<List<SavedWordEntity>> = flowOf(listOf(BOOK))
            override suspend fun save(word: SavedWordEntity) = Unit
            override suspend fun delete(word: SavedWordEntity) = Unit
        }
        val viewModel = SavedWordsViewModel(dao, AnkiSender(NoAnkiDroid))
        compose.setContent { YomuTheme(DayPaper) { SavedWordsScreen(viewModel, onBack = {}) } }

        compose.onNodeWithText("Export").performClick()
        compose.onNodeWithText("Send to Anki").performClick()

        compose.onNodeWithText("AnkiDroid isn't installed", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Share file").assertIsDisplayed()
    }

    private fun show(words: List<SavedWordEntity>?) {
        compose.setContent { YomuTheme(DayPaper) { SavedWordsContent(words, onDelete = { deleted += it }, onBack = {}, exports = exports) } }
    }

    private object NoAnkiDroid : AnkiDroid {
        override fun isInstalled() = false
        override fun hasPermission() = false
        override suspend fun decks(): Map<Long, String> = emptyMap()
        override suspend fun addDeck(name: String): Long? = null
        override suspend fun noteTypes(): Map<Long, String> = emptyMap()
        override suspend fun addNoteType(type: AnkiNoteType, deckId: Long): Long? = null
        override suspend fun firstFieldsInAnki(noteTypeId: Long, firstFields: List<String>): Set<String> = emptySet()
        override suspend fun addNotes(noteTypeId: Long, deckId: Long, notes: List<List<String>>, tags: Set<String>) = 0
    }

    private companion object {
        val READ = SavedWordEntity(
            "読む", "よむ",
            listOf(
                Sense(listOf("to read", "to recite"), listOf(DictionaryTag("v5m", "Godan verb with 'mu' ending"))),
                Sense(listOf("to count"), emptyList())
            ),
            1467640, "本を読んだ。", "I read a book.", "ja", 2
        )
        val BOOK = SavedWordEntity(
            "本", "ほん", listOf(Sense(listOf("book"), emptyList())), 1522150, "本がある。", "There is a book.", "ja", 1
        )
    }
}
