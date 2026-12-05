package com.yomu.app.service

import android.app.Activity
import android.os.Looper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Whether one of Yomu's own screens is in front, which takes the page overlays off the screen (#617). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class YomuScreensTest {
    private val screens = YomuScreens()
    private val home = mock(Activity::class.java)
    private val changes = mutableListOf<Boolean>()

    private fun listen() {
        screens.onChange = { changes += it }
    }

    private fun settle() = shadowOf(Looper.getMainLooper()).idle()

    @Test
    fun `no screen is in front before one starts`() {
        assertFalse(screens.inFront)
    }

    @Test
    fun `a screen that starts is in front at once`() {
        listen()

        screens.onActivityStarted(home)

        assertTrue(screens.inFront)
        assertEquals(listOf(true), changes)
    }

    @Test
    fun `the reader leaving Yomu is told once the screen has stopped`() {
        screens.onActivityStarted(home)
        listen()

        screens.onActivityStopped(home)
        settle()

        assertFalse(screens.inFront)
        assertEquals(listOf(false), changes)
    }

    /** A turn of the screen, or a theme change, stops the screen and starts its replacement in one go. */
    @Test
    fun `a screen recreated says nothing, since Yomu never left the front`() {
        screens.onActivityStarted(home)
        listen()

        screens.onActivityStopped(home)
        screens.onActivityStarted(mock(Activity::class.java))
        settle()

        assertTrue(screens.inFront)
        assertEquals(emptyList<Boolean>(), changes)
    }

    @Test
    fun `leaving and coming straight back ends with Yomu in front`() {
        screens.onActivityStarted(home)
        listen()

        screens.onActivityStopped(home)
        settle()
        screens.onActivityStarted(home)
        screens.onActivityStopped(home)
        settle()
        screens.onActivityStarted(home)

        assertTrue(screens.inFront)
        assertEquals(listOf(false, true, false, true), changes)
    }

    /** One screen opened over another: the first stops only after the second has started. */
    @Test
    fun `Yomu stays in front while one of two screens is still started`() {
        val second = mock(Activity::class.java)
        screens.onActivityStarted(home)
        screens.onActivityStarted(second)
        listen()

        screens.onActivityStopped(home)
        settle()

        assertTrue(screens.inFront)
        assertEquals(emptyList<Boolean>(), changes)
    }
}
