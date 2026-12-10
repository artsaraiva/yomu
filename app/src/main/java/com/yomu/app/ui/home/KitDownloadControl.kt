package com.yomu.app.ui.home

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

/**
 * Runs setup's kit [download] and holds it off a connection that may have a data limit until the reader agrees (#658).
 * Losing Wi-Fi mid-download pauses it; Continue resumes it and holds for the rest of the download, so a flapping
 * connection doesn't ask again; Wi-Fi coming back resumes it without asking. [watchNetwork] is told to start watching
 * when a download starts and to stop when it ends, so a paused download still hears Wi-Fi come back while Yomu is behind
 * another app.
 *
 * A resume starts the model it stopped in over, since model downloads don't pick up a partial file.
 */
internal class KitDownloadControl(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<HomeUiState>,
    private val watchNetwork: (Boolean) -> Unit,
    private val download: suspend () -> Unit
) {
    private var job: Job? = null
    private var agreed = false

    /** Download or Try again. Tapped under the data-limit warning, it already agrees to spend this connection's data. */
    fun start() {
        if (job?.isActive == true) return
        agreed = state.value.onMeteredNetwork
        resume()
    }

    /** Whether the network may have a data limit now: pauses a download the reader hasn't agreed to, resumes on Wi-Fi. */
    fun networkChanged(metered: Boolean) {
        state.update { it.copy(onMeteredNetwork = metered) }
        when {
            metered && !agreed && job?.isActive == true -> {
                // Before the cancel, so the download ending sees it paused and keeps watching for Wi-Fi.
                state.update { it.copy(setupPaused = true) }
                job?.cancel()
            }
            !metered && state.value.setupPaused -> resume()
        }
    }

    /** The paused card's Continue: spend this connection's data for the rest of the download. */
    fun continueOnMeteredData() {
        if (!state.value.setupPaused) return
        agreed = true
        resume()
    }

    private fun resume() {
        state.update { it.copy(setupPaused = false) }
        val previous = job
        job = scope.launch {
            // A cancelled model download deletes its partial files, which must not race the one starting over.
            previous?.join()
            try {
                download()
            } finally {
                // A paused download ends after the next one starts, so only the latest may stop the watch.
                if (job === coroutineContext.job && !state.value.setupPaused) watchNetwork(false)
            }
        }
        // After the launch: the watch's first report then finds the download running, and pauses it if it should.
        watchNetwork(true)
    }
}
