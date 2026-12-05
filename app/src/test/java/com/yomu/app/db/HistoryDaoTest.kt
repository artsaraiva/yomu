package com.yomu.app.db

import androidx.room.Room
import com.yomu.app.db.entities.TranslationEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** Recent's table through Room itself, in memory, for the queries a fake can't check. */
@RunWith(RobolectricTestRunner::class)
class HistoryDaoTest {
    private val database = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AppDatabase::class.java)
        .allowMainThreadQueries().build()
    private val history = database.historyDao()

    private fun page(text: String, bubbles: Int, savedAt: Long) = TranslationEntity(
        sourceImagePath = "", translatedText = text, sourceLanguage = "ja", targetLanguage = "en",
        bubbleCount = bubbles, translationTimeMs = 10L, createdAt = savedAt
    )

    @After
    fun close() = database.close()

    @Test
    fun `pages are found by how many bubbles they have, both ends included`() = runBlocking {
        listOf(2, 4, 5, 6, 8).forEach { history.insertTranslation(page("[0] あ → A", it, savedAt = it.toLong())) }

        assertEquals(listOf(4, 5, 6), history.getTranslationsWithBubbleCounts(4, 6).map { it.bubbleCount }.sorted())
    }

    @Test
    fun `a page saved in place of others leaves them gone and itself the newest`() = runBlocking {
        val first = history.insertTranslation(page("[0] あ → A", 1, savedAt = 1))
        val kept = history.insertTranslation(page("[0] い → I", 1, savedAt = 2))
        val second = history.insertTranslation(page("[0] あ → Ah", 1, savedAt = 3))

        history.replaceTranslations(listOf(first, second), page("[0] あ → Oh", 1, savedAt = 4))

        assertEquals(listOf("[0] あ → Oh", "[0] い → I"), history.getAllTranslations().first().map { it.translatedText })
        assertEquals(kept, history.getAllTranslations().first().last().id)
    }

    @Test
    fun `a page that replaces nothing is simply added`() = runBlocking {
        history.insertTranslation(page("[0] い → I", 1, savedAt = 1))

        history.replaceTranslations(emptyList(), page("[0] あ → A", 1, savedAt = 2))

        assertEquals(2, history.getTranslationCount())
    }

    @Test
    fun `listed pages are deleted and the rest stay`() = runBlocking {
        val gone = history.insertTranslation(page("[0] あ → A", 1, savedAt = 1))
        history.insertTranslation(page("[0] い → I", 1, savedAt = 2))

        history.deleteTranslations(listOf(gone))

        assertEquals(listOf("[0] い → I"), history.getAllTranslations().first().map { it.translatedText })
    }
}
