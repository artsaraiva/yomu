package com.yomu.app.service

import com.yomu.app.db.entities.ModelStatus
import com.yomu.app.db.entities.ModelType
import com.yomu.app.translation.FitBudget
import com.yomu.app.translation.FitGrade
import com.yomu.app.translation.LlmModelCatalog
import com.yomu.app.translation.ResourceLimit
import com.yomu.app.translation.SourceLanguageStore
import com.yomu.app.translation.TargetLanguageStore
import com.yomu.app.translation.TranslationModelSelection
import com.yomu.core.SourceLanguage
import com.yomu.core.TargetLanguage
import com.yomu.pipeline.TranslationPipeline
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.StateFlow

/**
 * Which curated model fills each slot, and which one is waiting to take over. A model picked before it is READY is
 * held as pending, so the stored selection, and the model already working, stay put until its download completes.
 * Deleting a selected model empties its slot until another is picked.
 */
@Singleton
class ModelSlotSelection(
    private val translation: TranslationModelSelection,
    private val reading: ReadingModelSelection,
    private val pipeline: TranslationPipeline,
    private val models: ModelManager,
    private val languages: TargetLanguageStore,
    private val readSource: () -> SourceLanguage = { SourceLanguage.JAPANESE },
    private val writeSource: (SourceLanguage) -> Unit = {}
) {
    @Inject
    constructor(
        translation: TranslationModelSelection,
        reading: ReadingModelSelection,
        pipeline: TranslationPipeline,
        models: ModelManager,
        languages: TargetLanguageStore,
        sourceLanguages: SourceLanguageStore
    ) : this(translation, reading, pipeline, models, languages, sourceLanguages::load, sourceLanguages::save)

    private val pending = mutableMapOf<ModelType, String>()
    private val pendingLanguages = PendingLanguages(languages::save, writeSource)
    /** A phone model picked while none was selected (#536): the phone takes the pages once it is downloaded, not before. */
    var phoneTakesOver: String? = null
    private val downloads = SlotDownloads(models, ::dropPending)

    /** Percentage done of every running [download], by model id, whichever screen started it. */
    val progress: StateFlow<Map<String, Int>> get() = downloads.progress

    fun deliverables(type: ModelType): List<SlotDeliverable> = slotDeliverables(type)

    fun selectedId(type: ModelType): String? =
        if (type == ModelType.LLM) translation.currentLlmModel().id.takeUnless { translation.llmModelCleared() }
        else reading.selected(type).id.takeUnless { reading.isCleared(type) }

    fun pendingId(type: ModelType): String? = pending[type]

    /** The recommended model for a phone with [totalMemBytes] in the reader's languages, from [ladder] (ADR-0026). */
    fun recommendedId(totalMemBytes: Long, ladder: List<String> = LlmModelCatalog.LADDER): String =
        LlmModelCatalog.recommended(totalMemBytes, chosenLanguage(), chosenSourceLanguage(), ladder).id

    /**
     * The model setup fetches for [type]'s slot: the waiting pick, else the model in use, else the slot's default, so a
     * slot emptied by a delete still has something to download. The translation slot's default is [recommendedId]
     * (#591), and its fallback model is in use only once picked or downloaded ([statuses]): a fresh install starts on
     * the recommended model, and an existing one keeps its own.
     */
    fun chosenId(type: ModelType, recommendedId: String, statuses: Map<String, ModelStatus>): String {
        if (type != ModelType.LLM) return pending[type] ?: selectedId(type) ?: ModelManager.SLOT_DEFAULTS.getValue(type)
        val inUse = selectedId(type)?.takeIf { translation.llmModelPicked() || statuses[it] == ModelStatus.READY }
        return pending[type] ?: inUse ?: recommendedId
    }

    /** The selected models are downloaded; the translation model counts only while the phone takes the pages (#536). */
    fun ready(statuses: Map<String, ModelStatus>): Boolean = ModelType.entries.filter { it != ModelType.LLM || translation.phoneTranslates() }
        .all { type -> selectedId(type)?.let(statuses::get) == ModelStatus.READY }

    /** Refuses a model outside the fit budget or ineligible for the active source or target language. */
    suspend fun pick(type: ModelType, id: String, status: ModelStatus?, totalMemBytes: Long): Boolean {
        if (!pickable(type, id, totalMemBytes)) return false
        if (type == ModelType.LLM) pendingLanguages.dropUnless(id)
        when {
            id == selectedId(type) -> {
                pending.remove(type)
                // Picking the fallback default makes it the reader's own, so setup stops offering the recommended model.
                if (type == ModelType.LLM && !translation.llmModelPicked()) commit(type, id)
            }
            status == ModelStatus.READY -> {
                pending.remove(type)
                commit(type, id)
            }
            else -> pending[type] = id
        }
        return true
    }

    /** Whether [id] may fill [type]'s slot now: it is in the catalog, inside the fit budget and supports the active languages. */
    fun pickable(type: ModelType, id: String, totalMemBytes: Long): Boolean {
        val deliverable = deliverables(type).firstOrNull { it.id == id } ?: return false
        return fits(id, fitBudget(totalMemBytes)) &&
            languageBlock(deliverable, languages.load()) == null &&
            sourceLanguageBlock(deliverable, sourceLanguage()) == null
    }

    fun fitBudget(totalMemBytes: Long): FitBudget = FitBudget(
        totalMemBytes,
        translation.resourceLimit(ResourceLimit.FIT_BUDGET_PERCENT),
        translation.resourceLimit(ResourceLimit.CONTEXT_TOKENS)
    )

    /** The translation model in use, or waiting to take over, that [changes] would push out of the fit budget; null if none. */
    fun limitBlocker(changes: Map<ResourceLimit, Int>, totalMemBytes: Long): SlotDeliverable? {
        val now = fitBudget(totalMemBytes)
        val after = now.copy(
            percent = changes[ResourceLimit.FIT_BUDGET_PERCENT] ?: now.percent,
            contextTokens = changes[ResourceLimit.CONTEXT_TOKENS] ?: now.contextTokens
        )
        val blocker = listOfNotNull(selectedId(ModelType.LLM), pending[ModelType.LLM])
            .firstOrNull { fits(it, now) && !fits(it, after) } ?: return null
        return deliverables(ModelType.LLM).firstOrNull { it.id == blocker }
    }

    suspend fun commitPending(statuses: Map<String, ModelStatus>) {
        for ((type, id) in pending.toMap()) {
            if (statuses[id] != ModelStatus.READY) continue
            pending.remove(type)
            commit(type, id)
        }
    }

    fun targetLanguage(): TargetLanguage = languages.load()

    /** The language setup shows as chosen: the one waiting on an accepted offer's model, else the one in use. */
    fun chosenLanguage(): TargetLanguage = pendingLanguages.targetOr(languages.load())

    fun sourceLanguage(): SourceLanguage = readSource()

    /** The source language setup shows as chosen: the one waiting on an accepted offer's model, else the one in use. */
    fun chosenSourceLanguage(): SourceLanguage = pendingLanguages.sourceOr(readSource())

    /**
     * Sets [language] unless the translation model in use, or the one waiting to take over, writes English only;
     * then the model recommended for this phone and [language] is offered instead and nothing changes until [accept].
     * Curated phone-model rules don't apply while an off-device translator takes the pages.
     */
    suspend fun switchLanguage(language: TargetLanguage): LanguageSwitch {
        val options = deliverables(ModelType.LLM)
        val englishOnly = blockedLlm(options) { languageBlock(it, language) != null }
        if (englishOnly == null) {
            pendingLanguages.clearTarget()
            languages.save(language)
            return LanguageSwitch.Done
        }
        val model = recommendedDeliverable(options, language, chosenSourceLanguage())
        return LanguageSwitch.Offer(language, englishOnly, model, downloadBytesFor(model))
    }

    /**
     * Sets [source] unless the translation model in use, or waiting to take over, cannot read [source];
     * then the model recommended for this phone, [source], and the chosen target language is offered instead.
     * Curated phone-model rules don't apply while an off-device translator takes the pages.
     */
    suspend fun switchSourceLanguage(source: SourceLanguage): LanguageSwitch {
        val options = deliverables(ModelType.LLM)
        val blocked = blockedLlm(options) { sourceLanguageBlock(it, source) != null }
        if (blocked == null) {
            pendingLanguages.clearSource()
            writeSource(source)
            return LanguageSwitch.Done
        }
        val model = recommendedDeliverable(options, chosenLanguage(), source)
        return LanguageSwitch.SourceOffer(source, blocked, model, downloadBytesFor(model))
    }

    /** Picks the offered model; the target language commits when that model takes over. */
    suspend fun accept(offer: LanguageSwitch.Offer, totalMemBytes: Long): Boolean = acceptOffered(
        offer.model.id, totalMemBytes,
        onImmediate = { languages.save(offer.language) },
        onPending = { pendingLanguages.waitTarget(offer.model.id, offer.language) }
    )

    /** Picks the offered model; the source language commits when that model takes over. */
    suspend fun accept(offer: LanguageSwitch.SourceOffer, totalMemBytes: Long): Boolean = acceptOffered(
        offer.model.id, totalMemBytes,
        onImmediate = { writeSource(offer.language) },
        onPending = { pendingLanguages.waitSource(offer.model.id, offer.language) }
    )

    private suspend fun acceptOffered(
        modelId: String,
        totalMemBytes: Long,
        onImmediate: () -> Unit,
        onPending: () -> Unit
    ): Boolean {
        if (!pick(ModelType.LLM, modelId, models.getModel(modelId)?.status, totalMemBytes)) return false
        if (selectedId(ModelType.LLM) == modelId) onImmediate() else onPending()
        return true
    }

    /** Why [language] can't be chosen on this device, or null; never while an off-device translator takes the pages. */
    fun languageUnavailable(language: TargetLanguage, totalMemBytes: Long): String? {
        val budget = fitBudget(totalMemBytes)
        return languageUnavailable(language, deliverables(ModelType.LLM), translatesOffDevice()) { fits(it.id, budget) }
    }

    /** Why [source] can't be chosen on this device, or null; never while an off-device translator takes the pages. */
    fun sourceLanguageUnavailable(source: SourceLanguage, totalMemBytes: Long): String? {
        val budget = fitBudget(totalMemBytes)
        return sourceLanguageUnavailable(source, deliverables(ModelType.LLM), translatesOffDevice()) { fits(it.id, budget) }
    }

    private fun translatesOffDevice(): Boolean = !translation.phoneTranslates()

    private fun blockedLlm(options: List<SlotDeliverable>, blocked: (SlotDeliverable) -> Boolean): SlotDeliverable? =
        listOfNotNull(selectedId(ModelType.LLM), pending[ModelType.LLM])
            .takeUnless { translatesOffDevice() }.orEmpty()
            .mapNotNull { id -> options.firstOrNull { it.id == id } }
            .firstOrNull(blocked)

    private fun recommendedDeliverable(options: List<SlotDeliverable>, target: TargetLanguage, source: SourceLanguage): SlotDeliverable {
        val recommended = LlmModelCatalog.recommended(models.deviceTotalMemBytes(), target, source).id
        return options.first { it.id == recommended }
    }

    private suspend fun downloadBytesFor(model: SlotDeliverable): Long =
        if (models.getModel(model.id)?.status == ModelStatus.READY) 0L else model.sizeBytes

    private fun dropPending(id: String) {
        pending.values.remove(id)
        pendingLanguages.drop(id)
        if (phoneTakesOver == id) phoneTakesOver = null
    }

    /** One download per model, shared by every screen that picks; drops pending picks on failure or cancel. */
    suspend fun download(id: String): Boolean = downloads.download(id)

    fun cancel(id: String) = downloads.cancel(id)

    /** Unloads a selected model before its files go, so a running overlay never reads a deleted file. */
    suspend fun delete(id: String) {
        for (type in ModelType.entries.filter { selectedId(it) == id }) {
            when (type) {
                ModelType.LLM -> { translation.clearLlmModel(); pipeline.unloadTranslation() }
                ModelType.DETECTION -> { reading.clear(type); pipeline.unloadDetection() }
                ModelType.OCR -> { reading.clear(type); pipeline.unloadOcr() }
            }
        }
        models.deleteModel(id)
    }

    private suspend fun commit(type: ModelType, id: String) {
        if (type == ModelType.LLM) {
            LlmModelCatalog.fromId(id)?.let { translation.selectLlmModel(it) }
            pendingLanguages.commit(id)
            if (phoneTakesOver == id) translation.selectOnDevice()
            phoneTakesOver = null
        } else {
            ModelManager.REGISTRY.firstOrNull { it.id == id }?.let(reading::select)
        }
        models.sweepPartials(type, partialsToKeep(type, models))
    }

    companion object {
        const val NO_MULTILINGUAL_FIT = NO_MULTILINGUAL_FIT_MESSAGE

        fun languageBlock(deliverable: SlotDeliverable, language: TargetLanguage): String? =
            targetLanguageBlock(deliverable, language)

        fun languageBlock(deliverable: SlotDeliverable, source: SourceLanguage, target: TargetLanguage): String? =
            combinedLanguageBlock(deliverable, source, target)

        fun languageUnavailable(
            language: TargetLanguage,
            deliverables: List<SlotDeliverable>,
            onServer: Boolean,
            fits: (SlotDeliverable) -> Boolean
        ): String? = targetLanguageUnavailable(language, deliverables, onServer, fits)

        fun sourceLanguageBlock(deliverable: SlotDeliverable, source: SourceLanguage): String? =
            sourceLanguageBlockFor(deliverable, source)

        fun sourceLanguageUnavailable(
            source: SourceLanguage,
            deliverables: List<SlotDeliverable>,
            onServer: Boolean,
            fits: (SlotDeliverable) -> Boolean
        ): String? = sourceLanguageUnavailableFor(source, deliverables, onServer, fits)

        fun switchReasons(deliverable: SlotDeliverable, budget: FitBudget): Set<SwitchReason> =
            deliverableSwitchReasons(deliverable, budget)

        fun fitGrade(id: String, budget: FitBudget): FitGrade = deliverableFitGrade(id, budget)

        // Unreadable RAM (0 bytes) leaves only the exempt default (#298).
        fun fits(id: String, budget: FitBudget): Boolean = fitGrade(id, budget) != FitGrade.WONT_FIT
    }
}
