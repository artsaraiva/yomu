package com.yomu.app.ui.theme

import android.graphics.Bitmap
import android.graphics.Canvas
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PaperSwitchDrawableTest {
    private val controls = DayPaper.controls
    private val switch = PaperSwitchDrawable(density = 1f, colors = controls)

    @Test
    fun `an off switch is an outlined track with its thumb at the start`() {
        val pixels = switch.drawn()

        assertEquals(controls.off, pixels.getPixel(1, 16))
        assertEquals(controls.off, pixels.getPixel(16, 16))
        assertEquals(controls.surface, pixels.getPixel(36, 16))
    }

    @Test
    fun `an on switch is a track filled with ink with its thumb at the end`() {
        switch.state = intArrayOf(android.R.attr.state_checked)

        val pixels = switch.drawn()

        assertEquals(controls.on, pixels.getPixel(1, 16))
        assertEquals(controls.on, pixels.getPixel(16, 16))
        assertEquals(controls.onMark, pixels.getPixel(36, 16))
    }

    @Test
    fun `it redraws only when the checked state changes`() {
        assertTrue(switch.setState(intArrayOf(android.R.attr.state_checked)))
        assertFalse(switch.setState(intArrayOf(android.R.attr.state_checked, android.R.attr.state_pressed)))
        assertTrue(switch.setState(intArrayOf()))
    }

    @Test
    fun `it is as large as the switch it draws`() {
        val dense = PaperSwitchDrawable(density = 2f, colors = controls)

        assertEquals(104, dense.intrinsicWidth)
        assertEquals(64, dense.intrinsicHeight)
    }

    private fun PaperSwitchDrawable.drawn(): Bitmap {
        setBounds(0, 0, intrinsicWidth, intrinsicHeight)
        return Bitmap.createBitmap(intrinsicWidth, intrinsicHeight, Bitmap.Config.ARGB_8888).also { draw(Canvas(it)) }
    }
}
