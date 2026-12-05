package com.yomu.app.service

import com.yomu.app.db.HistoryDao
import com.yomu.app.db.TranslationSessionDao
import com.yomu.app.db.entities.TranslationEntity
import com.yomu.app.db.entities.TranslationSessionEntity
import com.yomu.app.ui.home.sameRegion
import com.yomu.app.ui.home.sameRegionBubbleCounts
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SessionManager @Inject constructor(
    private val sessionDao: TranslationSessionDao,
    private val historyDao: HistoryDao,
    private val saveToRecent: SaveToRecentStore
) {
    companion object {
        private const val SESSION_TIMEOUT_MS = 5 * 60 * 1000L
    }

    private suspend fun getOrCreateSession(sourceApp: String): TranslationSessionEntity {
        sessionDao.closeStaleSessions(SESSION_TIMEOUT_MS)
        val active = sessionDao.getActiveSession()
        if (active != null && active.sourceApp == sourceApp) {
            return active
        }
        if (active != null) {
            sessionDao.closeSession(active.id)
        }
        val newSession = TranslationSessionEntity(sourceApp = sourceApp)
        val id = sessionDao.insertSession(newSession)
        return sessionDao.getActiveSession() ?: TranslationSessionEntity(
            id = id,
            sourceApp = sourceApp
        )
    }

    /**
     * Saves a finished page to Recent, in the reading session for [sourceApp], opening one if none is active.
     * The one place that decides whether a page is saved (#454): while Save pages to Recent is off, it writes
     * nothing, neither page nor session, and leaves the pages already saved as they are. A page of a region saved
     * before takes the place of its earlier pages, so Recent keeps one page per region, its latest (#628).
     */
    suspend fun savePage(
        sourceApp: String,
        sourceImagePath: String,
        translatedText: String,
        sourceLanguage: String,
        targetLanguage: String,
        bubbleCount: Int,
        translationTimeMs: Long
    ) {
        if (!saveToRecent.load()) return
        val sessionId = getOrCreateSession(sourceApp).id
        val entity = TranslationEntity(
            sessionId = sessionId,
            sourceImagePath = sourceImagePath,
            translatedText = translatedText,
            sourceLanguage = sourceLanguage,
            targetLanguage = targetLanguage,
            bubbleCount = bubbleCount,
            translationTimeMs = translationTimeMs
        )
        val counts = sameRegionBubbleCounts(bubbleCount)
        val replaced = historyDao.getTranslationsWithBubbleCounts(counts.first, counts.last)
            .filter { sameRegion(it.translatedText, translatedText) }
        historyDao.replaceTranslations(replaced.map { it.id }, entity)
        sessionDao.updateSessionTimestamp(sessionId, System.currentTimeMillis())
        sessionDao.incrementBubbleCount(sessionId, bubbleCount)
    }
}
