package com.yomu.app.ui.theme

import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The error card tells a screen reader it appeared, without the screen asking (#638). */
@RunWith(RobolectricTestRunner::class)
class PaperStatesTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `the error card's message is a polite live region`() {
        compose.setContent { YomuTheme { PaperError(MESSAGE) {} } }

        assertEquals(LiveRegionMode.Polite, liveRegionAround(MESSAGE))
    }

    @Test
    fun `Try again sits outside the live region, so a change to it isn't read out`() {
        compose.setContent { YomuTheme { PaperError(MESSAGE) {} } }

        assertNull(liveRegionAround("Try again"))
    }

    private fun liveRegionAround(text: String): LiveRegionMode? =
        generateSequence(compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()) { it.parent }
            .firstNotNullOfOrNull { it.config.getOrNull(SemanticsProperties.LiveRegion) }

    private companion object {
        const val MESSAGE = "Couldn't load recent translations."
    }
}
