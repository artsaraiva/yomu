package com.yomu.app.ui.home

import com.yomu.app.db.entities.ModelStatus
import com.yomu.app.db.entities.ModelType
import com.yomu.app.service.ModelManager
import com.yomu.app.service.ModelSlotSelection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update

/**
 * Setup's Download button (#464): fetches each slot's chosen model (plus the chosen source language's on-demand OCR
 * pack when needed, ADR-0027) in turn and picks them, reporting every step through [state]. The translation model is
 * left out while another translator will take the pages (#536).
 */
internal class SetupDownload(
    private val modelManager: ModelManager,
    private val slotSelection: ModelSlotSelection,
    private val state: MutableStateFlow<HomeUiState>
) {
    private data class KitItem(val type: ModelType, val id: String, val pickIntoSlot: Boolean)

    /** True once every chosen model is downloaded and picked, with the models read back; false when one failed, or is too big and nothing more was fetched. */
    suspend fun run(): Boolean {
        state.update {
            it.copy(setupStarted = true, setupError = false, setupFailedId = null, setupDownloadsReady = false, onMeteredNetwork = modelManager.isOnMeteredNetwork())
        }
        var current: String? = null
        var paused = false
        try {
            modelManager.refreshModelList()
            val items = kitItems()
            val readyIds = mutableSetOf<String>()
            for (item in items) {
                // Refused before downloading: pick would turn it down afterwards, leaving a download that never takes over.
                // Its row already says it is too big, so setup just returns to the Download button.
                if (!ModelSlotSelection.fits(item.id, slotSelection.fitBudget(state.value.fitBudget.totalMemBytes))) {
                    state.update { it.copy(setupStarted = false) }
                    return false
                }
                if (modelManager.getModel(item.id)?.status != ModelStatus.READY) {
                    current = item.id
                    val size = slotSelection.deliverables(item.type).firstOrNull { it.id == item.id }?.sizeBytes ?: 0L
                    // A resume picks up the bytes an earlier try left (#664), so the bar starts there, not at zero.
                    val onDisk = modelManager.bytesOnDisk(item.id)
                    val percent = if (size > 0) (onDisk * 100 / size).toInt() else 0
                    state.update { it.copy(setupDownload = ModelManager.DownloadProgress(item.id, onDisk, size, percent)) }
                    val success = modelManager.downloadModel(item.id) { progress ->
                        state.update { it.copy(setupDownload = progress) }
                    }
                    if (!success) {
                        state.update { it.copy(setupError = true, setupFailedId = item.id) }
                        return false
                    }
                }
                readyIds += item.id
                if (item.pickIntoSlot) slotSelection.pick(item.type, item.id, ModelStatus.READY, state.value.fitBudget.totalMemBytes)
            }
            // Read here rather than awaited from the collector, so the kit shows downloaded the moment it stops running.
            val models = modelManager.getAllModels().first()
            slotSelection.commitPending(models.associate { it.id to it.status } + readyIds.associateWith { ModelStatus.READY })
            state.update { it.copy(models = models, setupDownloadsReady = true) }
            return true
        } catch (cancelled: CancellationException) {
            paused = true
            throw cancelled
        } catch (_: Exception) {
            state.update { it.copy(setupError = true, setupFailedId = current) }
            return false
        } finally {
            // A pause keeps the row where it stopped, so the bar holds until the resume carries on from there.
            if (!paused) state.update { it.copy(setupDownload = null) }
        }
    }

    private fun kitItems(): List<KitItem> = buildList {
        val statuses = state.value.models.associate { it.id to it.status }
        val sourceOcrId = ModelManager.ocrModelIdFor(slotSelection.chosenSourceLanguage())
        for (type in state.value.setupTypes) {
            val id = slotSelection.chosenId(type, state.value.recommendation.id, statuses)
            add(KitItem(type, id, pickIntoSlot = true))
            if (type == ModelType.OCR && sourceOcrId != id) {
                add(KitItem(ModelType.OCR, sourceOcrId, pickIntoSlot = false))
            }
        }
    }
}
