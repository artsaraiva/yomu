package com.yomu.app.db

import androidx.room.Room
import com.yomu.app.db.entities.SavedWordEntity
import com.yomu.core.learning.DictionaryTag
import com.yomu.core.learning.Sense
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** Saved words' table through Room itself, in memory (#716). */
@RunWith(RobolectricTestRunner::class)
class SavedWordDaoTest {
    private val database = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AppDatabase::class.java)
        .allowMainThreadQueries().build()
    private val savedWords = database.savedWordDao()

    @After
    fun close() = database.close()

    @Test
    fun `a saved word comes back with its reading, senses, entry, sentence and translation`() = runBlocking {
        val word = word("読む", "よむ", savedAt = 1)

        savedWords.save(word)

        assertEquals(listOf(word), savedWords.savedWords().first())
    }

    @Test
    fun `saved words come newest first`() = runBlocking {
        savedWords.save(word("本", "ほん", savedAt = 1))
        savedWords.save(word("読む", "よむ", savedAt = 3))
        savedWords.save(word("猫", "ねこ", savedAt = 2))

        assertEquals(listOf("読む", "猫", "本"), savedWords.savedWords().first().map { it.dictionaryForm })
    }

    @Test
    fun `saving the same form and reading again updates it instead of adding another`() = runBlocking {
        savedWords.save(word("本", "ほん", savedAt = 1))
        savedWords.save(word("読む", "よむ", savedAt = 2))

        savedWords.save(word("本", "ほん", savedAt = 3, sentence = "本がある。"))

        val saved = savedWords.savedWords().first()
        assertEquals(listOf("本", "読む"), saved.map { it.dictionaryForm })
        assertEquals("本がある。", saved.first().sentence)
    }

    @Test
    fun `the same form with another reading is another word`() = runBlocking {
        savedWords.save(word("一人", "ひとり", savedAt = 1))
        savedWords.save(word("一人", "いちにん", savedAt = 2))

        assertEquals(listOf("いちにん", "ひとり"), savedWords.savedWords().first().map { it.reading })
    }

    @Test
    fun `a deleted word is gone and the rest stay`() = runBlocking {
        val book = word("本", "ほん", savedAt = 1)
        savedWords.save(book)
        savedWords.save(word("読む", "よむ", savedAt = 2))

        savedWords.delete(book)

        assertEquals(listOf("読む"), savedWords.savedWords().first().map { it.dictionaryForm })
    }

    private fun word(form: String, reading: String, savedAt: Long, sentence: String = "本を読んだ。") = SavedWordEntity(
        dictionaryForm = form,
        reading = reading,
        senses = listOf(
            Sense(listOf("to read", "to recite"), listOf(DictionaryTag("v5m", "Godan verb with 'mu' ending"))),
            Sense(listOf("to count"), emptyList(), listOf(DictionaryTag("uk", "word usually written using kana alone")), listOf("a note"))
        ),
        entryId = 1467640,
        sentence = sentence,
        translation = "I read a book.",
        sourceLanguage = "ja",
        savedAt = savedAt
    )
}
