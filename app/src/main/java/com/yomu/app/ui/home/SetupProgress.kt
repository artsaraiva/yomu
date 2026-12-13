package com.yomu.app.ui.home

import android.content.res.Resources
import com.yomu.app.R
import com.yomu.app.db.entities.ModelStatus
import com.yomu.app.db.entities.ModelType
import com.yomu.app.service.ModelManager
import com.yomu.app.service.ModelSlotSelection
import com.yomu.app.service.PickerGroup
import com.yomu.app.service.SlotDeliverable
import com.yomu.app.translation.FitBudget
import com.yomu.app.translation.FitGrade
import com.yomu.app.translation.LlmModelCatalog
import com.yomu.app.ui.inlineLabel
import com.yomu.core.RuntimeLimits
import com.yomu.core.SourceLanguage
import com.yomu.core.toFileSizeString

/** Where one chosen model stands in setup's download (#464). */
sealed interface SetupModelState {
    data object Missing : SetupModelState
    data class Downloading(val bytesDownloaded: Long, val totalBytes: Long) : SetupModelState
    data object Done : SetupModelState
    data object Failed : SetupModelState
    data object TooBig : SetupModelState
}

/**
 * One model in the reading kit: the one setup downloads for its slot, and how far that download is. [sourceReader] is
 * the source language an extra OCR pack reads, for the row that names it.
 */
data class SetupModelRow(
    val type: ModelType,
    val deliverable: SlotDeliverable,
    val state: SetupModelState,
    val sourceReader: SourceLanguage? = null
) {

    /** The slot's name, such as Bubble finder, or the source language's text reader. */
    fun slot(resources: Resources): String = sourceReader
        ?.let { resources.getString(R.string.setup_slot_source_text_reader, resources.getString(it.inlineLabel)) }
        ?: resources.getString(SLOT_NAMES.getValue(type))

    /** The line under the row's name: its size, or what went wrong. Only the translator names its model, the one a reader chooses. */
    fun detail(resources: Resources): String {
        val status = when (state) {
            SetupModelState.Failed -> resources.getString(R.string.setup_model_failed)
            SetupModelState.TooBig -> resources.getString(R.string.setup_model_too_big)
            else -> deliverable.sizeBytes.toFileSizeString()
        }
        return listOfNotNull(deliverable.name.takeIf { type == ModelType.LLM }, status).joinToString(" · ")
    }

    /** The row's state as TalkBack says it. */
    fun spokenState(resources: Resources): String = resources.getString(
        when (state) {
            SetupModelState.Missing -> R.string.setup_model_not_downloaded
            is SetupModelState.Downloading -> R.string.setup_model_downloading
            SetupModelState.Done -> R.string.setup_model_downloaded
            SetupModelState.Failed -> R.string.setup_model_failed
            SetupModelState.TooBig -> R.string.setup_model_too_big
        }
    )

    private companion object {
        val SLOT_NAMES = mapOf(
            ModelType.DETECTION to R.string.setup_slot_bubble_finder,
            ModelType.OCR to R.string.setup_slot_text_reader,
            ModelType.LLM to R.string.setup_slot_translator
        )
    }
}

/** The reading kit (#547): every model setup downloads, shown as one download. */
data class SetupKit(
    val rows: List<SetupModelRow>,
    val running: Boolean,
    val failed: Boolean,
    val paused: Boolean = false,
    /** Paused for want of any connection, which TalkBack tells apart from a data-limit pause. */
    val offline: Boolean = false
) {
    val totalBytes: Long get() = rows.sumOf { it.deliverable.sizeBytes }

    /** A finished model counts whole and the running one by the bytes that have arrived. */
    val downloadedBytes: Long
        get() = rows.sumOf {
            when (val state = it.state) {
                SetupModelState.Done -> it.deliverable.sizeBytes
                is SetupModelState.Downloading -> state.bytesDownloaded
                else -> 0L
            }
        }

    val fraction: Float get() = if (totalBytes > 0) downloadedBytes.toFloat() / totalBytes else 0f

    /** Only while bytes are arriving: a paused download waits on the network, not on Yomu staying open. */
    val asksToKeepOpen: Boolean get() = running && !paused

    val downloaded: Boolean get() = rows.isNotEmpty() && rows.all { it.state == SetupModelState.Done }

    /** The chosen model setup refuses to download, or null. */
    val tooBig: SetupModelRow? get() = rows.firstOrNull { it.state == SetupModelState.TooBig }

    fun progressText(resources: Resources): String = when {
        downloaded -> resources.getString(R.string.setup_kit_downloaded_size, totalBytes.toFileSizeString())
        running -> resources.getString(R.string.setup_kit_progress, downloadedBytes.toFileSizeString(), totalBytes.toFileSizeString())
        else -> totalBytes.toFileSizeString()
    }

    /**
     * What TalkBack announces, in place of the size shown before the download. It leaves out the bytes that have arrived,
     * so the download is announced when it starts and ends, not on every update.
     */
    fun announcement(resources: Resources): String = when {
        tooBig != null -> resources.getString(R.string.setup_kit_spoken_too_big)
        failed -> resources.getString(R.string.setup_kit_spoken_failed)
        downloaded -> resources.getString(R.string.setup_kit_spoken_downloaded)
        paused && offline -> resources.getString(R.string.setup_kit_spoken_offline)
        paused -> resources.getString(R.string.setup_kit_spoken_paused)
        running -> resources.getString(R.string.setup_kit_spoken_downloading)
        else -> resources.getString(R.string.setup_kit_spoken_not_downloaded, totalBytes.toFileSizeString())
    }
}

