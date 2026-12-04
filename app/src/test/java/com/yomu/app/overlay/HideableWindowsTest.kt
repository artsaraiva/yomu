package com.yomu.app.overlay

import android.view.View
import android.view.WindowManager
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.inOrder
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoMoreInteractions
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The windows that belong on the manga page come off the screen over Yomu's own screens and go back as they were (#617). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HideableWindowsTest {
    private val real = mock(WindowManager::class.java)
    private val windows = HideableWindows(real)
    private val button = View(RuntimeEnvironment.getApplication())
    private val page = View(RuntimeEnvironment.getApplication())
    private val buttonParams = WindowManager.LayoutParams()
    private val pageParams = WindowManager.LayoutParams()

    @Test
    fun `a window added while nothing is hidden goes straight to the screen`() {
        windows.addView(button, buttonParams)

        verify(real).addView(button, buttonParams)
    }

    @Test
    fun `hiding takes every window off the screen`() {
        windows.addView(button, buttonParams)
        windows.addView(page, pageParams)

        windows.hidden = true

        verify(real).removeViewImmediate(button)
        verify(real).removeViewImmediate(page)
    }

    /** Windows stack in the order they are added, and the button must come back above the page it was above. */
    @Test
    fun `unhiding puts each window back with its own layout, in the order they were added`() {
        windows.addView(page, pageParams)
        windows.addView(button, buttonParams)
        windows.hidden = true

        windows.hidden = false

        val order = inOrder(real)
        order.verify(real).removeViewImmediate(button)
        order.verify(real).addView(page, pageParams)
        order.verify(real).addView(button, buttonParams)
    }

    /** A page that finishes while Yomu is in front must wait for the reader to go back to the manga. */
    @Test
    fun `a window added while hidden reaches the screen only once unhidden`() {
        windows.hidden = true

        windows.addView(page, pageParams)
        verify(real, never()).addView(page, pageParams)

        windows.hidden = false
        verify(real).addView(page, pageParams)
    }

    @Test
    fun `a window removed while hidden does not come back`() {
        windows.addView(page, pageParams)
        windows.hidden = true

        windows.removeView(page)
        windows.hidden = false

        verify(real, times(1)).addView(page, pageParams)
        verify(real, never()).removeView(page)
    }

    /** The screen can turn while Yomu is in front, which moves the button back inside the new bounds. */
    @Test
    fun `a layout changed while hidden is the one the window comes back with`() {
        windows.addView(button, buttonParams)
        windows.hidden = true
        val moved = WindowManager.LayoutParams().apply { x = 40 }

        windows.updateViewLayout(button, moved)
        verify(real, never()).updateViewLayout(button, moved)

        windows.hidden = false
        verify(real).addView(button, moved)
    }

    @Test
    fun `a window removed and added again stacks above the ones added before it`() {
        windows.addView(button, buttonParams)
        windows.addView(page, pageParams)
        windows.removeViewImmediate(button)
        windows.addView(button, buttonParams)
        windows.hidden = true

        windows.hidden = false

        val order = inOrder(real)
        order.verify(real).removeViewImmediate(page)
        order.verify(real).addView(page, pageParams)
        order.verify(real).addView(button, buttonParams)
    }

    @Test
    fun `hiding twice or unhiding twice leaves no window doubled`() {
        windows.addView(button, buttonParams)

        windows.hidden = true
        windows.hidden = true
        windows.hidden = false
        windows.hidden = false

        verify(real, times(2)).addView(button, buttonParams)
        verify(real, times(1)).removeViewImmediate(button)
        verifyNoMoreInteractions(real)
    }

    @Test
    fun `while nothing is hidden, a layout change and a removal reach the screen`() {
        windows.addView(button, buttonParams)

        windows.updateViewLayout(button, buttonParams)
        windows.removeView(button)

        verify(real).updateViewLayout(button, buttonParams)
        verify(real).removeView(button)
    }

    /** The overlays size themselves by these; an interface default would throw instead of answering. */
    @Test
    fun `the screen's metrics are the real window manager's`() {
        val phone = RuntimeEnvironment.getApplication().getSystemService(WindowManager::class.java)
        val overPhone = HideableWindows(phone)

        assertEquals(phone.currentWindowMetrics.bounds, overPhone.currentWindowMetrics.bounds)
        assertEquals(phone.maximumWindowMetrics.bounds, overPhone.maximumWindowMetrics.bounds)
        assertEquals(phone.defaultDisplay.displayId, overPhone.defaultDisplay.displayId)
    }
}
