package com.yomu.app.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class PaperControlsTest {
    private val palettes = listOf(DayPaper, NightPaper)

    /** The accent belongs to the 読 mark and a screen's one primary action, so no control state is drawn in it. */
    @Test
    fun `no control state is drawn in the accent`() {
        for (palette in palettes) {
            val controls = palette.controls
            val drawn = with(controls) { listOf(on, onMark, off, surface, divider, label, disabled) }
            assertFalse(palette.accent in drawn)
            assertEquals(palette.ink, controls.on)
        }
    }

    /** WCAG 1.4.11: a switch's on and off tracks, and each thumb on its track, differ by 3:1 or more in both themes. */
    @Test
    fun `a switch reads as on or off at 3 to 1 in day and night`() {
        for (palette in palettes) {
            val controls = palette.controls
            assertContrast(controls.on, controls.surface)
            assertContrast(controls.off, controls.surface)
            assertContrast(controls.onMark, controls.on)
            assertContrast(controls.on, palette.paper)
        }
    }

    @Test
    fun `the thumb crosses the track and stays inside it`() {
        val inset = (PaperSwitchSpec.HEIGHT - PaperSwitchSpec.THUMB_ON) / 2
        assertEquals(PaperSwitchSpec.HEIGHT / 2, PaperSwitchSpec.thumbCenter(0f))
        assertEquals(PaperSwitchSpec.WIDTH - inset, PaperSwitchSpec.thumbCenter(1f) + PaperSwitchSpec.thumbDiameter(1f) / 2)
        assertTrue(PaperSwitchSpec.thumbDiameter(0f) < PaperSwitchSpec.thumbDiameter(1f))
    }

    private fun assertContrast(foreground: Int, background: Int) {
        val light = luminance(foreground)
        val dark = luminance(background)
        val ratio = (maxOf(light, dark) + 0.05) / (minOf(light, dark) + 0.05)
        assertTrue("${foreground.toUInt().toString(16)} on ${background.toUInt().toString(16)}: $ratio < 3", ratio >= 3.0)
    }

    private fun luminance(color: Int): Double {
        val channels = listOf(16, 8, 0).map { shift ->
            val value = ((color shr shift) and 255) / 255.0
            if (value <= 0.04045) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
        }
        return channels[0] * 0.2126 + channels[1] * 0.7152 + channels[2] * 0.0722
    }
}
