package com.yomu.app.ui.home

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.yomu.app.db.entities.ModelType
import com.yomu.app.service.SlotDeliverable
import com.yomu.app.translation.FitBudget
import com.yomu.app.translation.LlmModelCatalog
import com.yomu.app.ui.settings.languageLabel
import com.yomu.app.ui.theme.DayPaper
import com.yomu.app.ui.theme.YomuTheme
import com.yomu.core.RuntimeLimits
import com.yomu.core.SourceLanguage
import com.yomu.core.TargetLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h1200dp-xhdpi")
class SetupLanguageStepTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val qwen = SlotDeliverable(
        LlmModelCatalog.DEFAULT.id, "Qwen2.5 1.5B Instruct", 900L * 1024 * 1024, "Apache-2.0",
        multilingual = true, sourceLanguages = SourceLanguage.entries.toSet()
    )
    private val initial = HomeUiState(
        deliverables = mapOf(ModelType.LLM to listOf(qwen)),
        fitBudget = FitBudget(8L * 1024 * 1024 * 1024, LlmModelCatalog.DEFAULT_FIT_BUDGET_PERCENT, RuntimeLimits.DEFAULT_CONTEXT_TOKENS)
    )

    @Test
    fun `Setup stays three steps and LanguageStep shows Read from above Translate into with Japanese preselected`() {
        assertEquals(3, SetupStepId.entries.size)
        var state by mutableStateOf(initial)
        var confirmed = false

        compose.setContent {
            YomuTheme(DayPaper) {
                LanguageStep(
                    state = state,
                    onChooseSource = { state = state.copy(setupSourceLanguage = it) },
                    onChooseTarget = { state = state.copy(setupLanguage = it) },
                    onConfirm = { confirmed = true }
                )
            }
        }

        val readFrom = compose.onNodeWithText("Read from").getUnclippedBoundsInRoot()
        val translateInto = compose.onNodeWithText("Translate into").getUnclippedBoundsInRoot()
        assertTrue(readFrom.bottom <= translateInto.top)
        compose.onNodeWithText("Japanese").assertIsSelected()
        compose.onNodeWithText("English").assertIsSelected()

        compose.onNodeWithText("Korean").performClick()
        assertEquals(SourceLanguage.KOREAN, state.setupSourceLanguage)
        compose.onNodeWithText("Chinese").performClick()
        assertEquals(SourceLanguage.CHINESE, state.setupSourceLanguage)
        compose.onNodeWithText("Spanish").performClick()
        assertEquals(TargetLanguage.SPANISH, state.setupLanguage)

        compose.onNodeWithText("Continue").performClick()
        assertTrue(confirmed)
    }

    @Test
    fun `DoneStep summary displays both setup source and target languages`() {
        compose.setContent {
            YomuTheme(DayPaper) {
                DoneStep("Language", languageLabel(SourceLanguage.KOREAN, TargetLanguage.ENGLISH))
            }
        }

        compose.onNodeWithText("Language").assertIsDisplayed()
        compose.onNodeWithText("Korean → English").assertIsDisplayed()
    }
}
