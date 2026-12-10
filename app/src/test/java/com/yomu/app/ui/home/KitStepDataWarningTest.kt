package com.yomu.app.ui.home

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.yomu.app.db.entities.ModelType
import com.yomu.app.service.SlotDeliverable
import com.yomu.app.translation.FitBudget
import com.yomu.app.translation.LlmModelCatalog
import com.yomu.app.ui.theme.DayPaper
import com.yomu.app.ui.theme.YomuTheme
import com.yomu.core.Constants
import com.yomu.core.RuntimeLimits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The kit step's data-limit warning follows the network, before a download, after one fails (#637) and while one is paused (#658). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h1200dp-xhdpi")
class KitStepDataWarningTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val mb = 1024L * 1024
    private val detector = SlotDeliverable(Constants.BUBBLE_DETECTION_MODEL_ID, "RT-DETR v4-s", 40 * mb, "Apache-2.0")
    private val reader = SlotDeliverable(Constants.HAYAI_OCR_MODEL_ID, "hayai", 100 * mb, "Apache-2.0")
    private val translator = SlotDeliverable(LlmModelCatalog.DEFAULT.id, "Qwen2.5 1.5B Instruct", 900 * mb, "Apache-2.0", multilingual = true)
    private val fresh = HomeUiState(
        deliverables = mapOf(ModelType.DETECTION to listOf(detector), ModelType.OCR to listOf(reader), ModelType.LLM to listOf(translator)),
        chosenIds = mapOf(ModelType.DETECTION to detector.id, ModelType.OCR to reader.id, ModelType.LLM to translator.id),
        fitBudget = FitBudget(8L * 1024 * mb, LlmModelCatalog.DEFAULT_FIT_BUDGET_PERCENT, RuntimeLimits.DEFAULT_CONTEXT_TOKENS)
    )
    private val failed = fresh.copy(setupStarted = true, setupError = true, setupFailedId = translator.id)
    private val warning = "This connection may have a data limit."

    private fun show(initial: HomeUiState, onContinue: () -> Unit = {}): (HomeUiState) -> Unit {
        var state by mutableStateOf(initial)
        compose.setContent { YomuTheme(DayPaper) { KitStep(state, {}, {}, {}, { _, _ -> }, {}, onContinue) } }
        return { state = it }
    }

    private fun warningCount() = compose.onAllNodes(hasText(warning)).fetchSemanticsNodes().size

    @Test
    fun `before the download the warning comes and goes with a metered network`() {
        val update = show(fresh)
        assertEquals(0, warningCount())

        update(fresh.copy(onMeteredNetwork = true))
        compose.onNodeWithText(warning).assertIsDisplayed()

        update(fresh)
        compose.waitForIdle()
        assertEquals(0, warningCount())
    }

    @Test
    fun `a failed download on a metered network warns between the error and Try again`() {
        val update = show(failed)
        assertEquals(0, warningCount())

        update(failed.copy(onMeteredNetwork = true))
        val error = compose.onNodeWithText("Couldn't download. Check your connection and storage.").getUnclippedBoundsInRoot()
        val notice = compose.onNodeWithText(warning).getUnclippedBoundsInRoot()
        val retry = compose.onNodeWithText("Try again").getUnclippedBoundsInRoot()

        assertTrue(error.bottom <= notice.top && notice.bottom <= retry.top)
    }

    @Test
    fun `a download paused on a metered network warns and offers to continue`() {
        var continued = false
        show(fresh.copy(setupStarted = true, setupPause = KitPause.DataLimit, onMeteredNetwork = true)) { continued = true }

        compose.onNodeWithText(warning).assertIsDisplayed()
        compose.onNodeWithText("Paused. It carries on by itself on Wi-Fi.").assertIsDisplayed()
        compose.onNodeWithText("Continue download").performClick()

        assertTrue(continued)
    }

    @Test
    fun `a download paused with no connection waits without a data-limit warning or Continue`() {
        show(fresh.copy(setupStarted = true, setupPause = KitPause.Offline))

        compose.onNodeWithText("No connection. The download carries on by itself once one is back.").assertIsDisplayed()
        assertEquals(0, warningCount())
        assertEquals(0, compose.onAllNodes(hasText("Continue download")).fetchSemanticsNodes().size)
    }
}
