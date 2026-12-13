package com.yomu.app.ui.home

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.yomu.app.db.entities.ModelEntity
import com.yomu.app.db.entities.ModelStatus
import com.yomu.app.db.entities.ModelType
import com.yomu.app.service.ModelSlotSelection
import com.yomu.app.service.PickerGroup
import com.yomu.app.service.SlotDeliverable
import com.yomu.app.translation.TranslatorPick
import com.yomu.app.translation.TranslatorPickerEntry
import com.yomu.app.ui.settings.deliverableStatus
import com.yomu.core.SourceLanguage
import com.yomu.core.TargetLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ReadingChoicesTest {
    private val resources = ApplicationProvider.getApplicationContext<Context>().resources
    private val qwen = SlotDeliverable("qwen", "Qwen2.5 1.5B Instruct", 1L, "Apache-2.0", multilingual = true, sourceLanguages = SourceLanguage.entries.toSet())
    private val cat = SlotDeliverable("cat", "CAT-Translate 1.4B", 1L, "MIT", multilingual = false, sourceLanguages = setOf(SourceLanguage.JAPANESE))
    private val state = HomeUiState(deliverables = mapOf(ModelType.LLM to listOf(qwen, cat)))

    @Test
    fun `the translator row names the selected model and says it runs on this phone`() {
        assertEquals("Qwen2.5 1.5B Instruct · on this phone", state.copy(translationSelectedId = "qwen").translatorRowLabel(resources))
    }

    @Test
    fun `a pending pick names the model that takes over when its download finishes`() {
        assertEquals(
            "Qwen2.5 1.5B Instruct · on this phone · CAT-Translate 1.4B when downloaded",
            state.copy(translationSelectedId = "qwen", translationPendingId = "cat").translatorRowLabel(resources)
        )
    }

    @Test
    fun `an empty translation slot says no model is selected`() {
        assertEquals("No model selected", state.translatorRowLabel(resources))
    }

    @Test
    fun `the phone group lists the downloaded models, one downloading, and the pick waiting to take over`() {
        val hy = SlotDeliverable("hy", "Hy-MT2 1.8B", 1L, "Tencent", multilingual = true)
        val gemma = SlotDeliverable("gemma", "Gemma 4 E2B", 1L, "Gemma", multilingual = false)
        val bonsai = SlotDeliverable("bonsai", "Ternary-Bonsai 4B", 1L, "Apache-2.0", multilingual = false)
        val catalog = state.copy(
            deliverables = mapOf(ModelType.LLM to listOf(qwen, cat, hy, gemma, bonsai)),
            models = listOf(entity("qwen", ModelStatus.READY), entity("hy", ModelStatus.DOWNLOADING), entity("bonsai", ModelStatus.ERROR)),
            translationSelectedId = "qwen",
            translationPendingId = "cat"
        )

        assertEquals(listOf(qwen, cat, hy), catalog.phoneRows())
    }

    @Test
    fun `while a translator's entry is checked the row names it and its group, and no phone row is checked`() {
        val onServer = state.copy(translationSelectedId = "qwen", translatorGroups = listOf(server(checked = "gemma3:4b")))

        assertEquals("gemma3:4b · Your server", onServer.translatorRowLabel(resources))
        assertFalse("the phone model stays selected but doesn't take the page", onServer.checked(qwen))
    }

    @Test
    fun `while the phone translates, its selected model's row is the checked one`() {
        val onPhone = state.copy(translationSelectedId = "qwen", translatorGroups = listOf(server(checked = null)))

        assertTrue(onPhone.checked(qwen))
        assertFalse(onPhone.checked(cat))
        assertEquals("Qwen2.5 1.5B Instruct · on this phone", onPhone.translatorRowLabel(resources))
    }

    @Test
    fun `while a translator's entry is checked every language can be chosen, even with no Multilingual phone model`() {
        val onServer = state.copy(deliverables = mapOf(ModelType.LLM to listOf(cat)), translatorGroups = listOf(server(checked = "gemma3:4b")))

        assertNull(onServer.languageUnavailable(resources, TargetLanguage.FRENCH))
    }

    @Test
    fun `a deliverable's status says whether it is downloaded, in use or taking over`() {
        assertEquals("Not downloaded", deliverableStatus(resources, null, null, selected = false, pending = false))
        assertEquals("Not downloaded · Takes over when downloaded", deliverableStatus(resources, ModelStatus.AVAILABLE, null, selected = false, pending = true))
        assertEquals("Downloading 40% · Takes over when downloaded", deliverableStatus(resources, ModelStatus.DOWNLOADING, 40, selected = false, pending = true))
        assertEquals("Downloaded", deliverableStatus(resources, ModelStatus.READY, null, selected = false, pending = false))
        assertEquals("In use", deliverableStatus(resources, ModelStatus.READY, null, selected = true, pending = false))
        assertEquals("Couldn't download", deliverableStatus(resources, ModelStatus.ERROR, null, selected = false, pending = false))
    }

    @Test
    fun `an English-only model is unavailable with the reason while the language is not English`() {
        val spanish = state.copy(targetLanguage = TargetLanguage.SPANISH)

        assertEquals("Can't write Spanish", spanish.languageBlock(resources, cat))
        assertNull(spanish.languageBlock(resources, qwen))
        assertNull(state.languageBlock(resources, cat))
    }

    @Test
    fun `the language sheet offers only English when no Multilingual model fits`() {
        val englishOnly = state.copy(deliverables = mapOf(ModelType.LLM to listOf(cat)))

        assertEquals(resources.getString(ModelSlotSelection.NO_MULTILINGUAL_FIT), englishOnly.languageUnavailable(resources, TargetLanguage.FRENCH))
        assertNull(englishOnly.languageUnavailable(resources, TargetLanguage.ENGLISH))
        assertNull(state.languageUnavailable(resources, TargetLanguage.FRENCH))
    }

    @Test
    fun `a Japanese-only model reports Can't read Korean when source language is Korean`() {
        val korean = state.copy(sourceLanguage = SourceLanguage.KOREAN)

        assertEquals("Can't read Korean", korean.languageBlock(resources, cat))
        assertNull(korean.languageBlock(resources, qwen))
        assertNull(state.languageBlock(resources, cat))
    }

    @Test
    fun `a model blocked by both source and target reports both reasons`() {
        val koreanSpanish = state.copy(sourceLanguage = SourceLanguage.KOREAN, targetLanguage = TargetLanguage.SPANISH)

        assertEquals("Can't read Korean · Can't write Spanish", koreanSpanish.languageBlock(resources, cat))
        assertNull(koreanSpanish.languageBlock(resources, qwen))
    }

    @Test
    fun `sourceLanguageUnavailable disables Korean only when no eligible phone model fits`() {
        val japaneseOnly = state.copy(deliverables = mapOf(ModelType.LLM to listOf(cat)))
        val onServer = japaneseOnly.copy(translatorGroups = listOf(server(checked = "gemma3:4b")))

        assertEquals("No model for Korean fits this phone", japaneseOnly.sourceLanguageUnavailable(resources, SourceLanguage.KOREAN))
        assertNull(japaneseOnly.sourceLanguageUnavailable(resources, SourceLanguage.JAPANESE))
        assertNull(state.sourceLanguageUnavailable(resources, SourceLanguage.KOREAN))
        assertNull(onServer.sourceLanguageUnavailable(resources, SourceLanguage.KOREAN))
    }

    private fun entity(id: String, status: ModelStatus) =
        ModelEntity(id, id, ModelType.LLM, "$id.gguf", 1L, "", "", status, version = "1", isRequired = false)

    private fun server(checked: String?) = PickerGroup(
        "network", "Your server",
        listOf("gemma3:4b", "qwen2.5:7b").map { name -> TranslatorPickerEntry(name, null, name == checked) { TranslatorPick.Select } }
    )
}
