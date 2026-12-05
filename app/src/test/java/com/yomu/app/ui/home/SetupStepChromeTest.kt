package com.yomu.app.ui.home

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import com.yomu.app.ui.theme.DayPaper
import com.yomu.app.ui.theme.NightPaper
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/** Each open step has one action in the accent (#630); its label has to stay readable on that fill. */
class SetupStepChromeTest {
    /** WCAG AA: 4.5:1 for text, 3:1 for large text (24sp, or 18.66sp bold). */
    @Test
    fun `the primary action's label meets AA on the accent in day and night`() {
        val required = if (PrimaryActionLabel.isLargeText()) 3.0 else 4.5
        for (palette in listOf(DayPaper, NightPaper)) {
            val ratio = contrast(palette.onAccent, palette.accent)
            assertTrue("${palette.onAccent.toUInt().toString(16)} on ${palette.accent.toUInt().toString(16)}: $ratio < $required", ratio >= required)
        }
    }

    private fun TextStyle.isLargeText(): Boolean {
        val bold = (fontWeight ?: FontWeight.Normal) >= FontWeight.Bold
        return fontSize.value >= 24f || (bold && fontSize.value >= 18.66f)
    }

    private fun contrast(foreground: Int, background: Int): Double {
        val light = luminance(foreground)
        val dark = luminance(background)
        return (maxOf(light, dark) + 0.05) / (minOf(light, dark) + 0.05)
    }

    private fun luminance(color: Int): Double {
        val channels = listOf(16, 8, 0).map { shift ->
            val value = ((color shr shift) and 255) / 255.0
            if (value <= 0.04045) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
        }
        return channels[0] * 0.2126 + channels[1] * 0.7152 + channels[2] * 0.0722
    }
}
