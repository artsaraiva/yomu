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
import com.yomu.app.db.entities.ModelEntity
import com.yomu.app.db.entities.ModelStatus
import com.yomu.app.db.entities.ModelType
import com.yomu.app.service.PickerGroup
import com.yomu.app.translation.TranslatorPick
import com.yomu.app.translation.TranslatorPickerEntry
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
    fun `a translator choice separates its name from the explanation and keeps both tappable`() {
        val entries = listOf("First", "Second").map { TranslatorPickerEntry(it, "About $it", false) { TranslatorPick.Select } }
        val group = PickerGroup("server", "Server", entries)
        val ready = ModelEntity("reader", "Reader", ModelType.OCR, "reader.bin", 1L, "", "", ModelStatus.READY, version = "1", isRequired = true)
        val state = initial.copy(
            setupTranslatorId = group.translatorId, translatorGroups = listOf(group), models = listOf(ready),
            chosenIds = mapOf(ModelType.OCR to ready.id),
            deliverables = mapOf(ModelType.OCR to listOf(SlotDeliverable(ready.id, ready.name, 1L, "MIT")))
        )
        var picked: TranslatorPickerEntry? = null
        compose.setContent {
            YomuTheme { KitStep(state, {}, {}, {}, { _, entry -> picked = entry }, {}, {}) }
        }

        val title = compose.onNodeWithText("First", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val detail = compose.onNodeWithText("About First", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue(title.bottom <= detail.top)
        compose.onNodeWithText("About First").performClick()
        assertEquals(entries.first(), picked)
    }

    @Test
    @Config(qualifiers = "w412dp-h800dp-xhdpi")
    fun `paired target choices leave room to continue on a phone`() {
        compose.setContent { YomuTheme { LanguageStep(initial, {}, {}, {}) } }
        val english = compose.onNodeWithText("English").getUnclippedBoundsInRoot()
        val portuguese = compose.onNodeWithText("Brazilian Portuguese").getUnclippedBoundsInRoot()
        assertTrue(english.right <= portuguese.left && english.top < portuguese.bottom && portuguese.top < english.bottom)
        compose.onNodeWithText("Continue").assertIsDisplayed()
    }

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
