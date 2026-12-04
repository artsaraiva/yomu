package com.yomu.app.overlay

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.view.WindowManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentCaptor
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.mock
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The faint corners that show where a kept box is (#582), on a 1080 × 2400 screen at xxhdpi (3 px a dp). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class KeptBoxMarkerTest {
    private val windowManager = mock(WindowManager::class.java)
    private val marker = KeptBoxMarker(RuntimeEnvironment.getApplication(), windowManager)
    private val box = OverlayBounds(300f, 800f, 700f, 1200f)

    private fun shown(): Pair<View, WindowManager.LayoutParams> {
        marker.show(box)
        val view = ArgumentCaptor.forClass(View::class.java)
        val params = ArgumentCaptor.forClass(WindowManager.LayoutParams::class.java)
        verify(windowManager).addView(view.capture(), params.capture())
        return view.value to params.value
    }

    private fun View.rendered(): Bitmap {
        measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY))
        layout(0, 0, 1080, 2400)
        return Bitmap.createBitmap(1080, 2400, Bitmap.Config.ARGB_8888).also { draw(Canvas(it)) }
    }

    /** A tap or swipe on the page must reach the manga app; Android 12+ drops one under an overlay above 0.8 opacity. */
    @Test
    fun `the marker covers the screen yet takes no touches, no focus, and lets touches through`() {
        val (view, params) = shown()

        assertEquals(WindowManager.LayoutParams.MATCH_PARENT, params.width)
        assertEquals(WindowManager.LayoutParams.MATCH_PARENT, params.height)
        assertTrue(params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE != 0)
        assertTrue(params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE != 0)
        assertTrue(params.alpha <= 0.8f)
        assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO, view.importantForAccessibility)
    }

    /** Detection and OCR read only the box, so a sign drawn just outside it never reaches them. */
    @Test
    fun `nothing is drawn inside the box`() {
        val page = shown().first.rendered()

        for (y in 800 until 1200) for (x in 300 until 700) {
            assertEquals("pixel ($x, $y)", Color.TRANSPARENT, page.getPixel(x, y))
        }
    }

    @Test
    fun `each corner is marked just outside the box, and the middle of each side is left clear`() {
        val page = shown().first.rendered()

        listOf(290 to 790, 709 to 790, 290 to 1209, 709 to 1209).forEach { (x, y) ->
            assertNotEquals("corner at ($x, $y)", Color.TRANSPARENT, page.getPixel(x, y))
        }
        listOf(500 to 790, 500 to 1209, 290 to 1000, 709 to 1000).forEach { (x, y) ->
            assertEquals("side at ($x, $y)", Color.TRANSPARENT, page.getPixel(x, y))
        }
    }

    /**
     * Every capture holds the corners, but not the frame the box was drawn on; a fingerprint that leaves out where they
     * are matches the two, so a region drawn on the kept box's first page still joins it (#579).
     */
    @Test
    fun `everything the marker draws lies in the places it names, and it names none once removed`() {
        val page = shown().first.rendered()
        val named = marker.drawnBounds()

        for (y in 700 until 1300) for (x in 200 until 800) {
            if (page.getPixel(x, y) != Color.TRANSPARENT) {
                assertTrue("pixel ($x, $y)", named.any { x >= it.left && x < it.right && y >= it.top && y < it.bottom })
            }
        }
        assertTrue(named.none { it.contains(500f, 1000f) })
        marker.remove()
        assertEquals(emptyList<OverlayBounds>(), marker.drawnBounds())
    }

    /**
     * An edit reads the frame captured before its layer shows (#605), and the box may move over where the corners were,
     * so they leave the screen for that frame and come back where they were if the box stays.
     */
    @Test
    fun `a hidden marker shows nothing until it is revealed where it was`() {
        val (view, _) = shown()
        val corners = marker.drawnBounds()

        marker.hide()
        assertEquals(View.GONE, view.visibility)
        marker.reveal()

        assertEquals(View.VISIBLE, view.visibility)
        assertEquals(corners, marker.drawnBounds())
    }

    @Test
    fun `showing the marker again replaces it, and removing it twice takes it away once`() {
        val (view, _) = shown()

        marker.show(OverlayBounds(100f, 100f, 400f, 400f))
        verify(windowManager).removeView(view)
        marker.remove()
        marker.remove()

        verify(windowManager, times(2)).removeView(any(View::class.java))
    }
}
