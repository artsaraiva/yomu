package com.yomu.app.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The error card tells a screen reader it appeared, once, without the screen asking (#638). */
@RunWith(RobolectricTestRunner::class)
class PaperStatesTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `the error card's message is a polite live region`() {
        compose.setContent { YomuTheme { PaperError(MESSAGE) {} } }
        assertNull("not in the frame it appears, which a screen reader doesn't read", liveRegionAround(MESSAGE))

        compose.mainClock.advanceTimeBy(ON_SCREEN_MS)

        assertEquals(LiveRegionMode.Polite, liveRegionAround(MESSAGE))
    }

    @Test
    fun `Try again sits outside the live region, so a change to it isn't read out`() {
        compose.setContent { YomuTheme { PaperError(MESSAGE) {} } }
        compose.mainClock.advanceTimeBy(ON_SCREEN_MS)

        assertNull(liveRegionAround("Try again"))
    }

    @Test
    fun `a card brought back after rotation isn't read again`() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent { YomuTheme { PaperError(MESSAGE) {} } }
        compose.mainClock.advanceTimeBy(ON_SCREEN_MS)

        restoration.emulateSavedInstanceStateRestore()
        compose.mainClock.advanceTimeBy(ON_SCREEN_MS)

        assertNull(liveRegionAround(MESSAGE))
    }

    @Test
    fun `a failure after Try again is read like the first`() {
        var failed by mutableStateOf(true)
        compose.setContent { YomuTheme { if (failed) PaperError(MESSAGE) { failed = false } else PaperLoading() } }
        compose.onNodeWithText("Try again").performClick()
        compose.onNodeWithText("Loading…").assertExists()

        failed = true
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(ON_SCREEN_MS)

        assertEquals(LiveRegionMode.Polite, liveRegionAround(MESSAGE))
    }

    private fun liveRegionAround(text: String): LiveRegionMode? =
        generateSequence(compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()) { it.parent }
            .firstNotNullOfOrNull { it.config.getOrNull(SemanticsProperties.LiveRegion) }

    private companion object {
        const val MESSAGE = "Couldn't load recent translations."
        const val ON_SCREEN_MS = 1_000L
    }
}
