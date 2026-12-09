package com.yomu.app.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Test

class PaperShadowTest {
    @Test
    fun `a shadow is the mode's ink at 12 percent, by day and by night`() {
        listOf(DayPaper, NightPaper).forEach { colors ->
            assertEquals(colors.ink and 0xFFFFFF, colors.shadow and 0xFFFFFF)
            assertEquals(31, colors.shadow ushr 24)
        }
    }

    @Test
    fun `each level's shadow lies right by half its offset and down by all of it`() {
        assertEquals(1.5f, PaperElevation.Card.shadowX)
        assertEquals(3f, PaperElevation.Card.shadowY)
        assertEquals(2.5f, PaperElevation.Popup.shadowX)
        assertEquals(5f, PaperElevation.Popup.shadowY)
        assertEquals(0.5f, PaperElevation.OverlayControl.shadowX)
        assertEquals(1f, PaperElevation.OverlayControl.shadowY)
    }

    @Test
    fun `the page casts no shadow`() {
        assertEquals(0f, PaperElevation.Page.shadowX)
        assertEquals(0f, PaperElevation.Page.shadowY)
    }
}
