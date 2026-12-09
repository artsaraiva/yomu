package com.yomu.app.ui.theme

import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A paper shadow always darkens what it falls on, in every palette (#649). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class PaperShadowTest {
    @Test
    fun `a card's shadow darkens paper and raised paper, in every palette`() {
        PALETTES.forEach { colors ->
            assertDarkens(colors, colors.paper, atLeast = CARD_STEP)
            assertDarkens(colors, colors.paperRaised, atLeast = CARD_STEP)
        }
    }

    @Test
    fun `an overlay control's shadow shows on a white page and on the panel's raised paper, in every palette`() {
        PALETTES.forEach { colors ->
            assertDarkens(colors, Color.WHITE, atLeast = OVERLAY_STEP)
            assertDarkens(colors, colors.paperRaised, atLeast = OVERLAY_STEP)
        }
    }

    @Test
    fun `a shadow never turns a white page into a dark band, in every palette`() {
        PALETTES.forEach { colors -> assertDarkens(colors, Color.WHITE, atMost = WHITE_CEILING) }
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

    /**
     * Fails unless [colors]' shadow, laid over the opaque [under], makes it darker by between [atLeast] and [atMost]
     * units of lightness.
     */
    private fun assertDarkens(colors: YomuColors, under: Int, atLeast: Double = 0.0, atMost: Double = 100.0) {
        val drop = lightness(under) - lightness(over(colors.shadow, under))
        val message = "shadow #%08X over #%06X darkens it by %.1f L*, outside %.1f to %.1f"
        assertTrue(message.format(colors.shadow, under and 0xFFFFFF, drop, atLeast, atMost), drop in atLeast..atMost)
    }

    private companion object {
        /**
         * Both palettes, and a night palette that is not [NightPaper] itself, as retuning one of its colours would
         * make it: the shadow must follow the palette's paper and ink, not its name.
         */
        val PALETTES = listOf(DayPaper, NightPaper, NightPaper.copy(accent = 0xFFE8663F.toInt()))

        /**
         * The least a card's shadow darkens `paper` or `paperRaised`, in L* ([lightness]). Two patches side by side
         * look different from a colour difference of about 2.3, so 3 is just past that. A card's shadow is 3 dp deep,
         * wide enough to be seen at that step.
         */
        const val CARD_STEP = 3.0

        /**
         * The least an overlay control's shadow darkens a white manga page, or the panel's raised paper under its
         * buttons, in L*: about twice [CARD_STEP], because that shadow is a strip only 1 dp deep, and a thin mark
         * needs more difference to be seen than a broad one. Night `ink` at 12%, the shadow before #649, darkened
         * white by 1.
         */
        const val OVERLAY_STEP = 5.0

        /**
         * The most a shadow darkens a white page, in L*. A page at 60 is still on the light side of mid-grey (50),
         * so the shadow reads as a shade of the page, not a dark band of its own. One colour serves every background,
         * so this also caps how dark the shadow gets on night paper. Opaque black would darken white by 100.
         */
        const val WHITE_CEILING = 40.0
    }
}
