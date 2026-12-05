package com.yomu.app.overlay

import android.widget.RadioButton
import android.widget.Switch
import com.yomu.app.ui.theme.NightPaper
import com.yomu.app.ui.theme.PaperSwitchDrawable
import com.yomu.app.ui.theme.controls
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
}
