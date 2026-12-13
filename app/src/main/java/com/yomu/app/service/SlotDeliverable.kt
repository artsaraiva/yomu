package com.yomu.app.service

import android.content.res.Resources
import com.yomu.app.R
import com.yomu.app.db.entities.ModelType
import com.yomu.app.translation.DeliverableSpeed
import com.yomu.app.translation.FitBudget
import com.yomu.app.translation.FitGrade
import com.yomu.app.translation.LlmModelCatalog
import com.yomu.core.Constants
import com.yomu.core.SourceLanguage
import com.yomu.core.TargetLanguage

/** Why a switch to a model asks first (#590): it translates each page slowly, or it may close Yomu while it loads. */
enum class SwitchReason { SLOW, TIGHT }

/** One model a slot's picker lists, as every picking surface shows it. */
data class SlotDeliverable(
    val id: String,
    val name: String,
    val sizeBytes: Long,
    val licence: String,
    val experimental: Boolean = false,
    val speedOverride: DeliverableSpeed? = null,
    /** Null for the reading models, which write no language. */
    val multilingual: Boolean? = null,
    /** Null for reading models and custom models, which carry no curated source-language gate. */
    val sourceLanguages: Set<SourceLanguage>? = null
) {
    /** The languages it writes, as the reader reads them, or null for a reading model. */
    fun languageLabel(resources: Resources): String? = multilingual?.let {
        val count = TargetLanguage.entries.size
        if (it) resources.getQuantityString(R.plurals.service_languages_count, count, count) else resources.getString(R.string.service_english_only)
    }

    /** Read off the download size unless the entry states its own, so a reader is told the same thing on every device. */
    val speed: DeliverableSpeed
        get() = speedOverride ?: when {
            sizeBytes <= FAST_MAX_BYTES -> DeliverableSpeed.FAST
            sizeBytes <= MEDIUM_MAX_BYTES -> DeliverableSpeed.MEDIUM
            else -> DeliverableSpeed.SLOW
        }

    val slow: Boolean get() = speed == DeliverableSpeed.SLOW

    companion object {
        private const val GB = 1024L * 1024 * 1024
        private const val FAST_MAX_BYTES = 3 * GB / 2
        private const val MEDIUM_MAX_BYTES = 7 * GB / 2
    }
}

private val READING_LICENCES = mapOf(
    Constants.BUBBLE_DETECTION_MODEL_ID to "Apache-2.0 (RT-DETR)",
    Constants.HAYAI_OCR_MODEL_ID to "Apache-2.0 (Hayai)",
    Constants.PP_OCRV6_ZH_MODEL_ID to "Apache-2.0 (PP-OCRv6)"
)

internal fun slotDeliverables(type: ModelType): List<SlotDeliverable> = when (type) {
    ModelType.LLM -> LlmModelCatalog.ALL.map {
        SlotDeliverable(it.id, it.displayName, it.sizeBytes, it.licenceWithCredit, it.experimental, it.speed, it.multilingual, it.sourceLanguages)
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

// Only translation models have a fit budget, so a reading model always fits (#588 leaves them ungraded).
internal fun deliverableFitGrade(id: String, budget: FitBudget): FitGrade =
    LlmModelCatalog.fromId(id)?.let { LlmModelCatalog.fitGrade(it, budget) } ?: FitGrade.COMFORTABLE

/**
 * What a switch to [deliverable] asks about first (#590), downloaded or not; empty switches straight away. One
 * that won't fit asks nothing, since it can't be picked at all.
 */
internal fun deliverableSwitchReasons(deliverable: SlotDeliverable, budget: FitBudget): Set<SwitchReason> {
    val grade = deliverableFitGrade(deliverable.id, budget)
    if (grade == FitGrade.WONT_FIT) return emptySet()
    return setOfNotNull(SwitchReason.SLOW.takeIf { deliverable.slow }, SwitchReason.TIGHT.takeIf { grade == FitGrade.TIGHT })
}
