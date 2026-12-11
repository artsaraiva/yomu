package com.yomu.app.service

import com.yomu.app.db.entities.ModelStatus
import com.yomu.app.db.entities.ModelType
import com.yomu.app.translation.FitBudget
import com.yomu.app.translation.FitGrade
import com.yomu.app.translation.LlmModelCatalog
import com.yomu.app.translation.ResourceLimit
import com.yomu.app.translation.TargetLanguageStore
import com.yomu.app.translation.TranslationModelSelection
import com.yomu.app.translation.Translator
import com.yomu.core.Constants
import com.yomu.core.TargetLanguage
import com.yomu.pipeline.TranslationPipeline
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import javax.inject.Singleton

/** Why a switch to a model asks first (#590): it translates each page slowly, or it may close Yomu while it loads. */
enum class SwitchReason { SLOW, TIGHT }

/**
 * Which curated model fills each slot, and which one is waiting to take over. A model picked before it is READY is
 * held as pending, so the stored selection, and the model already working, stay put until its download completes.
 * Deleting a selected model empties its slot until another is picked.
 */
@Singleton
class ModelSlotSelection @Inject constructor(
    private val translation: TranslationModelSelection,
    private val reading: ReadingModelSelection,
    private val pipeline: TranslationPipeline,
    private val models: ModelManager,
    private val languages: TargetLanguageStore
) {
    private val pending = mutableMapOf<ModelType, String>()
    /** An accepted offer's language, set when its model takes over so no page asks the old model for it. */
    private var pendingLanguage: Pair<String, TargetLanguage>? = null
    /** A phone model picked while none was selected (#536): the phone takes the pages once it is downloaded, not before. */
    var phoneTakesOver: String? = null
    private val downloads = mutableMapOf<String, Job>()
    private val _progress = MutableStateFlow<Map<String, Int>>(emptyMap())

    /** Percentage done of every running [download], by model id, whichever screen started it. */
    val progress: StateFlow<Map<String, Int>> = _progress.asStateFlow()

    fun deliverables(type: ModelType): List<SlotDeliverable> = when (type) {
        ModelType.LLM -> LlmModelCatalog.ALL.map {
            SlotDeliverable(it.id, it.displayName, it.sizeBytes, it.licenceWithCredit, it.experimental, it.speed, it.multilingual)
        }
        else -> ModelManager.REGISTRY.filter { it.type == type }.map {
            SlotDeliverable(
                it.id,
                it.name,
                it.fileSize + ModelManager.additionalFiles(it.id).sumOf { file -> file.size },
                READING_LICENCES.getValue(it.id)
            )
        }
    }

    fun selectedId(type: ModelType): String? =
        if (type == ModelType.LLM) translation.currentLlmModel().id.takeUnless { translation.llmModelCleared() }
        else reading.selected(type).id.takeUnless { reading.isCleared(type) }

    fun pendingId(type: ModelType): String? = pending[type]

    /** The recommended model for a phone with [totalMemBytes] in the reader's language, from [ladder] (ADR-0026). */
    fun recommendedId(totalMemBytes: Long, ladder: List<String> = LlmModelCatalog.LADDER): String =
        LlmModelCatalog.recommended(totalMemBytes, chosenLanguage(), ladder).id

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

    /** Refuses a model outside the fit budget, and an English-only one while the language is not English. */
    suspend fun pick(type: ModelType, id: String, status: ModelStatus?, totalMemBytes: Long): Boolean {
        if (!pickable(type, id, totalMemBytes)) return false
        if (type == ModelType.LLM && pendingLanguage?.first != id) pendingLanguage = null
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

    /** Whether [id] may fill [type]'s slot now: it is in the catalog, inside the fit budget and can write the language. */
    fun pickable(type: ModelType, id: String, totalMemBytes: Long): Boolean {
        val deliverable = deliverables(type).firstOrNull { it.id == id } ?: return false
        return fits(id, fitBudget(totalMemBytes)) && languageBlock(deliverable, languages.load()) == null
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

    /** Refreshes the model rows and drops each slot's partial downloads that nothing waits on (#664). */
    suspend fun refreshModels() = models.refreshModelList { partialsToKeep(it, models) }

    suspend fun commitPending(statuses: Map<String, ModelStatus>) {
        for ((type, id) in pending.toMap()) {
            if (statuses[id] != ModelStatus.READY) continue
            pending.remove(type)
            commit(type, id)
        }
    }

    fun targetLanguage(): TargetLanguage = languages.load()

    /** The language setup shows as chosen: the one waiting on an accepted offer's model, else the one in use. */
    fun chosenLanguage(): TargetLanguage = pendingLanguage?.second ?: languages.load()

    /**
     * Sets [language] unless the translation model in use, or the one waiting to take over, writes English only;
     * then the model recommended for this phone and [language] is offered instead and nothing changes until [accept].
     * English only is a phone-model rule, so while a server model takes the pages every language is set.
     */
    suspend fun switchLanguage(language: TargetLanguage): LanguageSwitch {
        val options = deliverables(ModelType.LLM)
        val englishOnly = listOfNotNull(selectedId(ModelType.LLM), pending[ModelType.LLM])
            .takeUnless { translatesOnServer() }.orEmpty()
            .mapNotNull { id -> options.firstOrNull { it.id == id } }
            .firstOrNull { languageBlock(it, language) != null }
        if (englishOnly == null) {
            // A language still waiting on an accepted offer's model would otherwise overwrite this one when it lands.
            pendingLanguage = null
            languages.save(language)
            return LanguageSwitch.Done
        }
        val recommended = LlmModelCatalog.recommended(models.deviceTotalMemBytes(), language).id
        val model = options.first { it.id == recommended }
        val downloaded = models.getModel(model.id)?.status == ModelStatus.READY
        return LanguageSwitch.Offer(language, englishOnly, model, if (downloaded) 0L else model.sizeBytes)
    }

    /**
     * Picks the offered model; the language is set when that model takes over. A model that isn't downloaded waits as
     * pending, and the caller starts its [download]; if that download never completes, the language stays as it was.
     */
    suspend fun accept(offer: LanguageSwitch.Offer, totalMemBytes: Long): Boolean {
        if (!pick(ModelType.LLM, offer.model.id, models.getModel(offer.model.id)?.status, totalMemBytes)) return false
        if (selectedId(ModelType.LLM) == offer.model.id) languages.save(offer.language)
        else pendingLanguage = offer.model.id to offer.language
        return true
    }

    /** Why [language] can't be chosen on this device, or null; never while a server model takes the pages. */
    fun languageUnavailable(language: TargetLanguage, totalMemBytes: Long): String? {
        val budget = fitBudget(totalMemBytes)
        return languageUnavailable(language, deliverables(ModelType.LLM), translatesOnServer()) { fits(it.id, budget) }
    }

    private fun translatesOnServer(): Boolean = translation.activeTranslator().id == Translator.NETWORK_ID

    private fun dropPending(id: String) {
        pending.values.remove(id)
        if (pendingLanguage?.first == id) pendingLanguage = null
        if (phoneTakesOver == id) phoneTakesOver = null
    }

    /**
     * One download per model, shared by every screen that picks, since two would write the same file. A pick waiting
     * on a download that failed, was refused or was cancelled would otherwise never take over, so it is dropped.
     */
    suspend fun download(id: String): Boolean {
        if (id in downloads) return false
        downloads[id] = currentCoroutineContext().job
        _progress.update { it + (id to 0) }
        var ready = false
        try {
            ready = models.downloadModel(id) { p -> _progress.update { it + (id to p.percentage.coerceIn(0, 100)) } }
        } finally {
            downloads.remove(id)
            _progress.update { it - id }
            if (!ready) dropPending(id)
        }
        return ready
    }

    fun cancel(id: String) {
        dropPending(id)
        downloads[id]?.cancel()
    }

    /** Unloads a selected model before its files go, so a running overlay never reads a deleted file. */
    suspend fun delete(id: String) {
        for (type in ModelType.entries.filter { selectedId(it) == id }) {
            when (type) {
                ModelType.LLM -> {
                    translation.clearLlmModel()
                    pipeline.unloadTranslation()
                }
                ModelType.DETECTION -> {
                    reading.clear(type)
                    pipeline.unloadDetection()
                }
                ModelType.OCR -> {
                    reading.clear(type)
                    pipeline.unloadOcr()
                }
            }
        }
        models.deleteModel(id)
    }

    private suspend fun commit(type: ModelType, id: String) {
        if (type == ModelType.LLM) {
            LlmModelCatalog.fromId(id)?.let { translation.selectLlmModel(it) }
            pendingLanguage?.takeIf { it.first == id }?.let { languages.save(it.second) }
            pendingLanguage = null
            if (phoneTakesOver == id) translation.selectOnDevice()
            phoneTakesOver = null
        } else {
            ModelManager.REGISTRY.firstOrNull { it.id == id }?.let(reading::select)
        }
        models.sweepPartials(type, partialsToKeep(type, models))
    }

    companion object {
        private val READING_LICENCES =
            mapOf(Constants.BUBBLE_DETECTION_MODEL_ID to "Apache-2.0 (RT-DETR)", Constants.HAYAI_OCR_MODEL_ID to "Apache-2.0 (Hayai)")

        const val NO_MULTILINGUAL_FIT = "No model for other languages fits this phone"

        /** Why [deliverable] can't translate into [language], or null when it can. Reading models write no language. */
        fun languageBlock(deliverable: SlotDeliverable, language: TargetLanguage): String? =
            "Can't write ${language.promptName}".takeIf { language != TargetLanguage.ENGLISH && deliverable.multilingual == false }

        /**
         * Why [language] can't be chosen, or null: any language but English needs a Multilingual model that [fits].
         * English only is a phone-model rule, so nothing is refused while a server model takes the pages ([onServer]).
         */
        fun languageUnavailable(
            language: TargetLanguage,
            deliverables: List<SlotDeliverable>,
            onServer: Boolean,
            fits: (SlotDeliverable) -> Boolean
        ): String? = NO_MULTILINGUAL_FIT.takeIf {
            !onServer && language != TargetLanguage.ENGLISH && deliverables.none { it.multilingual == true && fits(it) }
        }

        /**
         * What a switch to [deliverable] asks about first (#590), downloaded or not; empty switches straight away. One
         * that won't fit asks nothing, since it can't be picked at all.
         */
        fun switchReasons(deliverable: SlotDeliverable, budget: FitBudget): Set<SwitchReason> {
            val grade = fitGrade(deliverable.id, budget)
            if (grade == FitGrade.WONT_FIT) return emptySet()
            return setOfNotNull(SwitchReason.SLOW.takeIf { deliverable.slow }, SwitchReason.TIGHT.takeIf { grade == FitGrade.TIGHT })
        }

        // Only translation models have a fit budget, so a reading model always fits (#588 leaves them ungraded).
        fun fitGrade(id: String, budget: FitBudget): FitGrade {
            val option = LlmModelCatalog.fromId(id) ?: return FitGrade.COMFORTABLE
            return LlmModelCatalog.fitGrade(option, budget)
        }

        // Unreadable RAM (0 bytes) leaves only the exempt default (#298).
        fun fits(id: String, budget: FitBudget): Boolean = fitGrade(id, budget) != FitGrade.WONT_FIT
    }
}
