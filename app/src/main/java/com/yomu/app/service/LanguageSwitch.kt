package com.yomu.app.service

import android.content.res.Resources
import androidx.annotation.StringRes
import com.yomu.app.R
import com.yomu.app.db.entities.ModelStatus
import com.yomu.app.ui.inlineLabel
import com.yomu.core.SourceLanguage
import com.yomu.core.TargetLanguage

/** What choosing a target or source language does (#338, ADR-0027). */
sealed interface LanguageSwitch {
    /** The language is set. */
    data object Done : LanguageSwitch

    /**
     * [current] writes English only, so the language stays as it is unless the reader switches to [model].
     * [downloadBytes] is what that switch downloads, 0 when [model] is already downloaded.
     */
    data class Offer(val language: TargetLanguage, val current: SlotDeliverable, val model: SlotDeliverable, val downloadBytes: Long) :
        LanguageSwitch

    /**
     * Switching to [language] needs a translation model switch ([current] → [model]), an on-demand OCR pack
     * ([ocrModelId]), or both (ADR-0027). Nothing changes until accepted; [downloadBytes] is the total to fetch.
     */
    data class SourceOffer(
        val language: SourceLanguage,
        val current: SlotDeliverable? = null,
        val model: SlotDeliverable? = null,
        val llmDownloadBytes: Long = 0L,
        val ocrModelId: String? = null,
        val ocrDownloadBytes: Long = 0L
    ) : LanguageSwitch {
        val downloadBytes: Long get() = llmDownloadBytes + ocrDownloadBytes
        val switchesModel: Boolean get() = current != null && model != null
        val downloadsOcr: Boolean get() = ocrModelId != null
    }
}

@StringRes
internal val NO_MULTILINGUAL_FIT_MESSAGE: Int = R.string.service_no_multilingual_model_fits

/** Whether [deliverable] can't translate into [language]. Reading models write no language. */
internal fun cannotWrite(deliverable: SlotDeliverable, language: TargetLanguage): Boolean =
    language != TargetLanguage.ENGLISH && deliverable.multilingual == false

/** Whether [deliverable] can't read [source]. Reading and custom models carry no curated gate. */
internal fun cannotRead(deliverable: SlotDeliverable, source: SourceLanguage): Boolean =
    deliverable.sourceLanguages?.let { source !in it } == true

/** Why [deliverable] can't translate into [language], or null when it can. Reading models write no language. */
internal fun targetLanguageBlock(resources: Resources, deliverable: SlotDeliverable, language: TargetLanguage): String? =
    if (cannotWrite(deliverable, language)) resources.getString(R.string.service_cannot_write_language, resources.getString(language.inlineLabel)) else null

/**
 * Why [language] can't be chosen, or null: any language but English needs a Multilingual model that [fits].
 * English only is a phone-model rule, so nothing is refused while an off-device translator takes the pages ([onServer]).
 */
internal fun targetLanguageUnavailable(
    resources: Resources,
    language: TargetLanguage,
    deliverables: List<SlotDeliverable>,
    onServer: Boolean,
    fits: (SlotDeliverable) -> Boolean
): String? = resources.getString(NO_MULTILINGUAL_FIT_MESSAGE).takeIf {
    !onServer && language != TargetLanguage.ENGLISH && deliverables.none { it.multilingual == true && fits(it) }
}

/** Why [deliverable] can't read [source], or null when it can. Reading and custom models carry no curated gate. */
internal fun sourceLanguageBlockFor(resources: Resources, deliverable: SlotDeliverable, source: SourceLanguage): String? =
    if (cannotRead(deliverable, source)) resources.getString(R.string.service_cannot_read_language, resources.getString(source.inlineLabel)) else null

/** Why [deliverable] can't handle [source] or [target], or null when it can. */
internal fun combinedLanguageBlock(resources: Resources, deliverable: SlotDeliverable, source: SourceLanguage, target: TargetLanguage): String? =
    listOfNotNull(sourceLanguageBlockFor(resources, deliverable, source), targetLanguageBlock(resources, deliverable, target))
        .joinToString(" · ")
        .ifEmpty { null }

/**
 * Why [source] can't be chosen, or null: any source but Japanese needs an eligible curated model that [fits].
 * Curated phone-model rules don't apply while an off-device translator takes the pages ([onServer]).
 */
internal fun sourceLanguageUnavailableFor(
    resources: Resources,
    source: SourceLanguage,
    deliverables: List<SlotDeliverable>,
    onServer: Boolean,
    fits: (SlotDeliverable) -> Boolean
): String? = resources.getString(R.string.service_no_model_fits_language, resources.getString(source.inlineLabel)).takeIf {
    !onServer && source != SourceLanguage.JAPANESE && deliverables.none {
        it.sourceLanguages?.let { sources -> source in sources } == true && fits(it)
    }
}

/** Tracks target and source languages waiting on an accepted model switch or on-demand OCR pack download. */
internal class PendingLanguages(
    private val saveTarget: (TargetLanguage) -> Unit,
    private val saveSource: (SourceLanguage) -> Unit
) {
    private data class PendingSource(val language: SourceLanguage, val requiredIds: Set<String>, val llmModelId: String?)

    private var target: Pair<String, TargetLanguage>? = null
    private var source: PendingSource? = null

    fun targetOr(current: TargetLanguage): TargetLanguage = target?.second ?: current
    fun sourceOr(current: SourceLanguage): SourceLanguage = source?.language ?: current
    fun waitTarget(modelId: String, language: TargetLanguage) { target = modelId to language }
    fun waitSource(language: SourceLanguage, requiredIds: Set<String>, llmModelId: String? = null) {
        source = PendingSource(language, requiredIds, llmModelId)
    }
    fun isWaitingOnSource(modelId: String): Boolean = source?.let { modelId in it.requiredIds } == true
    fun clearTarget() { target = null }
    fun clearSource() { source = null }

    fun dropUnless(modelId: String, allowsSource: (SourceLanguage) -> Boolean = { true }) {
        if (target?.first != modelId) target = null
        val pending = source ?: return
        if ((pending.llmModelId != null && pending.llmModelId != modelId) || !allowsSource(pending.language)) source = null
    }

    /** Drops any pending language waiting on [modelId], returning a coupled pending LLM id if an OCR pack failed. */
    fun drop(modelId: String): String? {
        if (target?.first == modelId) target = null
        val pending = source ?: return null
        if (modelId !in pending.requiredIds) return null
        source = null
        return pending.llmModelId?.takeIf { it != modelId }
    }

    fun commitLlm(modelId: String) {
        target?.takeIf { it.first == modelId }?.let { saveTarget(it.second) }
        if (target?.first == modelId) target = null
    }

    fun commitSourceIfReady(statuses: Map<String, ModelStatus>) {
        val pending = source ?: return
        if (pending.requiredIds.all { statuses[it] == ModelStatus.READY }) {
            source = null
            saveSource(pending.language)
        }
    }
}
