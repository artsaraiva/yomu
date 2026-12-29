package com.yomu.app.ui.settings

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.MutableState
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.yomu.app.translation.MapSharedPreferences
import com.yomu.app.translation.NameGlossaryStore
import com.yomu.app.translation.SourceLanguageStore
import com.yomu.app.ui.navigation.GlossarySection
import com.yomu.app.ui.theme.DayPaper
import com.yomu.app.ui.theme.YomuTheme
import com.yomu.core.SourceLanguage
import org.junit.Assert.assertEquals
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
        val tip = ApplicationProvider.getApplicationContext<Context>().getString(requireNotNull(glossaryTermTip(SourceLanguage.KOREAN)))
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

    @Test
    fun `NameGlossarySettings renders registered glossary sections`() {
        val prefs = MapSharedPreferences()
        val viewModel = NameGlossaryViewModel(NameGlossaryStore(prefs), SourceLanguageStore(prefs))
        val section = GlossarySection { Text("Suggested names section") }

        compose.setContent {
            YomuTheme(DayPaper) {
                NameGlossarySettings(viewModel, onBack = {}, sections = setOf(section))
            }
        }

        compose.onNodeWithText("Suggested names section").assertIsDisplayed()
    }

    @Test
    fun `NameGlossarySettings refreshes entries when a registered section notifies of a change`() {
        val prefs = MapSharedPreferences()
        val store = NameGlossaryStore(prefs)
        val viewModel = NameGlossaryViewModel(store, SourceLanguageStore(prefs))
        val section = GlossarySection { onChanged ->
            Button(onClick = {
                store.save("太郎", "Taro")
                onChanged()
            }) { Text("Add suggested") }
        }

        compose.setContent {
            YomuTheme(DayPaper) {
                NameGlossarySettings(viewModel, onBack = {}, sections = setOf(section))
            }
        }

        compose.onNodeWithText("Add suggested").performClick()
        compose.onNodeWithText("Taro").assertIsDisplayed()
    }

    @Test
    fun `a pending new name survives recreation until dismissed`() {
        checkDraftRestoration(GlossaryDraft(null, "次郎", "Jiro"))
    }

    @Test
    fun `a pending rename keeps the original term and both edits across recreation`() {
        checkDraftRestoration(GlossaryDraft("太郎", "次郎", "Jiro"))
    }

    private fun checkDraftRestoration(draft: GlossaryDraft) {
        lateinit var editor: MutableState<GlossaryDraft?>
        val restoration = StateRestorationTester(compose)
        restoration.setContent { editor = rememberGlossaryEditor() }
        compose.runOnIdle { editor.value = draft }

        restoration.emulateSavedInstanceStateRestore()

        compose.runOnIdle {
            assertEquals(draft, editor.value)
            editor.value = null
        }
        restoration.emulateSavedInstanceStateRestore()
        compose.runOnIdle { assertNull(editor.value) }
    }
}
