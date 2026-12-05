package com.yomu.app.db

import androidx.room.Room
import com.yomu.app.db.entities.TranslationEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

    private fun page(text: String, savedAt: Long, session: Long = 1) = TranslationEntity(
        sessionId = session, sourceImagePath = "", translatedText = text, sourceLanguage = "ja", targetLanguage = "en",
        bubbleCount = 1, translationTimeMs = 10L, createdAt = savedAt
    )

    @After
    fun close() = database.close()

    @Test
    fun `the latest page is the one saved last in that reading session`() = runBlocking {
        history.insertTranslation(page("[0] あ → A", savedAt = 1))
        history.insertTranslation(page("[0] い → I", savedAt = 2))
        history.insertTranslation(page("[0] う → U", savedAt = 3, session = 2))

        assertEquals("[0] い → I", history.getLatestTranslation(1)?.translatedText)
        assertNull(history.getLatestTranslation(3))
    }

    @Test
    fun `of two pages saved in the same millisecond, the latest is the one saved second`() = runBlocking {
        history.insertTranslation(page("[0] あ → A", savedAt = 1))
        history.insertTranslation(page("[0] い → I", savedAt = 1))

        assertEquals("[0] い → I", history.getLatestTranslation(1)?.translatedText)
    }

    @Test
    fun `a page saved in place of another leaves it gone and the rest as they were`() = runBlocking {
        history.insertTranslation(page("[0] い → I", savedAt = 1))
        val first = history.insertTranslation(page("[0] あ → A", savedAt = 2))

        history.replaceTranslation(history.getTranslationById(first), page("[0] あ → Ah", savedAt = 3))

        assertEquals(listOf("[0] あ → Ah", "[0] い → I"), history.getAllTranslations().first().map { it.translatedText })
    }

    @Test
    fun `a page that replaces nothing is simply added`() = runBlocking {
        history.insertTranslation(page("[0] い → I", savedAt = 1))

        history.replaceTranslation(null, page("[0] あ → A", savedAt = 2))

        assertEquals(2, history.getTranslationCount())
    }
}
