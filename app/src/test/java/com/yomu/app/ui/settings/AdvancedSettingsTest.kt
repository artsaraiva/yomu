package com.yomu.app.ui.settings

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.yomu.app.db.entities.ModelEntity
import com.yomu.app.service.ModelManager
import com.yomu.app.service.ModelSlotSelection
import com.yomu.app.service.ReadingModelSelection
import com.yomu.app.service.RecommendedSetup
import com.yomu.app.service.TranslatorChoice
import com.yomu.app.translation.MapSharedPreferences
import com.yomu.app.translation.ReadingDirectionStore
import com.yomu.app.translation.ServerSettingsStore
import com.yomu.app.translation.SourceLanguageStore
import com.yomu.app.translation.TargetLanguageStore
import com.yomu.app.translation.TranslationModelSelection
import com.yomu.app.ui.theme.DayPaper
import com.yomu.app.ui.theme.YomuTheme
import com.yomu.core.ReadingDirectionPreference
import com.yomu.ml.LlamaTranslationBridge
import com.yomu.pipeline.TranslationPipeline
import com.yomu.pipeline.bubble.BubbleDetector
import com.yomu.pipeline.context.ContextAssembler
import com.yomu.pipeline.ocr.OcrEngine
import com.yomu.pipeline.translation.TranslationEngine
import com.yomu.pipeline.typesetting.Typesetter
import java.io.File
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h1200dp-xhdpi")
class AdvancedSettingsTest {
    @get:Rule val compose = createComposeRule()

    private fun newViewModel(prefs: MapSharedPreferences): SettingsViewModel {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val models = Mockito.mock(ModelManager::class.java) { invocation ->
            when (invocation.method.name) {
                "deviceTotalMemBytes" -> 8L * 1024 * 1024 * 1024
                "getAllModels" -> emptyFlow<List<ModelEntity>>()
                else -> Mockito.RETURNS_DEFAULTS.answer(invocation)
            }
        }
        val translation = TranslationModelSelection(Mockito.mock(LlamaTranslationBridge::class.java), prefs, File("models"))
        val pipeline = TranslationPipeline(
            Mockito.mock(BubbleDetector::class.java),
            Mockito.mock(OcrEngine::class.java),
            ContextAssembler(),
            TranslationEngine(translation::current, translation::close),
            Mockito.mock(Typesetter::class.java)
        )
        val slots = ModelSlotSelection(
            translation,
            ReadingModelSelection(prefs),
            pipeline,
            models,
            TargetLanguageStore(prefs),
            SourceLanguageStore(prefs)
        )
        val server = Mockito.mock(ServerSettingsStore::class.java)
        val translatorChoice = TranslatorChoice(translation, server, slots)
        val recommended = RecommendedSetup(slots, translation, models)
        return SettingsViewModel(context, prefs, translation, slots, models, pipeline, translatorChoice, recommended)
    }

    @Test
    fun `AdvancedSettings shows Reading direction defaulting to Auto and persists taps`() {
        val prefs = MapSharedPreferences()
        val viewModel = newViewModel(prefs)

        compose.setContent {
            YomuTheme(DayPaper) {
                AdvancedSettings(viewModel, onBack = {})
            }
        }

        compose.onNodeWithText("Reading direction").assertIsDisplayed()
        compose.onNodeWithText("Auto (by language)").assertIsDisplayed().assertIsSelected()
        compose.onNodeWithText("Right to left").assertIsDisplayed()
        compose.onNodeWithText("Left to right").assertIsDisplayed()
        compose.onNodeWithText("Traditional Chinese", substring = true).assertIsDisplayed()

        compose.onNodeWithText("Right to left").performClick()
        compose.onNodeWithText("Right to left").assertIsSelected()
        assertEquals(ReadingDirectionPreference.RIGHT_TO_LEFT, ReadingDirectionStore(prefs).load())
        assertEquals(ReadingDirectionPreference.RIGHT_TO_LEFT, viewModel.uiState.value.readingDirection)

        compose.onNodeWithText("Left to right").performClick()
        compose.onNodeWithText("Left to right").assertIsSelected()
        assertEquals(ReadingDirectionPreference.LEFT_TO_RIGHT, ReadingDirectionStore(prefs).load())
        assertEquals(ReadingDirectionPreference.LEFT_TO_RIGHT, viewModel.uiState.value.readingDirection)
    }

    @Test
    fun `AdvancedSettings reflects a previously saved reading direction override`() {
        val prefs = MapSharedPreferences()
        ReadingDirectionStore(prefs).save(ReadingDirectionPreference.RIGHT_TO_LEFT)
        val viewModel = newViewModel(prefs)

        compose.setContent {
            YomuTheme(DayPaper) {
                AdvancedSettings(viewModel, onBack = {})
            }
        }

        compose.onNodeWithText("Right to left").assertIsSelected()
    }
}
