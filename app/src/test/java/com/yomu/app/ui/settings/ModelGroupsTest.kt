package com.yomu.app.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.yomu.app.db.entities.ModelEntity
import com.yomu.app.db.entities.ModelStatus
import com.yomu.app.db.entities.ModelType
import com.yomu.app.service.slotDeliverables
import com.yomu.app.ui.theme.YomuTheme
import com.yomu.core.Constants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ModelGroupsTest {
    @get:Rule val compose = createComposeRule()

    private val index = Constants.INDEX_TRANSLATE_2B_MODEL_ID
    private val qwen = Constants.QWEN25_15B_MODEL_ID
    private val cat = Constants.CAT_TRANSLATION_MODEL_ID
    private val gemma = Constants.GEMMA4_E2B_MODEL_ID
    private val hy = Constants.HY_MT2_18B_MODEL_ID
    private val models = slotDeliverables(ModelType.LLM).associateBy { it.id }

    private fun show(ids: List<String>, installed: Set<String> = emptySet(), downloading: Map<String, Int> = emptyMap(), cancel: (String) -> Unit = {}) {
        val state = SettingsUiState(
            deliverables = mapOf(ModelType.LLM to ids.map(models::getValue)),
            models = installed.map { ModelEntity(it, it, ModelType.LLM, "file.gguf", 1L, "", "", ModelStatus.READY, version = "1", isRequired = false) },
            downloads = downloading,
            deviceTotalMemBytes = 16L * 1024 * 1024 * 1024,
            showAllModels = true
        )
        compose.setContent {
            YomuTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    PhoneModelList(state, {}, cancel, {}, {}, {})
                }
            }
        }
    }

    private fun top(text: String) = compose.onNodeWithText(text, useUnmergedTree = true).getUnclippedBoundsInRoot().top

    @Test
    fun `Index leads the translation specialists even with general and specialist models installed`() {
        show(listOf(qwen, gemma, cat, hy, index), installed = setOf(qwen, cat))

        val manga = top("For manga translation")
        val general = top("General models")
        val first = top(models.getValue(index).name)
        assertTrue(manga < first && first < general)
        for (id in listOf(cat, hy)) {
            val position = top(models.getValue(id).name)
            assertTrue(first < position && position < general)
        }
        for (id in listOf(qwen, gemma)) assertTrue(general < top(models.getValue(id).name))
    }

    @Test
    fun `an empty group is hidden and the remaining download can be cancelled`() {
        var cancelled: String? = null
        show(listOf(index), downloading = mapOf(index to 32)) { cancelled = it }

        compose.onNodeWithText("For manga translation").assertExists()
        compose.onNodeWithText("General models").assertDoesNotExist()
        compose.onNodeWithText("Cancel").performScrollTo().performClick()
        assertEquals(index, cancelled)
    }
}
