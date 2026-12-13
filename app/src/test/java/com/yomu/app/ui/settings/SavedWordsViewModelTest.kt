package com.yomu.app.ui.settings

import com.yomu.app.db.SavedWordDao
import com.yomu.app.db.entities.SavedWordEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/** The Saved words screen's list and delete (#716). */
@OptIn(ExperimentalCoroutinesApi::class)
class SavedWordsViewModelTest {
    private val savedWords = FakeSavedWords()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `the list is unknown until the saved words load`() {
        val viewModel = SavedWordsViewModel(FakeSavedWords(loaded = false))

        assertNull(viewModel.words.value)
    }

    @Test
    fun `the list shows the saved words as the store gives them, and follows it`() {
        savedWords.words.value = listOf(word("本"))
        val viewModel = SavedWordsViewModel(savedWords)

        assertEquals(listOf("本"), viewModel.words.value?.map { it.dictionaryForm })

        savedWords.words.value = listOf(word("読む"), word("本"))

        assertEquals(listOf("読む", "本"), viewModel.words.value?.map { it.dictionaryForm })
    }

    @Test
    fun `deleting a word removes it from the store and the list`() {
        savedWords.words.value = listOf(word("読む"), word("本"))
        val viewModel = SavedWordsViewModel(savedWords)

        viewModel.delete(word("本"))

        assertEquals(listOf("読む"), savedWords.words.value.map { it.dictionaryForm })
        assertEquals(listOf("読む"), viewModel.words.value?.map { it.dictionaryForm })
    }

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
}
