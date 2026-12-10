package com.yomu.app.ui.home

import com.yomu.app.ui.home.Connection.Metered
import com.yomu.app.ui.home.Connection.Offline
import com.yomu.app.ui.home.Connection.Unmetered
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** Setup's kit download pauses on a connection that may cost data or on none, until the reader agrees or one returns (#658). */
class KitDownloadControlTest {
    private val state = MutableStateFlow(HomeUiState())
    private var starts = 0
    private var cancels = 0
    private var finish = CompletableDeferred<Boolean>()
    private val watching = mutableListOf<Boolean>()

    /** Each run waits on [finish]; a false one fails the way SetupDownload does, with an error in the state. */
    private fun TestScope.control() = KitDownloadControl(backgroundScope, state, { watching += it }) {
        starts++
        state.update { it.copy(setupStarted = true, setupError = false) }
        try {
            finish.await().also { done -> if (!done) state.update { it.copy(setupError = true, setupFailedId = "translator") } }
        } finally {
            if (!finish.isCompleted) cancels++
        }
    }

    private fun TestScope.downloadingOnWifi(): KitDownloadControl = control().also {
        it.start()
        runCurrent()
    }

    private fun TestScope.fail() {
        finish.complete(false)
        runCurrent()
        finish = CompletableDeferred()
    }

    @Test
    fun `losing Wi-Fi to mobile data mid-download pauses it for the data limit`() = runTest {
        val control = downloadingOnWifi()

        control.networkChanged(Metered)
        runCurrent()

        assertEquals(KitPause.DataLimit, state.value.setupPause)
        assertEquals(1, cancels)
        assertEquals(KitStage.Paused(KitPause.DataLimit), state.value.kitStage())
    }

    @Test
    fun `Continue resumes on the metered connection and a flapping one doesn't pause it again`() = runTest {
        val control = downloadingOnWifi()
        control.networkChanged(Metered)
        runCurrent()

        control.continueOnMeteredData()
        runCurrent()
        assertNull(state.value.setupPause)
        assertEquals(2, starts)

        control.networkChanged(Unmetered)
        control.networkChanged(Metered)
        runCurrent()
        assertNull(state.value.setupPause)
        assertEquals(1, cancels)
        assertEquals(2, starts)
    }

    @Test
    fun `Wi-Fi coming back resumes a paused download without asking`() = runTest {
        val control = downloadingOnWifi()
        control.networkChanged(Metered)
        runCurrent()

        control.networkChanged(Unmetered)
        runCurrent()

        assertNull(state.value.setupPause)
        assertEquals(2, starts)
        // The reader never agreed, so losing Wi-Fi again pauses again.
        control.networkChanged(Metered)
        runCurrent()
        assertEquals(KitPause.DataLimit, state.value.setupPause)
    }

    @Test
    fun `Download tapped under the data-limit warning doesn't pause on that connection`() = runTest {
        state.value = HomeUiState(onMeteredNetwork = true)
        val control = control()
        control.start()
        runCurrent()

        control.networkChanged(Metered)
        runCurrent()

        assertNull(state.value.setupPause)
        assertEquals(0, cancels)
    }

    @Test
    fun `a download that fails just before the metered report pauses instead of failing`() = runTest {
        val control = downloadingOnWifi()
        // The socket on the lost Wi-Fi fails before the network callback reaches the main thread.
        fail()

        control.networkChanged(Metered)
        runCurrent()

        assertEquals(KitPause.DataLimit, state.value.setupPause)
        assertFalse(state.value.setupError)
        assertNull(state.value.setupFailedId)
        control.networkChanged(Unmetered)
        runCurrent()
        assertEquals(2, starts)
    }

    @Test
    fun `a download refused as too big stays on Change translator when the network changes`() = runTest {
        val control = KitDownloadControl(backgroundScope, state, { watching += it }) {
            // SetupDownload's too-big refusal: not started, no error.
            state.update { it.copy(setupStarted = false) }
            false
        }
        control.start()
        runCurrent()

        control.networkChanged(Metered)
        control.networkChanged(Offline)
        runCurrent()

        assertNull(state.value.setupPause)
        assertEquals(false, watching.last())
    }

    @Test
    fun `a failure on a metered connection the reader agreed to stays a failure`() = runTest {
        val control = downloadingOnWifi()
        control.networkChanged(Metered)
        control.continueOnMeteredData()
        runCurrent()
        control.networkChanged(Offline)
        runCurrent()
        control.networkChanged(Metered)
        runCurrent()

        // Agreed, so this metered connection carries on; its failure is a real one.
        fail()
        assertEquals(true, state.value.setupError)
        assertNull(state.value.setupPause)
    }

    @Test
    fun `losing every connection pauses without asking, and any connection back resumes it`() = runTest {
        val control = downloadingOnWifi()

        control.networkChanged(Offline)
        runCurrent()
        assertEquals(KitPause.Offline, state.value.setupPause)
        assertFalse(state.value.onMeteredNetwork)

        // Continue isn't offered offline, and a stray call records nothing.
        control.continueOnMeteredData()
        runCurrent()
        assertEquals(KitPause.Offline, state.value.setupPause)
        assertEquals(1, starts)

        control.networkChanged(Unmetered)
        runCurrent()
        assertNull(state.value.setupPause)
        assertEquals(2, starts)
    }

    @Test
    fun `a metered connection returning after offline asks about the data limit`() = runTest {
        val control = downloadingOnWifi()
        control.networkChanged(Offline)
        runCurrent()

        control.networkChanged(Metered)
        runCurrent()

        assertEquals(KitPause.DataLimit, state.value.setupPause)
        assertEquals(1, starts)
    }

    @Test
    fun `agreeing covers only this download, so Try again on Wi-Fi asks again`() = runTest {
        val control = downloadingOnWifi()
        control.networkChanged(Metered)
        control.continueOnMeteredData()
        runCurrent()
        control.networkChanged(Unmetered)
        fail()
        runCurrent()

        control.start()
        runCurrent()
        control.networkChanged(Metered)
        runCurrent()

        assertEquals(KitPause.DataLimit, state.value.setupPause)
    }

    @Test
    fun `the network is watched from the download's start until it ends, paused included`() = runTest {
        val control = downloadingOnWifi()
        control.networkChanged(Metered)
        runCurrent()
        assertEquals(listOf(true), watching)

        control.networkChanged(Unmetered)
        runCurrent()
        finish.complete(true)
        runCurrent()

        assertEquals(false, watching.last())
    }

    @Test
    fun `a metered connection after the download ends changes nothing`() = runTest {
        val control = downloadingOnWifi()
        finish.complete(true)
        runCurrent()

        control.networkChanged(Metered)
        runCurrent()

        assertNull(state.value.setupPause)
        assertEquals(true, state.value.onMeteredNetwork)
    }
}
