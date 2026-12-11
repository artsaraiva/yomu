package com.yomu.app.service

import com.yomu.app.db.HistoryDao
import com.yomu.app.db.TranslationSessionDao
import com.yomu.app.db.entities.TranslationEntity
import com.yomu.app.db.entities.TranslationSessionEntity
import com.yomu.app.translation.MapSharedPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class SessionManagerTest {

    private val sessions = FakeSessionDao()
    private val recent = FakeHistoryDao()
    private val saveToRecent = SaveToRecentStore(MapSharedPreferences())
    private val manager = SessionManager(sessions, recent, saveToRecent)

    @Test
    fun `with saving on, a finished page is saved to Recent`() = runTest {
        finishPage("[0] こんにちは → Hello", bubbles = 1)

        val session = sessions.rows.single()
        assertEquals(
            TranslationEntity(
                id = 1,
                sessionId = session.id,
                sourceImagePath = "",
                translatedText = "[0] こんにちは → Hello",
                sourceLanguage = "ja",
                targetLanguage = "en",
                bubbleCount = 1,
                translationTimeMs = 900,
                createdAt = 0
            ),
            recent.rows.single().copy(createdAt = 0)
        )
        assertEquals("manual", session.sourceApp)
        assertEquals(1, session.bubbleCount)
    }

    @Test
    fun `pages finished one after another are saved in the same session`() = runTest {
        finishPage("[0] こんにちは → Hello", bubbles = 1)
        finishPage("[0] はい → Yes\n[1] いいえ → No", bubbles = 2)

        val session = sessions.rows.single()
        assertEquals(listOf(session.id, session.id), recent.rows.map { it.sessionId })
        assertEquals(3, session.bubbleCount)
    }

    @Test
    fun `with saving off, a finished page creates no session and saves nothing`() = runTest {
        saveToRecent.save(false)

        finishPage("[0] こんにちは → Hello", bubbles = 1)

        assertEquals(emptyList<TranslationSessionEntity>(), sessions.rows)
        assertEquals(emptyList<TranslationEntity>(), recent.rows)
    }

    @Test
    fun `turning saving off leaves the pages already in Recent and their session untouched`() = runTest {
        finishPage("[0] こんにちは → Hello", bubbles = 1)
        val savedPages = recent.rows.toList()
        val savedSessions = sessions.rows.toList()

        saveToRecent.save(false)
        finishPage("[0] はい → Yes", bubbles = 1)

        assertEquals(savedPages, recent.rows)
        assertEquals(savedSessions, sessions.rows)
    }

    @Test
    fun `translating the same region again leaves one page, with the latest translation`() = runTest {
        finishPage("[0] こんにちは → Hello\n[1] またね → See you", bubbles = 2)
        finishPage("[4] こんにちは → Hi there\n[5] またね → Later", bubbles = 2)

        assertEquals(listOf("[4] こんにちは → Hi there\n[5] またね → Later"), recent.rows.map { it.translatedText })
    }

    @Test
    fun `a box that reads fewer bubbles than the page before it leaves that page whole`() = runTest {
        finishPage("[0] あ → A\n[1] い → I\n[2] う → U\n[3] え → E\n[4] お → O", bubbles = 5)
        finishPage("[5] あ → Ah\n[6] い → Eh\n[7] う → Oo\n[8] え → Hey", bubbles = 4)

        assertEquals(2, recent.rows.size)
    }

    @Test
    fun `a region that reads different Japanese is kept beside the first`() = runTest {
        finishPage("[0] こんにちは → Hello", bubbles = 1)
        finishPage("[0] こんばんは → Good evening", bubbles = 1)
        finishPage("[0] こんにちは → Hello\n[1] またね → See you", bubbles = 2)

        assertEquals(3, recent.rows.size)
    }

    @Test
    fun `the same Japanese read in a later reading session is kept beside the first`() = runTest {
        finishPage("[0] えっ!? → Huh!?", bubbles = 1)
        sessions.endAll()

        finishPage("[0] えっ!? → What!?", bubbles = 1)

        assertEquals(listOf("[0] えっ!? → Huh!?", "[0] えっ!? → What!?"), recent.rows.map { it.translatedText })
    }

    @Test
    fun `the same Japanese read into another language is kept beside the first`() = runTest {
        finishPage("[0] えっ!? → Huh!?", bubbles = 1)
        finishPage("[0] えっ!? → Hã!?", bubbles = 1, language = "pt-BR")

        assertEquals(listOf("en", "pt-BR"), recent.rows.map { it.targetLanguage })
    }

    @Test
    fun `a Korean page stores its source language code and rereads replace it`() = runTest {
        finishPage("[0] 안녕 → Hi", bubbles = 1, source = "ko")
        assertEquals("ko", recent.rows.single().sourceLanguage)

        finishPage("[0] 안녕 → Hello", bubbles = 1, source = "ko")
        assertEquals(listOf("[0] 안녕 → Hello"), recent.rows.map { it.translatedText })
        assertEquals(listOf("ko"), recent.rows.map { it.sourceLanguage })
    }

    @Test
    fun `the same text read under another source language is kept beside the first`() = runTest {
        finishPage("[0] ?! → Huh?", bubbles = 1, source = "ja")
        finishPage("[0] ?! → What?", bubbles = 1, source = "ko")

        assertEquals(listOf("ja", "ko"), recent.rows.map { it.sourceLanguage })
    }

    @Test
    fun `an interjection read again after another page keeps its first page`() = runTest {
        finishPage("[0] えっ!? → Huh!?", bubbles = 1)
        finishPage("[0] こんにちは → Hello", bubbles = 1)
        finishPage("[0] えっ!? → What!?", bubbles = 1)

        assertEquals(3, recent.rows.size)
    }

    @Test
    fun `with saving off, translating a region again leaves its saved page as it was`() = runTest {
        finishPage("[0] こんにちは → Hello", bubbles = 1)
        val saved = recent.rows.toList()

        saveToRecent.save(false)
        finishPage("[0] こんにちは → Hi there", bubbles = 1)

        assertEquals(saved, recent.rows)
    }

    private suspend fun finishPage(
        text: String,
        bubbles: Int,
        language: String = "en",
        source: String = "ja"
    ) = manager.savePage(
        sourceApp = "manual",
        sourceImagePath = "",
        translatedText = text,
        sourceLanguage = source,
        targetLanguage = language,
        bubbleCount = bubbles,
        translationTimeMs = 900
    )
}

