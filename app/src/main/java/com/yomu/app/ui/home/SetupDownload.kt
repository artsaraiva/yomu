package com.yomu.app.ui.home

import com.yomu.app.db.entities.ModelStatus
import com.yomu.app.service.ModelManager
import com.yomu.app.service.ModelSlotSelection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update

/**
 * Setup's Download button (#464): fetches each slot's chosen model in turn and picks it, reporting every
 * step through [state]. The translation model is left out while another translator will take the pages (#536).
 */
internal class SetupDownload(
    private val modelManager: ModelManager,
    private val slotSelection: ModelSlotSelection,
    private val state: MutableStateFlow<HomeUiState>
) {
    /** True once every chosen model is downloaded and picked, with the models read back; false when one failed, or is too big and nothing more was fetched. */
    suspend fun run(): Boolean {
        state.update {
            it.copy(setupStarted = true, setupError = false, setupFailedId = null, setupDownloadsReady = false, onMeteredNetwork = modelManager.isOnMeteredNetwork())
        }
        var current: String? = null
        var paused = false
        try {
            modelManager.refreshModelList()
            for (type in state.value.setupTypes) {
                val id = slotSelection.chosenId(type, state.value.recommendation.id, state.value.models.associate { it.id to it.status })
                // Refused before downloading: pick would turn it down afterwards, leaving a download that never takes over.
                // Its row already says it is too big, so setup just returns to the Download button.
                if (!ModelSlotSelection.fits(id, slotSelection.fitBudget(state.value.fitBudget.totalMemBytes))) {
                    state.update { it.copy(setupStarted = false) }
                    return false
                }
                if (modelManager.getModel(id)?.status != ModelStatus.READY) {
                    current = id
                    val size = slotSelection.deliverables(type).firstOrNull { it.id == id }?.sizeBytes ?: 0L
                    // A resume picks up the bytes an earlier try left (#664), so the bar starts there, not at zero.
                    val onDisk = modelManager.bytesOnDisk(id)
                    val percent = if (size > 0) (onDisk * 100 / size).toInt() else 0
                    state.update { it.copy(setupDownload = ModelManager.DownloadProgress(id, onDisk, size, percent)) }
                    val success = modelManager.downloadModel(id) { progress ->
                        state.update { it.copy(setupDownload = progress) }
                    }
                    if (!success) {
                        state.update { it.copy(setupError = true, setupFailedId = id) }
                        return false
                    }
                }
                slotSelection.pick(type, id, ModelStatus.READY, state.value.fitBudget.totalMemBytes)
            }
            // Read here rather than awaited from the collector, so the kit shows downloaded the moment it stops running.
            val models = modelManager.getAllModels().first()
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
}
