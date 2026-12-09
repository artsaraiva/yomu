package com.yomu.app.ui.theme

import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A paper shadow always darkens what it falls on, by day and by night (#649). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class PaperShadowTest {
    @Test
    fun `a shadow darkens paper and raised paper, by day and by night`() {
        listOf(DayPaper, NightPaper).forEach { colors ->
            assertDarkens(colors.shadow, colors.paper, ON_PAPER)
            assertDarkens(colors.shadow, colors.paperRaised, ON_PAPER)
        }
    }

    @Test
    fun `an overlay control's shadow shows on a white manga page, by day and by night`() {
        listOf(DayPaper, NightPaper).forEach { colors -> assertDarkens(colors.shadow, Color.WHITE, ON_PAGE) }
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

    /** Fails unless [shadow], laid over the opaque [under], is at least [step] units of lightness darker than it. */
    private fun assertDarkens(shadow: Int, under: Int, step: Double) {
        val drop = lightness(under) - lightness(over(shadow, under))
        val message = "shadow #%08X over #%06X darkens it by %.1f L*, less than %.1f"
        assertTrue(message.format(shadow, under and 0xFFFFFF, drop, step), drop >= step)
    }

    private companion object {
        /**
         * The least a shadow darkens `paper` or `paperRaised`, in L* ([lightness]). Two patches side by side look
         * different from a colour difference of about 2.3, so 3 is just past that. Card and popup shadows are 3 to 5 dp
         * deep, wide enough to be seen at that step.
         */
        const val ON_PAPER = 3.0

        /**
         * The least an overlay control's shadow darkens a white manga page, in L*: about twice the step that shows
         * between two patches, because that shadow is a strip only 1 dp deep, and a thin mark needs more difference
         * to be seen than a broad one. Night `ink` at 12%, the shadow before #649, darkened white by 1.
         */
        const val ON_PAGE = 5.0
    }
}