/** Where setup's kit step stands, which decides its one emphasised action (#630). */
sealed interface KitStage {
    /** The download is running: nothing to do but wait, so no action. */
    data object Downloading : KitStage

    /** The download is paused (#658): on a data limit, Continue or wait for Wi-Fi; with no connection, wait for one. */
    data class Paused(val pause: KitPause) : KitStage

    /** The download failed: Try again. */
    data object Failed : KitStage

    /** The chosen translator is too big for this phone, so a download would be refused: Change translator. */
    data class TooBig(val row: SetupModelRow) : KitStage

    /** The kit is in and the translator it was handed to still needs setting up: that translator's entries. */
    data class SetUpTranslator(val group: PickerGroup) : KitStage

    /** Download, or Continue once the kit is in. */
    data class Ready(val downloaded: Boolean) : KitStage
}

/** The kit step's stage: a failed download first, then a paused one, a running one, the translator the kit waits on, a model too big, else ready. */
fun HomeUiState.kitStage(): KitStage {
    val kit = setupKit()
    // The translator setup hands the pages to, until it takes them (#536).
    val waitingOn = setupTranslatorGroup()?.takeIf { phoneTranslates && kit.downloaded }
    return when {
        setupError -> KitStage.Failed
        setupPause != null -> KitStage.Paused(setupPause)
        kit.running -> KitStage.Downloading
        waitingOn != null -> KitStage.SetUpTranslator(waitingOn)
        else -> kit.tooBig?.let(KitStage::TooBig) ?: KitStage.Ready(kit.downloaded)
    }
}

fun HomeUiState.setupKit(): SetupKit = SetupKit(setupRows(), setupRunning, setupError, setupPause != null, setupPause == KitPause.Offline)

/** True from tapping Download until every model is in, or one fails. */
val HomeUiState.setupRunning: Boolean get() = setupStarted && !setupError && !setupDownloadsReady

/** True when setup leaves the phone model out: the reader chose another translator, or one already takes the pages (#536). */
val HomeUiState.setupSkipsPhoneModel: Boolean get() = setupTranslatorId != null || !phoneTranslates

/**
 * Whether setup's kit step warns that this phone has little memory (#595): the recommended model grades Tight at default
 * Performance, the budget it was recommended at, so the warning reads the phone and not the reader's settings. Only while
 * the kit carries the phone model, and it never blocks the download.
 */
val HomeUiState.setupLowMemory: Boolean
    get() {
        val atDefault = FitBudget(fitBudget.totalMemBytes, LlmModelCatalog.DEFAULT_FIT_BUDGET_PERCENT, RuntimeLimits.DEFAULT_CONTEXT_TOKENS)
        return !setupSkipsPhoneModel && ModelSlotSelection.fitGrade(recommendation.id, atDefault) == FitGrade.TIGHT
    }

/** The slots setup downloads, in order: detection and OCR always, translation unless another translator takes the pages. */
val HomeUiState.setupTypes: List<ModelType> get() = ModelType.entries.filter { it != ModelType.LLM || !setupSkipsPhoneModel }

/** The translators setup offers in place of the phone model: each one with picker entries, until one is chosen. */
fun HomeUiState.setupTranslatorOffers(): List<PickerGroup> = if (setupTranslatorId == null) translatorGroups else emptyList()

/** The picker group of the translator setup hands the pages to, or null. */
fun HomeUiState.setupTranslatorGroup(): PickerGroup? = translatorGroups.firstOrNull { it.translatorId == setupTranslatorId }

/**
 * Each slot's chosen model, in the order setup downloads them, plus the source language's on-demand OCR pack when
 * it differs from the base OCR reader (ADR-0027). A model too big for the phone stays too big once downloaded.
 */
fun HomeUiState.setupRows(): List<SetupModelRow> = buildList {
    for (type in setupTypes) {
        val chosen = deliverables[type].orEmpty().firstOrNull { it.id == chosenIds[type] } ?: continue
        add(setupRowFor(type, chosen))
        if (type == ModelType.OCR) {
            val sourceOcrId = ModelManager.ocrModelIdFor(setupSourceLanguage)
            if (sourceOcrId != chosen.id) {
                deliverables[ModelType.OCR].orEmpty().firstOrNull { it.id == sourceOcrId }?.let { extra ->
                    add(setupRowFor(ModelType.OCR, extra, setupSourceLanguage))
                }
            }
        }
    }
}

private fun HomeUiState.setupRowFor(
    type: ModelType,
    deliverable: SlotDeliverable,
    sourceReader: SourceLanguage? = null
): SetupModelRow {
    val download = setupDownload?.takeIf { it.modelId == deliverable.id }
    val state = when {
        !fits(deliverable) -> SetupModelState.TooBig
        models.any { it.id == deliverable.id && it.status == ModelStatus.READY } -> SetupModelState.Done
        download != null -> SetupModelState.Downloading(download.bytesDownloaded, download.totalBytes)
        setupFailedId == deliverable.id -> SetupModelState.Failed
        else -> SetupModelState.Missing
    }
    return SetupModelRow(type, deliverable, state, sourceReader)
}
