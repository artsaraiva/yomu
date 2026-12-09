package com.yomu.app.overlay

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.util.TypedValue
import android.widget.Button
import android.widget.RadioButton
import android.widget.Switch
import com.yomu.app.ui.theme.DayPaper
import com.yomu.app.ui.theme.NightPaper
import com.yomu.app.ui.theme.PaperSwitchDrawable
import com.yomu.app.ui.theme.controls
import com.yomu.app.ui.theme.shadow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class PanelControlStyleTest {
    private val context = RuntimeEnvironment.getApplication()

    /** The drawing changes and the widget doesn't, so a screen reader still says "switch, on" or "off". */
    @Test
    fun `a panel switch wears the paper switch and stays a switch a finger tall`() {
        val switch = Switch(context).apply { styleAsPanelSwitch("Auto mode") }

        assertTrue(switch.trackDrawable is PaperSwitchDrawable)
        assertNull(switch.thumbDrawable)
        assertEquals("Auto mode", switch.contentDescription)
        assertEquals(Switch::class.java.name, switch.accessibilityClassName)
        assertTrue(switch.minHeight >= 48)
    }

    @Test
    fun `a panel switch turns its drawing on and off with its checked state`() {
        val switch = Switch(context).apply { styleAsPanelSwitch("Auto mode") }
        val drawing = switch.trackDrawable as PaperSwitchDrawable

        switch.isChecked = true
        assertEquals(1f, drawing.fraction)

        switch.isChecked = false
        assertEquals(0f, drawing.fraction)
    }

    @Test
    fun `a panel switch is redrawn in the theme's colours`() {
        val switch = Switch(context).apply { styleAsPanelSwitch("Auto mode") }

        switch.applyPaperColors(NightPaper)

        assertEquals(NightPaper.controls, (switch.trackDrawable as PaperSwitchDrawable).colors)
    }

    @Test
    fun `a panel radio is ink when checked, muted when not and fainter when it can't be picked`() {
        val radio = RadioButton(context).apply { applyPaperColors(NightPaper) }
        val tint = checkNotNull(radio.buttonTintList)
        val enabled = android.R.attr.state_enabled

        assertEquals(NightPaper.ink, tint.getColorForState(intArrayOf(enabled, android.R.attr.state_checked), 0))
        assertEquals(NightPaper.inkMuted, tint.getColorForState(intArrayOf(enabled), 0))
        assertEquals(NightPaper.controls.disabled, tint.getColorForState(intArrayOf(), 0))
    }

    private fun Button.layer(index: Int) = (background.current as LayerDrawable).getDrawable(index) as GradientDrawable

    private fun Button.fill() = layer(1).color?.defaultColor

    private fun Button.shadow() = layer(0).color?.defaultColor

    /**
     * A muted label alone left a disabled action looking like an enabled one (#625); it also drops its raised paper. The
     * outline's colour and width are drawn and checked in `OverlayPaperTest`.
     */
    @Test
    fun `a disabled panel button lies flat with no fill or shadow and a muted label, in both themes`() {
        listOf(DayPaper, NightPaper).forEach { colors ->
            val button = Button(context).apply {
                styleAsPanelControl("Translate again") {}
                paintAsPanelButton(colors)
            }
            assertEquals(colors.paperRaised, button.fill())
            assertEquals(colors.shadow, button.shadow())
            assertEquals(colors.ink, button.currentTextColor)

            button.isEnabled = false

            assertEquals(Color.TRANSPARENT, button.fill())
            assertEquals(Color.TRANSPARENT, button.shadow())
            assertEquals(colors.inkMuted, button.currentTextColor)
            assertEquals(0f, button.elevation)
        }
    }

    @Test
    fun `a panel button casts the overlay's hard shadow and loses it while pressed`() {
        val button = Button(context).apply {
            styleAsPanelControl("Translate again") {}
            paintAsPanelButton(DayPaper)
        }
        assertEquals(DayPaper.shadow, button.shadow())

        button.isPressed = true

        assertEquals(Color.TRANSPARENT, button.shadow())
        assertEquals(DayPaper.paperRaised, button.fill())
    }

    @Test
    fun `a panel glyph button is a finger wide with a glyph larger than a label`() {
        val button = Button(context).apply { styleAsPanelGlyph("+") {} }
        val metrics = context.resources.displayMetrics

        assertTrue(button.minWidth >= TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 48f, metrics))
        assertTrue(button.minHeight >= TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 48f, metrics))
        assertTrue(button.textSize >= TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 22f, metrics))
    }
}
