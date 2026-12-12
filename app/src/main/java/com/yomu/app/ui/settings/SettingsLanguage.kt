package com.yomu.app.ui.settings

import com.yomu.app.db.entities.ModelType
import com.yomu.app.service.LanguageSwitch
import com.yomu.app.service.ModelSlotSelection
import com.yomu.core.SourceLanguage
import com.yomu.core.TargetLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** Settings' target and source language switching, including model-switch offers (#338, ADR-0027). */
internal class SettingsLanguage(
    private val slotSelection: ModelSlotSelection,
    private val state: MutableStateFlow<SettingsUiState>,
    private val withSlots: (SettingsUiState) -> SettingsUiState,
    private val downloadModel: (String) -> Unit
) {
    suspend fun setTarget(language: TargetLanguage) {
        val switch = slotSelection.switchLanguage(language)
        state.update { withSlots(it.copy(languageOffer = switch as? LanguageSwitch.Offer)) }
    }

    suspend fun acceptTargetOffer() {
        val offer = state.value.languageOffer ?: return
        state.update { it.copy(languageOffer = null) }
        if (!slotSelection.accept(offer, state.value.deviceTotalMemBytes)) return
        state.update(withSlots)
        if (slotSelection.pendingId(ModelType.LLM) == offer.model.id) downloadModel(offer.model.id)
    }

    fun declineTargetOffer() = state.update { it.copy(languageOffer = null) }

    suspend fun setSource(source: SourceLanguage) {
        val switch = slotSelection.switchSourceLanguage(source)
        state.update { withSlots(it.copy(sourceLanguageOffer = switch as? LanguageSwitch.SourceOffer)) }
    }

    suspend fun acceptSourceOffer() {
        val offer = state.value.sourceLanguageOffer ?: return
        state.update { it.copy(sourceLanguageOffer = null) }
        if (!slotSelection.accept(offer, state.value.deviceTotalMemBytes)) return
        state.update(withSlots)
        val llmId = offer.model?.id
        if (llmId != null && slotSelection.pendingId(ModelType.LLM) == llmId) downloadModel(llmId)
    }

    fun dismissSourceOffer() = state.update { it.copy(sourceLanguageOffer = null) }
}
