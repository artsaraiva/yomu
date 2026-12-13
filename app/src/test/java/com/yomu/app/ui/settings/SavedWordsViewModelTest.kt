package com.yomu.app.ui.settings

import com.yomu.app.db.SavedWordDao
import com.yomu.app.db.entities.SavedWordEntity
import com.yomu.app.export.AnkiDroid
import com.yomu.app.export.AnkiNoteType
import com.yomu.app.export.AnkiSend
import com.yomu.app.export.AnkiSender
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The Saved words screen's list and delete (#716), and its Anki exports (#717). */
@OptIn(ExperimentalCoroutinesApi::class)
class SavedWordsViewModelTest {
    private val savedWords = FakeSavedWords()
    private val anki = FakeAnkiDroid()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `the list is unknown until the saved words load`() {
        val viewModel = SavedWordsViewModel(FakeSavedWords(loaded = false), AnkiSender(anki))

        assertNull(viewModel.words.value)
    }

    @Test
    fun `the list shows the saved words as the store gives them, and follows it`() {
        savedWords.words.value = listOf(word("本"))
        val viewModel = viewModel()

        assertEquals(listOf("本"), viewModel.words.value?.map { it.dictionaryForm })

        savedWords.words.value = listOf(word("読む"), word("本"))

        assertEquals(listOf("読む", "本"), viewModel.words.value?.map { it.dictionaryForm })
    }

    @Test
    fun `deleting a word removes it from the store and the list`() {
        savedWords.words.value = listOf(word("読む"), word("本"))
        val viewModel = viewModel()

        viewModel.delete(word("本"))

        assertEquals(listOf("読む"), savedWords.words.value.map { it.dictionaryForm })
        assertEquals(listOf("読む"), viewModel.words.value?.map { it.dictionaryForm })
    }

    @Test
    fun `nothing has been sent to Anki until the reader sends`() {
        assertNull(viewModel().ankiSend.value)
    }

    @Test
    fun `sending to Anki sends every saved word and keeps the result`() {
        savedWords.words.value = listOf(word("読む"), word("本"))
        val viewModel = viewModel()

        viewModel.sendToAnki()

        assertEquals(AnkiSend.Sent(added = 2, skipped = 0), viewModel.ankiSend.value)
        assertEquals(listOf("読む", "本"), anki.added)
    }

    @Test
    fun `without AnkiDroid the result says so`() {
        anki.installed = false
        val viewModel = viewModel()

        viewModel.sendToAnki()

        assertEquals(AnkiSend.NoAnkiDroid, viewModel.ankiSend.value)
    }

    @Test
    fun `a granted permission sends the words`() {
        savedWords.words.value = listOf(word("本"))
        anki.permitted = false
        val viewModel = viewModel()
        viewModel.sendToAnki()
        assertEquals(AnkiSend.NeedsPermission, viewModel.ankiSend.value)

        anki.permitted = true
        viewModel.ankiPermissionAnswered(granted = true)

        assertEquals(AnkiSend.Sent(added = 1, skipped = 0), viewModel.ankiSend.value)
    }

    @Test
    fun `a refused permission is kept as refused`() {
        anki.permitted = false
        val viewModel = viewModel()
        viewModel.sendToAnki()

        viewModel.ankiPermissionAnswered(granted = false)

        assertEquals(AnkiSend.Refused, viewModel.ankiSend.value)
    }

    @Test
    fun `AnkiDroid still refusing after the permission was granted is a failure, not another ask`() {
        anki.permitted = false
        val viewModel = viewModel()
        viewModel.sendToAnki()

        viewModel.ankiPermissionAnswered(granted = true)

        assertEquals(AnkiSend.Failed, viewModel.ankiSend.value)
    }

    @Test
    fun `dismissing the result clears it`() {
        val viewModel = viewModel()
        viewModel.sendToAnki()

        viewModel.dismissAnkiSend()

        assertNull(viewModel.ankiSend.value)
    }

    @Test
    fun `the Anki file holds every saved word`() = runTest {
        savedWords.words.value = listOf(word("読む"), word("本"))

        val file = viewModel().ankiFile()

        assertTrue(file.startsWith("#separator:tab\n"))
        assertEquals(listOf("読む", "本"), file.trimEnd('\n').lines().drop(7).map { it.substringBefore('\t') })
    }

    private fun viewModel() = SavedWordsViewModel(savedWords, AnkiSender(anki))

    private fun word(form: String) = SavedWordEntity(form, form, emptyList(), 1, "本を読んだ。", "I read a book.", "ja", 1)

    private class FakeSavedWords(loaded: Boolean = true) : SavedWordDao {
        val words = MutableStateFlow<List<SavedWordEntity>>(emptyList())
        private val flow: Flow<List<SavedWordEntity>> = if (loaded) words else emptyFlow()
        override fun savedWords(): Flow<List<SavedWordEntity>> = flow
        override suspend fun save(word: SavedWordEntity) {
            words.value = listOf(word) + words.value.filterNot { it.dictionaryForm == word.dictionaryForm }
        }
        override suspend fun delete(word: SavedWordEntity) {
            words.value = words.value.filterNot { it.dictionaryForm == word.dictionaryForm }
        }
    }

    private class FakeAnkiDroid : AnkiDroid {
        var installed = true
        var permitted = true
        val added = mutableListOf<String>()
        override fun isInstalled() = installed
        override fun hasPermission() = permitted
        override suspend fun decks(): Map<Long, String> = mapOf(1L to "Yomu")
        override suspend fun addDeck(name: String): Long = 1
        override suspend fun noteTypes(): Map<Long, String> = mapOf(2L to "Yomu")
        override suspend fun addNoteType(type: AnkiNoteType, deckId: Long): Long = 2
        override suspend fun firstFieldsInAnki(noteTypeId: Long, firstFields: List<String>) = added.filter { it in firstFields }.toSet()
        override suspend fun addNotes(noteTypeId: Long, deckId: Long, notes: List<List<String>>, tags: Set<String>): Int {
            added += notes.map { it.first() }
            return notes.size
        }
    }
}