/** Keeps sessions in a list, with the queries' meaning: the newest active session is the active one. */
private class FakeSessionDao : TranslationSessionDao {
    val rows = mutableListOf<TranslationSessionEntity>()

    override suspend fun getActiveSession() = rows.filter { it.isActive }.maxByOrNull { it.lastTranslatedAt }

    override suspend fun insertSession(session: TranslationSessionEntity): Long {
        val id = rows.size + 1L
        rows += session.copy(id = id)
        return id
    }

    override suspend fun updateSessionTimestamp(id: Long, timestamp: Long) = change(id) { it.copy(lastTranslatedAt = timestamp) }

    override suspend fun incrementBubbleCount(id: Long, count: Int) = change(id) { it.copy(bubbleCount = it.bubbleCount + count) }

    override suspend fun closeSession(id: Long) = change(id) { it.copy(isActive = false) }

    /** Ends every reading session, as five minutes without a page does. */
    fun endAll() = rows.replaceAll { it.copy(isActive = false) }

    override suspend fun closeStaleSessions(timeoutMs: Long) {
        val now = System.currentTimeMillis()
        rows.replaceAll { if (it.isActive && now - it.lastTranslatedAt > timeoutMs) it.copy(isActive = false) else it }
    }

    private fun change(id: Long, update: (TranslationSessionEntity) -> TranslationSessionEntity) =
        rows.replaceAll { if (it.id == id) update(it) else it }
}

/** Keeps Recent's pages in a list. */
private class FakeHistoryDao : HistoryDao {
    val rows = mutableListOf<TranslationEntity>()
    private var lastId = 0L

    override fun getAllTranslations(): Flow<List<TranslationEntity>> = flowOf(rows.sortedByDescending { it.createdAt })

    override suspend fun getTranslationById(id: Long) = rows.firstOrNull { it.id == id }

    override suspend fun getLatestTranslation(sessionId: Long) =
        rows.filter { it.sessionId == sessionId }.maxWithOrNull(compareBy({ it.createdAt }, { it.id }))

    override suspend fun insertTranslation(translation: TranslationEntity): Long {
        rows += translation.copy(id = ++lastId)
        return lastId
    }

    override suspend fun deleteTranslation(translation: TranslationEntity) {
        rows.removeAll { it.id == translation.id }
    }

    override suspend fun clearHistory() = rows.clear()

    override suspend fun getTranslationCount() = rows.size

    override fun getTranslationCountSince(startTimeMs: Long): Flow<Int> = flowOf(rows.count { it.createdAt >= startTimeMs })
}
