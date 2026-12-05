package com.yomu.app.overlay

import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** An overlay window takes focus, and with it Back, only while it needs it, and the keyboard only while typing (#553, #626). */
@RunWith(RobolectricTestRunner::class)
class WindowInputTest {
    private val params = WindowManager.LayoutParams().apply { flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE }

    @Test
    fun `taking nothing leaves focus and the keyboard with the reading app`() {
        params.take(WindowInput.Keyboard)

        params.take(WindowInput.None)

        assertFalse(focusable())
        assertFalse(WindowManager.LayoutParams.mayUseInputMethod(params.flags))
    }

    @Test
    fun `taking back takes focus but never the keyboard`() {
        params.take(WindowInput.Back)

        assertTrue(focusable())
        assertFalse(WindowManager.LayoutParams.mayUseInputMethod(params.flags))
    }

    @Test
    @Config(sdk = [34])
    fun `taking the keyboard shows it and lifts the window clear of it`() {
        params.take(WindowInput.Keyboard)

        assertTrue(WindowManager.LayoutParams.mayUseInputMethod(params.flags))
        assertEquals(
            WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE,
            params.softInputMode and WindowManager.LayoutParams.SOFT_INPUT_MASK_STATE
        )
        assertTrue(params.fitInsetsTypes and WindowInsets.Type.ime() != 0)
    }

    /** A focusable window catches every touch on the screen unless told otherwise; this one must leave the ones beside it. */
    @Test
    fun `touches beside the window reach the windows below whatever it takes`() {
        for (input in WindowInput.entries) {
            params.take(input)

            assertTrue("$input", params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL != 0)
        }
    }

    @Test
    fun `the window is laid out again only when what it takes changes`() {
        val windows = mock(WindowManager::class.java)
        val view = View(RuntimeEnvironment.getApplication())
        params.take(WindowInput.None)

        windows.setInput(view, params, WindowInput.None)
        verify(windows, never()).updateViewLayout(view, params)
        windows.setInput(view, params, WindowInput.Back)
        windows.setInput(view, params, WindowInput.Back)

        verify(windows, times(1)).updateViewLayout(view, params)
    }

    private fun focusable(): Boolean = params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE == 0
}
