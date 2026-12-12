package com.yomu.app.service

import com.yomu.app.db.entities.ModelStatus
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

internal const val NO_MULTILINGUAL_FIT_MESSAGE = "No model for other languages fits this phone"

/** Why [deliverable] can't translate into [language], or null when it can. Reading models write no language. */
internal fun targetLanguageBlock(deliverable: SlotDeliverable, language: TargetLanguage): String? =
    "Can't write ${language.promptName}".takeIf { language != TargetLanguage.ENGLISH && deliverable.multilingual == false }

/**
 * Why [language] can't be chosen, or null: any language but English needs a Multilingual model that [fits].
 * English only is a phone-model rule, so nothing is refused while an off-device translator takes the pages ([onServer]).
 */
internal fun targetLanguageUnavailable(
    language: TargetLanguage,
    deliverables: List<SlotDeliverable>,
    onServer: Boolean,
    fits: (SlotDeliverable) -> Boolean
): String? = NO_MULTILINGUAL_FIT_MESSAGE.takeIf {
    !onServer && language != TargetLanguage.ENGLISH && deliverables.none { it.multilingual == true && fits(it) }
}

/** Why [deliverable] can't read [source], or null when it can. Reading and custom models carry no curated gate. */
internal fun sourceLanguageBlockFor(deliverable: SlotDeliverable, source: SourceLanguage): String? =
    "Can't read ${source.promptName}".takeIf { deliverable.sourceLanguages?.let { source !in it } == true }

/** Why [deliverable] can't handle [source] or [target], or null when it can. */
internal fun combinedLanguageBlock(deliverable: SlotDeliverable, source: SourceLanguage, target: TargetLanguage): String? =
    listOfNotNull(sourceLanguageBlockFor(deliverable, source), targetLanguageBlock(deliverable, target))
        .joinToString(" · ")
        .ifEmpty { null }

/**
 * Why [source] can't be chosen, or null: any source but Japanese needs an eligible curated model that [fits].
 * Curated phone-model rules don't apply while an off-device translator takes the pages ([onServer]).
 */
internal fun sourceLanguageUnavailableFor(
    source: SourceLanguage,
    deliverables: List<SlotDeliverable>,
    onServer: Boolean,
    fits: (SlotDeliverable) -> Boolean
): String? = "No model for ${source.promptName} fits this phone".takeIf {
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
