package com.yomu.app.overlay

import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

/** System Back closes what an overlay window shows while it takes Back, and passes by otherwise (#626). */
@RunWith(RobolectricTestRunner::class)
class CloseOnBackTest {
    private val app = RuntimeEnvironment.getApplication()
    private var closes = 0
    private val back = CloseOnBack { closes++ }
    private val root = FrameLayout(app)

    @Test
    fun `back closes once the key comes up while taken`() {
        back.take(root)

        assertTrue(back.onKey(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)))
        assertEquals(0, closes)
        assertTrue(back.onKey(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK)))
        assertEquals(1, closes)
    }

    @Test
    fun `back passes by before it is taken and after it is released`() {
        assertFalse(back.onKey(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK)))
        back.take(root)
        back.release()

        assertFalse(back.onKey(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)))
        assertFalse(back.onKey(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK)))
        assertEquals(0, closes)
    }

    /** A back callback that already closed leaves the key it answered cancelled; closing again would close what is under it. */
    @Test
    fun `a back key the platform cancelled closes nothing`() {
        back.take(root)
        val cancelled = KeyEvent.changeFlags(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK), KeyEvent.FLAG_CANCELED)

        assertTrue(back.onKey(cancelled))
        assertEquals(0, closes)
    }

    @Test
    fun `other keys go on to the window's views`() {
        back.take(root)

        assertFalse(back.onKey(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER)))
        assertEquals(0, closes)
    }

    @Test
    @Config(sdk = [34])
    fun `with predictive back on, back gestures close through the window's back callback`() {
        predictiveBack()
        val windows = app.getSystemService(WindowManager::class.java)
        windows.addView(root, WindowManager.LayoutParams())
        back.take(root)
        idle()

        topCallback(root)?.onBackInvoked()

        assertEquals(1, closes)
        windows.removeViewImmediate(root)
    }

    /** A Yomu screen in front takes the page's windows down and puts them back up, each time with a new dispatcher (#617). */
    @Test
    @Config(sdk = [34])
    fun `the back callback follows a window that is taken down and put up again`() {
        predictiveBack()
        val windows = app.getSystemService(WindowManager::class.java)
        windows.addView(root, WindowManager.LayoutParams())
        idle()
        back.take(root)
        windows.removeViewImmediate(root)
        windows.addView(root, WindowManager.LayoutParams())
        idle()

        topCallback(root)?.onBackInvoked()

        assertEquals(1, closes)
        windows.removeViewImmediate(root)
    }

    /**
     * The platform posts a back gesture's callback to the main thread without checking it is still registered, so it can
     * land after the window is gone: closing then would lay out a window no longer there.
     */
    @Test
    @Config(sdk = [34])
    fun `a back callback that lands after its window is gone closes nothing`() {
        predictiveBack()
        val windows = app.getSystemService(WindowManager::class.java)
        windows.addView(root, WindowManager.LayoutParams())
        back.take(root)
        idle()
        val posted = checkNotNull(topCallback(root))

        windows.removeViewImmediate(root)
        posted.onBackInvoked()

        assertEquals(0, closes)
    }

    @Test
    @Config(sdk = [34])
    fun `a released window keeps no back callback`() {
        predictiveBack()
        val windows = app.getSystemService(WindowManager::class.java)
        windows.addView(root, WindowManager.LayoutParams())
        idle()
        back.take(root)

        back.release()

        assertNull(topCallback(root))
        windows.removeViewImmediate(root)
    }

    /** Turns predictive back on for the app, as targetSdk 36 does on Android 16. */
    private fun predictiveBack() = ReflectionHelpers.callInstanceMethod<Unit>(
        app.applicationInfo, "setEnableOnBackInvokedCallback", ClassParameter.from(Boolean::class.javaPrimitiveType, true)
    )

    /** The callback the system invokes on a back gesture over [view]'s window. */
    private fun topCallback(view: View): OnBackInvokedCallback? {
        val dispatcher: OnBackInvokedDispatcher = checkNotNull(view.findOnBackInvokedDispatcher())
        return ReflectionHelpers.callInstanceMethod(dispatcher, "getTopCallback")
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
}
