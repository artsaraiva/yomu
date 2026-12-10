package com.yomu.app.ui.home

import com.yomu.app.db.HistoryDao
import com.yomu.app.db.entities.TranslationEntity
import com.yomu.app.translation.MapSharedPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.Mockito

class RecentHistoryTest {
    private val prefs = MapSharedPreferences()
    private val state = MutableStateFlow(HomeUiState())
    private val page = TranslationEntity(
        sourceImagePath = "page.jpg", translatedText = "Hello", sourceLanguage = "ja", targetLanguage = "en",
        bubbleCount = 1, translationTimeMs = 10L
    )

    private fun history(translations: Flow<List<TranslationEntity>>, clearFails: Boolean = false): RecentHistory {
        val dao = Mockito.mock(HistoryDao::class.java) { invocation ->
            when (invocation.method.name) {
                "getAllTranslations" -> translations
                "clearHistory" -> if (clearFails) throw IllegalStateException("disk") else Unit
                else -> Mockito.RETURNS_DEFAULTS.answer(invocation)
            }
        }
        return RecentHistory(dao, prefs, state)
    }

    @Test
    fun `saved pages load, and the first one is remembered`() = runTest {
        history(flowOf(listOf(page))).load()

        assertEquals(listOf(page), state.value.translations)
        assertFalse(state.value.historyLoading)
        assertTrue(state.value.hasRead)
        assertTrue(prefs.getBoolean(RecentHistory.HAS_READ, false))
    }

    @Test
    fun `an empty history loads without marking anything read`() = runTest {
        history(flowOf(emptyList())).load()

        assertFalse(state.value.historyLoading)
        assertFalse(state.value.hasRead)
        assertFalse(prefs.getBoolean(RecentHistory.HAS_READ, false))
    }

    @Test
    fun `a history that can't be read is an error, not an endless load`() = runTest {
        history(flow { throw IllegalStateException("disk") }).load()

        assertTrue(state.value.historyError)
        assertFalse(state.value.historyLoading)
    }

    @Test
    fun `a failed clear says so, and the next clear that works takes the error away`() = runTest {
        history(flowOf(emptyList()), clearFails = true).clear()
        assertTrue(state.value.clearError)

        history(flowOf(emptyList())).clear()
        assertFalse(state.value.clearError)
    }

    @Test
    fun `a retry that fails again shows it is clearing, then the error again`() = runTest {
        val failing = history(flowOf(emptyList()), clearFails = true)
        failing.clear()

        val retry = launch { failing.clear() }
        runCurrent()
        assertTrue(state.value.clearing)
        assertFalse(state.value.clearError)
        // A failure comes back at once, so the busy card stays long enough to be seen and read out.
        advanceTimeBy(RecentHistory.CLEAR_BUSY_MS - 1)
        assertTrue(state.value.clearing)

        retry.join()
        assertFalse(state.value.clearing)
        assertTrue(state.value.clearError)
    }

    @Test
    fun `a retry that works shows it is clearing, then takes the error away`() = runTest {
        history(flowOf(emptyList()), clearFails = true).clear()
        val busy = mutableListOf<Boolean>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { state.collect { busy += it.clearing } }

        history(flowOf(emptyList())).clear()

        assertTrue(true in busy)
        assertFalse(state.value.clearing)
        assertFalse(state.value.clearError)
    }

    @Test
    fun `a clear cancelled while it holds the busy card is not left busy`() = runTest {
        val clearing = launch { history(flowOf(emptyList()), clearFails = true).clear() }
        runCurrent()
        assertTrue(state.value.clearing)

        clearing.cancel()
        clearing.join()

        assertFalse(state.value.clearing)
    }
}
