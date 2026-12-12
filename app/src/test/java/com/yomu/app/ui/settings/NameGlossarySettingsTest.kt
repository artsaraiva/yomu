package com.yomu.app.ui.settings

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.yomu.app.translation.MapSharedPreferences
import com.yomu.app.translation.NameGlossaryStore
import com.yomu.app.translation.SourceLanguageStore
import com.yomu.app.ui.theme.DayPaper
import com.yomu.app.ui.theme.YomuTheme
import com.yomu.core.SourceLanguage
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h1200dp-xhdpi")
class NameGlossarySettingsTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `glossaryTermTip shows Korean base-name tip only for Korean`() {
        assertNull(glossaryTermTip(SourceLanguage.JAPANESE))
        val tip = requireNotNull(glossaryTermTip(SourceLanguage.KOREAN))
        assertTrue(tip.contains("철수"))
        assertTrue(tip.contains("철수가"))
    }

    @Test
    fun `GlossaryEntryFields labels the term field Original term and omits Korean tip for Japanese`() {
        compose.setContent {
            YomuTheme(DayPaper) {
                GlossaryEntryFields("", {}, "", {}, SourceLanguage.JAPANESE)
            }
        }

        compose.onNodeWithText("Original term").assertIsDisplayed()
        compose.onNodeWithText("Japanese").assertDoesNotExist()
        compose.onNodeWithText("철수", substring = true).assertDoesNotExist()
    }

    @Test
    fun `GlossaryEntryFields shows Korean base-name tip when Korean is selected`() {
        compose.setContent {
            YomuTheme(DayPaper) {
                GlossaryEntryFields("", {}, "", {}, SourceLanguage.KOREAN)
            }
        }

        compose.onNodeWithText("Original term").assertIsDisplayed()
        compose.onNodeWithText("철수", substring = true).assertIsDisplayed()
    }

    @Test
    fun `NameGlossarySettings shows Korean base-name tip when Korean is selected`() {
        val prefs = MapSharedPreferences()
        val sourceLanguages = SourceLanguageStore(prefs).apply { save(SourceLanguage.KOREAN) }
        val viewModel = NameGlossaryViewModel(NameGlossaryStore(prefs), sourceLanguages)

        compose.setContent {
            YomuTheme(DayPaper) {
                NameGlossarySettings(viewModel, onBack = {})
            }
        }

        compose.onNodeWithText("철수", substring = true).assertIsDisplayed()
    }
}
