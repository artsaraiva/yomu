package com.yomu.app.service

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A frame auto mode captured once the screen settled. */
interface SettledFrame {
    val fingerprint: PageFingerprint
}

/**
 * Auto mode (#573): while [on], the page the screen settles on is handed to [translate] with no tap. The screen
 * has settled once no frame has been drawn for [QUIET_MS].
 */
class AutoMode<F : SettledFrame>(
    private val scope: CoroutineScope,
    private val screenIsBare: () -> Boolean,
    private val capture: suspend () -> F?,
    private val translate: (F) -> Unit
) {
    var on = false
        set(value) {
            field = value
            if (!value) pending?.cancel()
        }

    private var pending: Job? = null
    // A tap starts its page off the main thread.
    @Volatile private var lastStarted: PageFingerprint? = null

    /** Reports a frame the screen just drew; the wait for it to settle starts over. */
    fun onFrame() {
        pending?.cancel()
        if (!on) return
        pending = scope.launch {
            delay(QUIET_MS)
            if (!screenIsBare()) return@launch
            val frame = capture() ?: return@launch
            if (lastStarted?.let { frame.fingerprint.changedShare(it) < NEW_PAGE_SHARE } == true) return@launch
            started(frame.fingerprint)
            translate(frame)
        }
    }

    /** Records the page a translation started on, by a tap or by auto mode, so settling on it again starts nothing. */
    fun started(page: PageFingerprint) {
        lastStarted = page
    }

    private companion object {
        const val QUIET_MS = 500L
        const val NEW_PAGE_SHARE = 0.25f
    }
}
