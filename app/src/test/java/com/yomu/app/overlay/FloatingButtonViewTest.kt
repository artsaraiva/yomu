package com.yomu.app.overlay

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import com.yomu.app.ui.theme.DayPaper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FloatingButtonViewTest {
    private val button = FloatingButtonView(RuntimeEnvironment.getApplication())

    @Test
    fun `the button says what a tap and a hold do`() {
        assertEquals("Translate screen. Hold for the reading panel.", button.contentDescription)
    }

    /** A screen reader user can't see the corner mark, so the label carries it (#573). */
    @Test
    fun `the button says auto mode is on while it is`() {
        button.setAutoMode(true)
        assertEquals("Translate screen now. Auto mode is on. Hold for the reading panel.", button.contentDescription)

        button.setAutoMode(false)
        assertEquals("Translate screen. Hold for the reading panel.", button.contentDescription)
    }

    @Test
    fun `a translating button says a tap stops it, in auto mode too`() {
        button.setAutoMode(true)

        button.setState(FloatingButtonView.State.TRANSLATING)

        assertEquals("Stop translating", button.contentDescription)
    }

    /** The mark sits on the rim, up and to the right, in the accent that only the floating button wears. */
    @Test
    fun `a mark on the rim shows while auto mode is on`() {
        assertNotEquals(DayPaper.accent, button.pixelAtTheMark())

        button.setAutoMode(true)

        assertEquals(DayPaper.accent, button.pixelAtTheMark())
    }

    /** Draws the 56-pixel button and reads the pixel 45° up and right of its centre, on its rim. */
    private fun FloatingButtonView.pixelAtTheMark(): Int {
        measure(View.MeasureSpec.makeMeasureSpec(56, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(56, View.MeasureSpec.EXACTLY))
        layout(0, 0, 56, 56)
        val bitmap = Bitmap.createBitmap(56, 56, Bitmap.Config.ARGB_8888)
        draw(Canvas(bitmap))
        return bitmap.getPixel(46, 10)
    }
}
