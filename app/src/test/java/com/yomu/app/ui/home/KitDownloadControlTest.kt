package com.yomu.app.ui.home

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Setup's kit download pauses when the connection may cost data, until the reader agrees or Wi-Fi returns (#658). */
class KitDownloadControlTest {
    private val state = MutableStateFlow(HomeUiState())
    private var starts = 0
    private var cancels = 0
    private var finish = CompletableDeferred<Unit>()
    private val watching = mutableListOf<Boolean>()

    private fun TestScope.control() = KitDownloadControl(backgroundScope, state, { watching += it }) {
        starts++
        state.update { it.copy(setupStarted = true) }
        try {
            finish.await()
        } finally {
            if (!finish.isCompleted) cancels++
        }
    }

    private fun TestScope.downloadingOnWifi(): KitDownloadControl = control().also {
        it.start()
        runCurrent()
    }

    @Test
    fun `losing Wi-Fi mid-download pauses it`() = runTest {
        val control = downloadingOnWifi()

        control.networkChanged(metered = true)
        runCurrent()

        assertTrue(state.value.setupPaused)
        assertEquals(1, cancels)
        assertEquals(KitStage.Paused, state.value.kitStage())
    }

    @Test
    fun `Continue resumes on the metered connection and a flapping one doesn't pause it again`() = runTest {
        val control = downloadingOnWifi()
        control.networkChanged(metered = true)
        runCurrent()

        control.continueOnMeteredData()
        runCurrent()
        assertFalse(state.value.setupPaused)
        assertEquals(2, starts)

        control.networkChanged(metered = false)
        control.networkChanged(metered = true)
        runCurrent()
        assertFalse(state.value.setupPaused)
        assertEquals(1, cancels)
        assertEquals(2, starts)
    }

    @Test
    fun `Wi-Fi coming back resumes a paused download without asking`() = runTest {
        val control = downloadingOnWifi()
        control.networkChanged(metered = true)
        runCurrent()

        control.networkChanged(metered = false)
        runCurrent()

        assertFalse(state.value.setupPaused)
        assertEquals(2, starts)
        // The reader never agreed, so losing Wi-Fi again pauses again.
        control.networkChanged(metered = true)
        runCurrent()
        assertTrue(state.value.setupPaused)
    }

    @Test
    fun `Download tapped under the data-limit warning doesn't pause on that connection`() = runTest {
        state.value = HomeUiState(onMeteredNetwork = true)
        val control = control()
        control.start()
        runCurrent()

        control.networkChanged(metered = true)
        runCurrent()

        assertFalse(state.value.setupPaused)
        assertEquals(0, cancels)
    }

    @Test
    fun `the network is watched from the download's start until it ends, paused included`() = runTest {
        val control = downloadingOnWifi()
        control.networkChanged(metered = true)
        runCurrent()
        assertEquals(listOf(true), watching)

        control.networkChanged(metered = false)
        runCurrent()
        finish.complete(Unit)
        runCurrent()

        assertEquals(false, watching.last())
    }

    @Test
    fun `a metered connection after the download ends changes nothing`() = runTest {
        val control = downloadingOnWifi()
        finish.complete(Unit)
        runCurrent()

        control.networkChanged(metered = true)
        runCurrent()

        assertFalse(state.value.setupPaused)
        assertTrue(state.value.onMeteredNetwork)
    }
}
