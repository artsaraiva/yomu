package com.yomu.app.service

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Auto mode (#573): while [on], the page the screen settles on is translated with no tap. The screen has settled once
 * no frame has been drawn for [QUIET_MS]; [fingerprint] then reads the frame in front, and [translate] runs only when
 * that is a new page, so a screen redrawn without a new page, such as by a ticking clock, costs one fingerprint.
 *
 * A finished page Yomu has drawn stays until a touch clears it, and the page under it can change with no touch: a
 * volume-key turn, or a swipe through a page still translating (#613). So a screen that settles under a drawn page is
 * read too: [underDrawnPage] is the frame in front without the drawn bubbles, or null while no finished page is all
 * that covers the screen, and [clearDrawnPage] takes the page off once that frame is a new page. Clearing it redraws
 * the screen, which then settles bare and is translated.
 *
 * Back passed through to the app leaves the old bubbles over the page before just the same with auto mode off (#651),
 * so the check runs then too, though a bare screen is never read. Off, nothing translates what follows, so the drawn
 * page is not cleared but set aside by [setAsideDrawnPage] while the frame under it differs, and put back once it
 * settles on that page again: the notification shade pulled over a page covers it only for a while.
 */
class AutoMode(
    private val scope: CoroutineScope,
    private val screenIsBare: () -> Boolean,
    private val fingerprint: () -> PageFingerprint?,
    private val translate: () -> Unit,
    private val underDrawnPage: () -> PageFingerprint? = { null },
    private val clearDrawnPage: () -> Unit = {},
    private val setAsideDrawnPage: (Boolean) -> Unit = {}
) {
    var on = false
        set(value) {
            field = value
            if (!value) pending?.cancel()
        }

    private var pending: Job? = null
    // A tap starts its page off the main thread.
    @Volatile private var lastStarted: PageFingerprint? = null

    /**
     * Reports a frame the screen just drew; the wait for it to settle starts over, unless auto mode is off and the
     * screen is bare.
     */
    fun onFrame() {
        pending?.cancel()
        if (!on && screenIsBare()) return
        pending = scope.launch {
            delay(QUIET_MS)
            if (!screenIsBare()) {
                val under = underDrawnPage() ?: return@launch
                // With no cell left to compare, as under a kept box that is all bubble, nothing says the page changed.
                val started = lastStarted?.takeIf { under.comparableWith(it) } ?: return@launch
                val changed = under.changedShare(started) >= NEW_PAGE_SHARE
                // A page set aside before auto mode went on comes back over its own page all the same.
                if (on && changed) clearDrawnPage() else setAsideDrawnPage(changed)
                return@launch
            }
            if (!on) return@launch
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
