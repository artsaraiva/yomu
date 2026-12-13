package com.yomu.app.ui.settings

import android.content.res.Resources
import com.yomu.app.R
import com.yomu.app.detection.DetectionThresholdStore
import com.yomu.app.db.entities.ModelEntity
import com.yomu.app.db.entities.ModelType
import com.yomu.app.service.LanguageSwitch
import com.yomu.app.service.ModelSlotSelection
import com.yomu.app.service.PageRecallStore
import com.yomu.app.service.Recommendation
import com.yomu.app.service.SlotDeliverable
import com.yomu.app.service.SwitchReason
import com.yomu.app.service.shortList
import com.yomu.app.translation.FitBudget
import com.yomu.app.translation.FitGrade
import com.yomu.app.translation.LlmModelCatalog
import com.yomu.app.translation.ResourceLimit
import com.yomu.app.translation.Translator
import com.yomu.app.translation.TranslatorPick
import com.yomu.core.Constants
import com.yomu.core.GenerationBound
import com.yomu.core.GenerationParams
import com.yomu.core.ReadingDirectionPreference
import com.yomu.core.SourceLanguage
import com.yomu.core.TargetLanguage

data class SettingsUiState(
    val sourceLanguage: SourceLanguage = SourceLanguage.JAPANESE,
    /** Source language waiting on an accepted download offer, or null when none is pending (ADR-0027). */
    val pendingSourceLanguage: SourceLanguage? = null,
    val targetLanguage: TargetLanguage = TargetLanguage.ENGLISH,
    val onMeteredNetwork: Boolean = false,
    /** The model switch a language choice is waiting on the reader to accept or decline (#338), or null. */
    val languageOffer: LanguageSwitch.Offer? = null,
    /** The model switch a source language choice is waiting on the reader to accept or dismiss (ADR-0027), or null. */
    val sourceLanguageOffer: LanguageSwitch.SourceOffer? = null,
    val deliverables: Map<ModelType, List<SlotDeliverable>> = emptyMap(),
    val selectedIds: Map<ModelType, String> = emptyMap(),
    val pendingIds: Map<ModelType, String> = emptyMap(),
    // Total device RAM, for the per-model fit budget (part D). 0 until read.
    val deviceTotalMemBytes: Long = 0L,
    val fontSizeScale: Float = Constants.DEFAULT_FONT_SIZE_SCALE,
    val theme: String = "system",
    val models: List<ModelEntity> = emptyList(),
    /** Percentage done of every download in progress, by model id. */
    val downloads: Map<String, Int> = emptyMap(),
    /** The effective sampler profile: the selected model's maker defaults under the reader's fields (#192, ADR-0017). */
    val generation: GenerationParams = GenerationParams(),
    /** The selected model's maker sampling — what the sliders label as the default and what Reset returns to. */
    val generationDefaults: GenerationParams = GenerationParams(),
    /** The reader's bubble confidence threshold (#227). */
    val detectionThreshold: Float = DetectionThresholdStore.DEFAULT,
    /** Whether a page already translated this session is shown again instead of translated afresh (#351). */
    val pageRecall: Boolean = PageRecallStore.DEFAULT,
    /** The reader's reading-direction override, or Auto to follow the active source language (ADR-0027). */
    val readingDirection: ReadingDirectionPreference = ReadingDirectionPreference.AUTO,
    /** The reader's caps on the translation model (#79). */
    val resourceLimits: Map<ResourceLimit, Int> = ResourceLimit.entries.associateWith { it.default },
    /** Why the last limit change was refused, or null. */
    val limitRefusal: LimitRefusal? = null,
    /** What the app is using right now; null until Advanced's Live usage section first samples it. */
    val resources: ResourceReadout? = null,
    /** Names the sampler values that were recovered to their defaults, or null; shown in Advanced's Generation section. */
    val generationRecoveryWarning: String? = null,
    /** Says the stored translation model was recovered to the default, or null; shown beside the model slot. */
    val modelRecoveryWarning: String? = null,
    /** The server model that takes the next page, or null while the phone translates (ADR-0023). */
    val serverModel: String? = null,
    /** The id of the translator that takes the next page, which the Translator page opens on (#567). */
    val activeTranslator: String = Translator.ON_DEVICE_ID,
    /** The name of the translator that takes the next page when it is neither the phone nor the server (#565), or null. */
    val otherTranslator: String? = null,
    /** Whether the phone's own model takes the next page; while it doesn't, deleting it leaves reading on (#536). */
    val phoneTranslates: Boolean = true,
    /** The server's pick waiting on the reader to agree before any page's text leaves the phone (ADR-0023), or null. */
    val translatorConfirm: TranslatorPick.Confirm? = null,
    /** The model Yomu recommends for this phone (ADR-0026), and what using it changes from the reader's. */
    val recommendation: Recommendation = Recommendation(LlmModelCatalog.DEFAULT.id),
    /** Whether the Translator page lists the whole catalog instead of the [shortList] (#593). */
    val showAllModels: Boolean = false
) {
    /** Whether a server model takes the next page, which lifts the phone models' English-only rule (ADR-0023). */
    val translatesOnServer: Boolean get() = serverModel != null

    /** The Translator row's line on the Settings root: what translates the next page and where it runs. */
    fun translatorSummary(resources: Resources): String {
        otherTranslator?.let { return it }
        serverModel?.let { return resources.getString(R.string.settings_translator_on_server, it) }
        val options = deliverables[ModelType.LLM].orEmpty()
        val selected = options.firstOrNull { it.id == selectedIds[ModelType.LLM] }?.name
        val pending = options.firstOrNull { it.id == pendingIds[ModelType.LLM] }
            ?.let { resources.getString(R.string.settings_translator_when_downloaded, it.name) }
        val onPhone = resources.getString(R.string.settings_translator_on_phone).takeIf { selected != null }
        return listOfNotNull(selected ?: resources.getString(R.string.settings_translator_no_model), onPhone, pending).joinToString(" · ")
    }

    /** The phone models the Translator page lists (#593): the [shortList], or every one while [showAllModels]. */
    fun listedModels(): List<SlotDeliverable> = shortList(
        deliverables[ModelType.LLM].orEmpty(),
        recommendation.id,
        setOfNotNull(selectedIds[ModelType.LLM], pendingIds[ModelType.LLM]) + downloads.keys,
        models.associate { it.id to it.status },
        showAllModels
    )

    val generationOverridden: Boolean
        get() = GenerationBound.entries.any { it.read(generation) != it.read(generationDefaults) }

    fun fits(deliverable: SlotDeliverable): Boolean = ModelSlotSelection.fits(deliverable.id, fitBudget())

    fun fitGrade(deliverable: SlotDeliverable): FitGrade = ModelSlotSelection.fitGrade(deliverable.id, fitBudget())

    fun switchReasons(deliverable: SlotDeliverable): Set<SwitchReason> = ModelSlotSelection.switchReasons(deliverable, fitBudget())

    fun languageBlock(resources: Resources, deliverable: SlotDeliverable): String? =
        ModelSlotSelection.languageBlock(resources, deliverable, sourceLanguage, targetLanguage)

    fun languageUnavailable(resources: Resources, language: TargetLanguage): String? =
        ModelSlotSelection.languageUnavailable(resources, language, deliverables[ModelType.LLM].orEmpty(), translatesOnServer || !phoneTranslates, ::fits)

    fun sourceLanguageUnavailable(resources: Resources, source: SourceLanguage): String? =
        ModelSlotSelection.sourceLanguageUnavailable(
            resources, source, deliverables[ModelType.LLM].orEmpty(), translatesOnServer || !phoneTranslates, ::fits
        )

    private fun fitBudget() = FitBudget(
        deviceTotalMemBytes,
        resourceLimits.getValue(ResourceLimit.FIT_BUDGET_PERCENT),
        resourceLimits.getValue(ResourceLimit.CONTEXT_TOKENS)
    )
}

/** Identity equality on purpose: refusing the same change twice must still snap the slider back. */
class LimitRefusal(val message: String)
