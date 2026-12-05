package com.yomu.app.overlay

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Insets
import android.graphics.Paint
import android.graphics.Rect
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.WindowMetrics
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import com.yomu.core.Constants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentCaptor
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.atLeastOnce
import org.mockito.Mockito.clearInvocations
import org.mockito.Mockito.inOrder
import org.mockito.Mockito.mock
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.pow

/** How a kept box shows and is let go (#582, #627), on a 1080 × 2400 screen at xxhdpi (3 px a dp). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class KeptBoxMarkerTest {
    private val app = RuntimeEnvironment.getApplication()
    private val windowManager = mock(WindowManager::class.java)
    private var letGo = 0
    private var statusBar = 0
    private val keepOnTop = mock(Runnable::class.java)
    private val marker = KeptBoxMarker(app, windowManager, statusBarHeight = { statusBar }, keepOnTop = { keepOnTop.run() }) { letGo++ }
    private val box = OverlayBounds(300f, 800f, 700f, 1200f)

    /** A window the marker added, with the layout it was given. */
    private class Window(val view: View, val params: WindowManager.LayoutParams)

    /** Shows the marker over [box] and returns the windows it added: the frame over the whole screen, then the "×". */
    private fun shown(): Pair<Window, Window> {
        marker.show(box)
        val views = ArgumentCaptor.forClass(View::class.java)
        val params = ArgumentCaptor.forClass(WindowManager.LayoutParams::class.java)
        verify(windowManager, atLeastOnce()).addView(views.capture(), params.capture())
        val windows = views.allValues.zip(params.allValues) { view, layout -> Window(view, layout) }
        assertEquals(2, windows.size)
        return windows.single { it.params.width == WindowManager.LayoutParams.MATCH_PARENT } to
            windows.single { it.params.width != WindowManager.LayoutParams.MATCH_PARENT }
    }

    /** Both windows drawn where they sit on a 1080 × 2400 screen, each at its own opacity, over [page]. */
    private fun Pair<Window, Window>.onScreen(page: Int = Color.TRANSPARENT): Bitmap {
        val screen = Bitmap.createBitmap(1080, 2400, Bitmap.Config.ARGB_8888).apply { eraseColor(page) }
        val canvas = Canvas(screen)
        listOf(first, second).forEach { window ->
            val width = if (window.params.width > 0) window.params.width else 1080
            val height = if (window.params.height > 0) window.params.height else 2400
            window.view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
            window.view.layout(0, 0, width, height)
            val drawn = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { window.view.draw(Canvas(it)) }
            val paint = Paint().apply { alpha = (window.params.alpha * 255).toInt() }
            canvas.drawBitmap(drawn, window.params.x.toFloat(), window.params.y.toFloat(), paint)
        }
        return screen
    }

    private fun theme(name: String) {
        app.getSharedPreferences("yomu_prefs", Context.MODE_PRIVATE).edit().putString(Constants.PREF_THEME, name).commit()
    }

    private fun contrast(a: Int, b: Int): Double {
        val (light, dark) = luminance(a) to luminance(b)
        return (maxOf(light, dark) + 0.05) / (minOf(light, dark) + 0.05)
    }

    private fun luminance(color: Int): Double {
        val channels = listOf(16, 8, 0).map { shift ->
            val value = ((color shr shift) and 255) / 255.0
            if (value <= 0.04045) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
        }
        return channels[0] * 0.2126 + channels[1] * 0.7152 + channels[2] * 0.0722
    }

    /** A tap or swipe on the page must reach the manga app; Android 12+ drops one under an overlay above 0.8 opacity. */
    @Test
    fun `the frame covers the screen yet takes no touches, no focus, and lets touches through`() {
        val (frame, _) = shown()

        assertEquals(WindowManager.LayoutParams.MATCH_PARENT, frame.params.height)
        assertTrue(frame.params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE != 0)
        assertTrue(frame.params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE != 0)
        assertTrue(frame.params.alpha < 0.8f)
        assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO, frame.view.importantForAccessibility)
    }

    /** Detection and OCR read only the box, so nothing drawn just outside it reaches them. */
    @Test
    fun `nothing is drawn inside the box`() {
        val screen = shown().onScreen()

        for (y in 800 until 1200) for (x in 300 until 700) {
            assertEquals("pixel ($x, $y)", Color.TRANSPARENT, screen.getPixel(x, y))
        }
    }

    @Test
    fun `the frame runs all the way round the box, just outside it`() {
        val screen = shown().onScreen()

        listOf(500 to 779, 500 to 1220, 279 to 1000, 720 to 1000, 279 to 779, 720 to 1220).forEach { (x, y) ->
            assertNotEquals("frame at ($x, $y)", Color.TRANSPARENT, screen.getPixel(x, y))
        }
    }

    /** The frame is ink on raised paper, so one of the two stands out on any page, in either theme (WCAG 1.4.11). */
    @Test
    fun `the frame stands out at least 3 to 1 on a white page and on a black page, by day and by night`() {
        listOf("day", "night").forEach { name ->
            theme(name)
            val windows = shown()
            listOf(Color.WHITE, Color.BLACK).forEach { page ->
                val screen = windows.onScreen(page)
                // Across the frame's width above the middle of the top side.
                val best = (760 until 800).maxOf { y -> contrast(screen.getPixel(500, y), page) }
                assertTrue("$name theme on ${if (page == Color.WHITE) "white" else "black"}: $best < 3", best >= 3.0)
            }
            marker.remove()
            clearInvocations(windowManager)
        }
    }

    @Test
    fun `the remove handle is a labelled button with a 48 dp target, apart from the frame`() {
        val (_, handle) = shown()

        assertEquals(144, handle.params.width)
        assertEquals(144, handle.params.height)
        assertEquals(0, handle.params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
        assertTrue(handle.params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE != 0)
        assertEquals("Stop translating part of the screen", handle.view.contentDescription)
        assertEquals(Button::class.java.name, handle.view.accessibilityClassName)
        assertTrue(handle.view.isClickable)
    }

    /** No part of its square of touch lies over the box, so a tap there still reaches the manga app or a drawn bubble. */
    @Test
    fun `the remove handle sits above the box's top-right corner, its whole target outside the box, and is drawn there`() {
        val windows = shown()
        val handle = windows.second
        val screen = windows.onScreen()
        val centreX = handle.params.x + handle.params.width / 2
        val centreY = handle.params.y + handle.params.height / 2

        assertTrue(centreX > box.right && centreY < box.top)
        assertTrue(handle.params.y + handle.params.height <= box.top)
        assertNotEquals(Color.TRANSPARENT, screen.getPixel(centreX, centreY))
    }

    @Test
    fun `a tap on the remove handle lets the box go`() {
        val (_, handle) = shown()

        handle.view.performClick()

        assertEquals(1, letGo)
    }

    @Test
    fun `a screen reader's click on the remove handle lets the box go`() {
        val (_, handle) = shown()

        handle.view.performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK, null)

        assertEquals(1, letGo)
    }

    /** On Android 11+ the bars are known, so the handle never lands where the status bar would take its taps. */
    @Test
    @Config(sdk = [34], qualifiers = "xxhdpi")
    fun `a box against the status bar takes the handle below it`() {
        val insets = WindowInsets.Builder().setInsetsIgnoringVisibility(WindowInsets.Type.systemBars(), Insets.of(0, 100, 0, 60)).build()
        `when`(windowManager.currentWindowMetrics).thenReturn(WindowMetrics(Rect(0, 0, 1080, 2400), insets))

        marker.show(OverlayBounds(600f, 120f, 1000f, 600f))
        val params = ArgumentCaptor.forClass(WindowManager.LayoutParams::class.java)
        verify(windowManager, times(2)).addView(any(View::class.java), params.capture())
        val handle = params.allValues.single { it.width != WindowManager.LayoutParams.MATCH_PARENT }

        assertTrue(handle.y >= 100)
        assertTrue(handle.y + handle.height / 2 > 600)
    }

    /** Before Android 11 only the service reads the status bar's height; a box with room above it but not above the bar takes the handle below it. */
    @Test
    fun `before Android 11 too, the status bar's height keeps the handle off it`() {
        statusBar = 100

        marker.show(OverlayBounds(300f, 200f, 600f, 600f))
        val params = ArgumentCaptor.forClass(WindowManager.LayoutParams::class.java)
        verify(windowManager, times(2)).addView(any(View::class.java), params.capture())
        val handle = params.allValues.single { it.width != WindowManager.LayoutParams.MATCH_PARENT }

        assertTrue("handle at y ${handle.y}, under the status bar", handle.y >= 100)
        assertTrue(handle.y >= 600)
    }

    /**
     * Every capture holds the frame and the handle, but not the frame the box was drawn on; a fingerprint that leaves out
     * where they are matches the two, so a region drawn on the kept box's first page still joins it (#579).
     */
    @Test
    fun `everything the marker draws lies in the places it names, and it names none once removed`() {
        val screen = shown().onScreen()
        val named = marker.drawnBounds()

        for (y in 600 until 1400) for (x in 100 until 1000) {
            if (screen.getPixel(x, y) != Color.TRANSPARENT) {
                assertTrue("pixel ($x, $y)", named.any { x >= it.left && x < it.right && y >= it.top && y < it.bottom })
            }
        }
        assertTrue(named.none { it.contains(500f, 1000f) })
        marker.remove()
        assertEquals(emptyList<OverlayBounds>(), marker.drawnBounds())
    }

    /**
     * An edit reads the frame captured before its layer shows (#605), and the box may move over where the marker was,
     * so it leaves the screen for that frame and comes back where it was if the box stays.
     */
    @Test
    fun `a hidden marker shows nothing until it is revealed where it was`() {
        val (frame, handle) = shown()
        val drawn = marker.drawnBounds()

        marker.hide()
        assertEquals(View.GONE, frame.view.visibility)
        assertEquals(View.GONE, handle.view.visibility)
        marker.reveal()

        assertEquals(View.VISIBLE, frame.view.visibility)
        assertEquals(View.VISIBLE, handle.view.visibility)
        assertEquals(drawn, marker.drawnBounds())
    }

    /** Windows stack in the order they are added; the floating button must stay above the handle for every gesture (#609). */
    @Test
    fun `once its windows are added, the windows that stay on top go back above them`() {
        marker.show(box)

        val order = inOrder(windowManager, keepOnTop)
        order.verify(windowManager, times(2)).addView(any(View::class.java), any(WindowManager.LayoutParams::class.java))
        order.verify(keepOnTop).run()
    }

    /**
     * The reading panel's layer that takes every tap beside it lies below the handle, added later, so a tap on the handle
     * would let the box go behind the open panel. While the panel is open only the handle goes; the frame still shows.
     */
    @Test
    fun `while it offers no remove, the handle alone leaves the screen`() {
        val (frame, handle) = shown()

        marker.offersRemove = false
        assertEquals(View.VISIBLE, frame.view.visibility)
        assertEquals(View.GONE, handle.view.visibility)
        marker.offersRemove = true

        assertEquals(View.VISIBLE, handle.view.visibility)
    }

    @Test
    fun `offering no remove holds for a box marked meanwhile, and through an edit`() {
        marker.offersRemove = false
        val (frame, handle) = shown()
        assertEquals(View.GONE, handle.view.visibility)

        marker.hide()
        marker.reveal()

        assertEquals(View.VISIBLE, frame.view.visibility)
        assertEquals(View.GONE, handle.view.visibility)
    }

    @Test
    fun `a change of theme repaints the frame and the handle`() {
        val (frame, handle) = shown()
        shadowOf(frame.view).clearWasInvalidated()
        shadowOf(handle.view).clearWasInvalidated()

        marker.updateAppearance()

        assertTrue(shadowOf(frame.view).wasInvalidated())
        assertTrue(shadowOf(handle.view).wasInvalidated())
    }

    @Test
    fun `showing the marker again replaces it, and removing it twice takes it away once`() {
        val (frame, handle) = shown()

        marker.show(OverlayBounds(100f, 100f, 400f, 400f))
        verify(windowManager).removeView(frame.view)
        verify(windowManager).removeView(handle.view)
        marker.remove()
        marker.remove()

        verify(windowManager, times(4)).removeView(any(View::class.java))
    }
}
