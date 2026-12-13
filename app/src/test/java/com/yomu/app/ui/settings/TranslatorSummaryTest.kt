package com.yomu.app.ui.settings

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.yomu.app.db.entities.ModelType
import com.yomu.app.service.SlotDeliverable
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TranslatorSummaryTest {
    private val resources = ApplicationProvider.getApplicationContext<Context>().resources
    private val qwen = SlotDeliverable("qwen", "Qwen2.5 1.5B", 1L, "Apache-2.0", multilingual = true)
    private val gemma = SlotDeliverable("gemma", "Gemma 3 1B", 1L, "Gemma", multilingual = true)
    private val phone = SettingsUiState(deliverables = mapOf(ModelType.LLM to listOf(qwen, gemma)))

    @Test
    fun `the phone's selected model is named with where it runs`() {
        val state = phone.copy(selectedIds = mapOf(ModelType.LLM to "qwen"))

        assertEquals("Qwen2.5 1.5B · on this phone", state.translatorSummary(resources))
    }

    @Test
    fun `a model still downloading is named as the next one`() {
        val state = phone.copy(selectedIds = mapOf(ModelType.LLM to "qwen"), pendingIds = mapOf(ModelType.LLM to "gemma"))

        assertEquals("Qwen2.5 1.5B · on this phone · Gemma 3 1B when downloaded", state.translatorSummary(resources))
    }

    @Test
    fun `with no model chosen the row says so`() {
        assertEquals("No model selected", phone.translatorSummary(resources))
    }

    @Test
    fun `the server's model is named while the server translates`() {
        val state = phone.copy(selectedIds = mapOf(ModelType.LLM to "qwen"), serverModel = "qwen3:8b")

        assertEquals("qwen3:8b · Your server", state.translatorSummary(resources))
    }

    @Test
    fun `another translator is named while it takes the pages, not the phone's model`() {
        val state = phone.copy(selectedIds = mapOf(ModelType.LLM to "qwen"), otherTranslator = "Third")

        assertEquals("Third", state.translatorSummary(resources))
    }
}
