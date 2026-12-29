package com.yomu.app.ui.settings

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.yomu.app.translation.NameGlossaryStore
import com.yomu.app.translation.SourceLanguageStore
import com.yomu.app.ui.theme.DayPaper
import com.yomu.app.ui.theme.YomuTheme
import com.yomu.core.GlossaryEntry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class GlossaryRestorationTest {
    @get:Rule val compose = createComposeRule()

    private val prefs = ApplicationProvider.getApplicationContext<Context>()
        .getSharedPreferences("glossary_restoration_test", Context.MODE_PRIVATE)

    @After
    fun clearGlossary() {
        prefs.edit().clear().apply()
    }

    @Test
    fun aNewNameSurvivesRecreationAndIsOnlyStoredAfterSave() {
        val store = NameGlossaryStore(prefs)
        val restoration = openGlossary(store)
        compose.onNodeWithText("Add name").performClick()
        enterAndRestoreDraft(restoration)

        assertTrue(store.load().isEmpty())
        compose.onNodeWithText("Save").performClick()
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("Save").assertDoesNotExist()
        assertEquals(listOf(GlossaryEntry("次郎", "Jiro")), store.load())
    }

    @Test
    fun savingARestoredRenameReplacesTheOriginalEntry() {
        val store = NameGlossaryStore(prefs).apply { save("太郎", "Taro") }
        val restoration = openGlossary(store)
        compose.onNodeWithText("Taro").performClick()
        enterAndRestoreDraft(restoration)

        compose.onNodeWithText("Save").performClick()
        compose.onNodeWithText("Edit name").assertDoesNotExist()
        assertEquals(listOf(GlossaryEntry("次郎", "Jiro")), store.load())
    }

    @Test
    fun cancellingARestoredRenameDiscardsBothEditsEvenAcrossAnotherRecreation() {
        val store = NameGlossaryStore(prefs).apply { save("太郎", "Taro") }
        val restoration = openGlossary(store)
        compose.onNodeWithText("Taro").performClick()
        enterAndRestoreDraft(restoration)

        compose.onNodeWithText("Cancel").performClick()
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("Edit name").assertDoesNotExist()
        compose.onNodeWithText("Taro").performClick()
        compose.onNodeWithText("Edit name").assertIsDisplayed()
        compose.onNodeWithText("次郎").assertDoesNotExist()
        compose.onNodeWithText("Jiro").assertDoesNotExist()
        assertEquals(listOf(GlossaryEntry("太郎", "Taro")), store.load())
    }

    private fun openGlossary(store: NameGlossaryStore): StateRestorationTester {
        val viewModel = NameGlossaryViewModel(store, SourceLanguageStore(prefs))
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            YomuTheme(DayPaper) { NameGlossarySettings(viewModel, onBack = {}) }
        }
        return restoration
    }

    private fun enterAndRestoreDraft(restoration: StateRestorationTester) {
        compose.onNodeWithText("Original term").performTextReplacement("次郎")
        compose.onNodeWithText("Always translate as").performTextReplacement("Jiro")

        restoration.emulateSavedInstanceStateRestore()

        compose.onNodeWithText("次郎").assertIsDisplayed()
        compose.onNodeWithText("Jiro").assertIsDisplayed()
    }
}
