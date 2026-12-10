package com.yomu.app.ui.home

import android.content.SharedPreferences
import com.yomu.app.db.HistoryDao
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update

/** Home's saved translations: keeps [state] in step with the history table, and empties it. */
internal class RecentHistory(
    private val historyDao: HistoryDao,
    private val preferences: SharedPreferences,
    private val state: MutableStateFlow<HomeUiState>
) {
    /** Collects until cancelled. The first page ever saved is remembered, so Home keeps its Recent section once history is cleared. */
    suspend fun load() {
        state.update { it.copy(historyLoading = true, historyError = false) }
        historyDao.getAllTranslations()
            .catch { state.update { it.copy(historyLoading = false, historyError = true) } }
            .collect { translations ->
                if (translations.isNotEmpty() && !state.value.hasRead) {
                    preferences.edit().putBoolean(HAS_READ, true).apply()
                }
                state.update {
                    it.copy(translations = translations, hasRead = it.hasRead || translations.isNotEmpty(), historyLoading = false)
                }
            }
    }

    /** Shows a busy card in the error card's place while it runs, so Try again visibly does something even when it fails again (#656). */
    suspend fun clear() {
        state.update { it.copy(clearing = true, clearError = false) }
        val failed = try {
            historyDao.clearHistory()
            false
        } catch (cancelled: CancellationException) {
            state.update { it.copy(clearing = false) }
            throw cancelled
        } catch (_: Exception) {
            true
        }
        try {
            // A failure comes back at once; without the wait the busy card would never be drawn or read out.
            if (failed) delay(CLEAR_BUSY_MS)
        } finally {
            // No confirmation card on success: the emptied list already says it, and the card would follow the reader back to Home.
            state.update { it.copy(clearing = false, clearError = failed) }
        }
    }

    companion object {
        const val HAS_READ = "has_read"
        const val CLEAR_BUSY_MS = 600L
    }
}
