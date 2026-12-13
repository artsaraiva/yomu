package com.yomu.app.ui.home

import android.content.res.Resources
import com.yomu.app.R
import com.yomu.app.translation.TranslatorHomeAction
import com.yomu.app.db.entities.ModelEntity
import com.yomu.app.db.entities.ModelStatus
import com.yomu.app.db.entities.ModelType
import com.yomu.app.db.entities.TranslationEntity
import com.yomu.app.service.CrashOffer
import com.yomu.app.service.LanguageSwitch
import com.yomu.app.service.ModelManager
import com.yomu.app.service.ModelSlotSelection
import com.yomu.app.service.PickerGroup
import com.yomu.app.service.Recommendation
import com.yomu.app.service.SlotDeliverable
import com.yomu.app.service.SwitchReason
import com.yomu.app.service.shortList
import com.yomu.app.translation.FitBudget
import com.yomu.app.translation.FitGrade
import com.yomu.app.translation.LlmModelCatalog
import com.yomu.app.translation.TranslatorPick
import com.yomu.app.translation.TranslatorPickerEntry
import com.yomu.core.RuntimeLimits
import com.yomu.core.SourceLanguage
import com.yomu.core.TargetLanguage

data class HomeUiState(
    val isServiceRunning: Boolean = false,
    val readiness: Readiness = Readiness.NeedsBoth,
    val models: List<ModelEntity> = emptyList(),
    val modelsLoading: Boolean = true,
    val setupComplete: Boolean = false,
    val setupVisible: Boolean = false,
    /** Whether the reader confirmed the language setup opens on; Change on that step clears it (#547). */
    val setupLanguageChosen: Boolean = false,
    val setupStarted: Boolean = false,
    val setupDownloadsReady: Boolean = false,
    val setupError: Boolean = false,
    /** Why the kit download is paused, or null while it isn't (#658). */
    val setupPause: KitPause? = null,
    /** The model setup is downloading now and how far it is, or null between downloads. */
    val setupDownload: ModelManager.DownloadProgress? = null,
    /** The chosen model whose setup download failed, or null. */
    val setupFailedId: String? = null,
    val deliverables: Map<ModelType, List<SlotDeliverable>> = emptyMap(),
    val chosenIds: Map<ModelType, String> = emptyMap(),
    /** The model Yomu recommends for this phone (ADR-0026), which setup preselects, and what using it changes from the chosen one. */
    val recommendation: Recommendation = Recommendation(LlmModelCatalog.DEFAULT.id),
    /** Whether the translator sheet lists the whole catalog instead of the [shortList] (#593). */
    val showAllModels: Boolean = false,
    val translationSelectedId: String? = null,
    val translationPendingId: String? = null,
    val sourceLanguage: SourceLanguage = SourceLanguage.JAPANESE,
    /** The source language setup shows as chosen, which may still wait on its translator's download (ADR-0027). */
    val setupSourceLanguage: SourceLanguage = SourceLanguage.JAPANESE,
    val targetLanguage: TargetLanguage = TargetLanguage.ENGLISH,
    /** The language setup shows as chosen, which may still wait on its translator's download (#547). */
    val setupLanguage: TargetLanguage = TargetLanguage.ENGLISH,
    /** The model switch a language choice is waiting on the reader to accept or decline (#338), or null. */
    val languageOffer: LanguageSwitch.Offer? = null,
    /** The model switch a source language choice is waiting on the reader to accept or dismiss (ADR-0027), or null. */
    val sourceLanguageOffer: LanguageSwitch.SourceOffer? = null,
    /** The crash of the phone model in use the reader hasn't answered, with the smaller model offered (#594), or null. */
    val crashOffer: CrashOffer? = null,
    /** The registered translators' groups, listed in the picker after the phone's (#534). */
    val translatorGroups: List<PickerGroup> = emptyList(),
    /** The one action a translator puts on Home, such as a server to set up, or null for none. */
    val homeAction: TranslatorHomeAction? = null,
    /** A translator's pick waiting on the reader to agree, such as the first server pick's notice, or null. */
    val translatorConfirm: TranslatorConfirm? = null,
    /** Whether the phone's own model takes the next page; while another translator does, setup leaves that model out (#536). */
    val phoneTranslates: Boolean = true,
    /** The translator setup hands the pages to in place of the phone model, or null for the phone model. */
    val setupTranslatorId: String? = null,
    val fitBudget: FitBudget = FitBudget(0L, LlmModelCatalog.DEFAULT_FIT_BUDGET_PERCENT, RuntimeLimits.DEFAULT_CONTEXT_TOKENS),
    val onMeteredNetwork: Boolean = false,
    val pagesTranslatedToday: Int = 0,
    val translations: List<TranslationEntity> = emptyList(),
    val hasRead: Boolean = false,
    val historyLoading: Boolean = true,
    val historyError: Boolean = false,
    val clearError: Boolean = false,
    /** Whether Recent is being cleared; it takes the error card's place, so a retry that fails again is seen and read (#656). */
    val clearing: Boolean = false,
    val serviceError: Boolean = false
) {
    val readingStatus: ReadingStatus
        get() = resolveReadingStatus(readiness == Readiness.Ready && setupComplete, isServiceRunning)

    fun fits(deliverable: SlotDeliverable): Boolean = ModelSlotSelection.fits(deliverable.id, fitBudget)

    fun fitGrade(deliverable: SlotDeliverable): FitGrade = ModelSlotSelection.fitGrade(deliverable.id, fitBudget)

    fun switchReasons(deliverable: SlotDeliverable): Set<SwitchReason> = ModelSlotSelection.switchReasons(deliverable, fitBudget)

    fun languageBlock(resources: Resources, deliverable: SlotDeliverable): String? =
        ModelSlotSelection.languageBlock(resources, deliverable, sourceLanguage, targetLanguage)

    fun setupLanguageBlock(resources: Resources, deliverable: SlotDeliverable): String? =
        ModelSlotSelection.languageBlock(resources, deliverable, setupSourceLanguage, setupLanguage)

    fun languageUnavailable(resources: Resources, language: TargetLanguage): String? = ModelSlotSelection.languageUnavailable(
        resources, language, deliverables[ModelType.LLM].orEmpty(), checkedTranslatorEntry() != null, ::fits
    )

    fun sourceLanguageUnavailable(resources: Resources, source: SourceLanguage): String? = ModelSlotSelection.sourceLanguageUnavailable(
        resources, source, deliverables[ModelType.LLM].orEmpty(), checkedTranslatorEntry() != null, ::fits
    )

    /**
     * The phone models the picker lists, in catalog order: the downloaded ones, any downloading, and the selected and
     * waiting picks. The rest of the catalog is downloaded from Settings, so the server's group stays in reach.
     */
    fun phoneRows(): List<SlotDeliverable> {
        val onPhone = models.filter { it.status == ModelStatus.READY || it.status == ModelStatus.DOWNLOADING }.mapTo(mutableSetOf()) { it.id }
        val picked = setOfNotNull(translationSelectedId, translationPendingId)
        return deliverables[ModelType.LLM].orEmpty().filter { it.id in onPhone || it.id in picked }
    }

    /** The translation models setup's translator sheet lists (#593): the [shortList], or every one while [showAllModels]. */
    fun listedModels(): List<SlotDeliverable> = shortList(
        deliverables[ModelType.LLM].orEmpty(),
        recommendation.id,
        setOfNotNull(chosenIds[ModelType.LLM], translationSelectedId, translationPendingId),
        models.associate { it.id to it.status },
        showAllModels
    )

    /** Whether [deliverable]'s row is checked: the selected phone model, while no translator's entry takes the next page. */
    fun checked(deliverable: SlotDeliverable): Boolean = checkedTranslatorEntry() == null && deliverable.id == translationSelectedId

    /** The translator entry that takes the next page, or null while the phone does. */
    private fun checkedTranslatorEntry(): TranslatorPickerEntry? = translatorGroups.flatMap { it.entries }.firstOrNull { it.checked }

    /** What translates the next page and where it runs: a translator's entry with its group, or the phone's model. */
    fun translatorRowLabel(resources: Resources): String {
        translatorGroups.forEach { group ->
            group.entries.firstOrNull { it.checked }?.let { return resources.getString(R.string.home_translator_entry_in_group, it.name, group.name) }
        }
        val options = deliverables[ModelType.LLM].orEmpty()
        val selected = options.firstOrNull { it.id == translationSelectedId }?.name
        val pending = options.firstOrNull { it.id == translationPendingId }?.let { resources.getString(R.string.home_translator_when_downloaded, it.name) }
        val phone = selected?.let { resources.getString(R.string.home_translator_on_this_phone, it) }
        return listOfNotNull(phone ?: resources.getString(R.string.home_translator_none), pending).joinToString(" · ")
    }
}

/** A pick [translatorId]'s entry made, waiting on the reader to agree to [confirm]. */
data class TranslatorConfirm(val translatorId: String, val confirm: TranslatorPick.Confirm)
