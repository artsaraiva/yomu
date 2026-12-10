package com.yomu.app.ui.home

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Why setup's kit download is paused (#658). */
enum class KitPause {
    /** The connection may have a data limit: waits for Wi-Fi, or for the reader to Continue. */
    DataLimit,

    /** There is no connection: waits for one, without asking. */
    Offline
}

/**
 * Runs setup's kit [download], which returns whether every model came in, and pauses it on a connection that may have a
 * data limit until the reader agrees, or on none until one returns (#658). Continue holds for the rest of the download,
 * so a flapping connection doesn't ask again; Wi-Fi coming back resumes without asking. [watchNetwork] is told to start
 * watching when a download starts and to stop once it ends, so a paused download still hears a connection come back
 * while Yomu is behind another app.
 *
 * A resume starts the model it stopped in over, since model downloads don't pick up a partial file.
 */
internal class KitDownloadControl(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<HomeUiState>,
    private val watchNetwork: (Boolean) -> Unit,
    private val download: suspend () -> Boolean
) {
    private var job: Job? = null
    private var agreed = false
    private var connection: Connection? = null

    /** Runs out after a failure the network may yet explain; until then a pausing report turns the failure into a pause. */
    private var failureGrace: Job? = null

    /** Download or Try again. Tapped under the data-limit warning, it already agrees to spend this connection's data. */
    fun start() {
        if (job?.isActive == true) return
        agreed = state.value.onMeteredNetwork
        resume()
    }

    /** The connection now: pauses a download it should, and resumes a paused one it no longer should. */
    fun networkChanged(now: Connection) {
        connection = now
        state.update { it.copy(onMeteredNetwork = now == Connection.Metered) }
        val pause = pauseFor(now)
        when {
            pause == null -> if (state.value.setupPause != null) resume()
            job?.isActive == true -> {
                hold(pause)
                job?.cancel()
            }
            // The socket on a lost network can fail before the callback reaches the main thread.
            state.value.setupPause != null || (failureGrace?.isActive == true && state.value.setupError) -> hold(pause)
        }
    }

    /** The data-limit pause's Continue: spend this connection's data for the rest of the download. */
    fun continueOnMeteredData() {
        if (state.value.setupPause != KitPause.DataLimit) return
        agreed = true
        resume()
    }

    private fun pauseFor(now: Connection?): KitPause? = when (now) {
        Connection.Offline -> KitPause.Offline
        Connection.Metered -> if (agreed) null else KitPause.DataLimit
        Connection.Unmetered, null -> null
    }

    /** Pauses for [pause], clearing a failure the lost network caused, and keeps watching for a connection to resume on. */
    private fun hold(pause: KitPause) {
        failureGrace?.cancel()
        state.update { it.copy(setupPause = pause, setupError = false, setupFailedId = null) }
    }

    private fun resume() {
        failureGrace?.cancel()
        state.update { it.copy(setupPause = null) }
        val previous = job
        job = scope.launch {
            // A cancelled model download deletes its partial files, which must not race the one starting over.
            previous?.join()
            val done = download()
            val pause = pauseFor(connection)
            when {
                // A model too big to download ends without an error, and no network explains it.
                done || !state.value.setupError -> watchNetwork(false)
                pause != null -> hold(pause)
                else -> failureGrace = scope.launch {
                    delay(FAILURE_GRACE_MS)
                    watchNetwork(false)
                }
            }
        }
        // After the launch: the watch's first report then finds the download running, and pauses it if it should.
        watchNetwork(true)
    }

    private companion object {
        /** How long after a failure a report that the network was lost still explains it. */
        const val FAILURE_GRACE_MS = 10_000L
    }
}
