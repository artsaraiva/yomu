package com.yomu.app.service

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Auto mode (#573): while [on], the page the screen settles on is translated with no tap. The screen has settled once
 * no frame has been drawn for [QUIET_MS]; [fingerprint] then reads the frame in front, and [translate] runs only when
 * that is a new page, so a screen redrawn without a new page, such as by a ticking clock, costs one fingerprint.
 */
class AutoMode(
    private val scope: CoroutineScope,
    private val screenIsBare: () -> Boolean,
    private val fingerprint: () -> PageFingerprint?,
    private val translate: () -> Unit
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
            val page = fingerprint() ?: return@launch
            if (lastStarted?.let { page.changedShare(it) < NEW_PAGE_SHARE } == true) return@launch
            started(page)
            translate()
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
