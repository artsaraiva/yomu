package com.yomu.app.ui.theme

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Point
import android.graphics.drawable.Drawable
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The overlay draws its hard shadow inside each control's bounds, so a window never clips it (#632). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OverlayPaperTest {
    private val context = RuntimeEnvironment.getApplication()

    @Test
    fun `an overlay control's shadow is the overlay-control level in pixels`() {
        // 0.5 dp and 1 dp at 3 pixels a dp.
        assertEquals(Point(2, 3), context.overlayShadow())
    }

    @Test
    fun `an overlay control's paper casts its shadow below and right of it, inside its bounds`() {
        val pixels = context.overlayControlPaper(DayPaper).drawn()

        assertNear(over(DayPaper.shadow, PAGE), pixels.getPixel(WIDTH / 2, HEIGHT - 1))
        assertNear(over(DayPaper.shadow, PAGE), pixels.getPixel(WIDTH - 1, HEIGHT / 2))
        assertEquals(DayPaper.inkMuted, pixels.getPixel(WIDTH / 2, HEIGHT - 4))
        assertEquals(DayPaper.paperRaised, pixels.getPixel(WIDTH / 2, HEIGHT / 2))
    }

    @Test
    fun `the shadow is one flat shade with a hard edge, with no blur`() {
        val pixels = context.overlayControlPaper(NightPaper).drawn()

        assertNear(over(NightPaper.shadow, PAGE), pixels.getPixel(WIDTH / 2, HEIGHT - 3))
        assertNear(over(NightPaper.shadow, PAGE), pixels.getPixel(WIDTH / 2, HEIGHT - 1))
        assertEquals(NightPaper.inkMuted, pixels.getPixel(WIDTH / 2, HEIGHT - 4))
    }

    @Test
    fun `a paper button sinks when pressed and lies flat when disabled`() {
        val button = context.paperButtonBackground(DayPaper)
        button.state = intArrayOf(android.R.attr.state_enabled)

        assertNear(over(DayPaper.shadow, PAGE), button.drawn().getPixel(WIDTH / 2, HEIGHT - 1))

        button.state = intArrayOf(android.R.attr.state_enabled, android.R.attr.state_pressed)
        val pressed = button.drawn()
        assertEquals(PAGE, pressed.getPixel(WIDTH / 2, HEIGHT - 1))
        assertEquals(DayPaper.paperRaised, pressed.getPixel(WIDTH / 2, HEIGHT / 2))

        button.state = intArrayOf()
        val disabled = button.drawn()
        assertEquals(PAGE, disabled.getPixel(WIDTH / 2, HEIGHT - 1))
        assertEquals(PAGE, disabled.getPixel(WIDTH / 2, HEIGHT / 2))
        // A 3-pixel edge outline where the raised paper's was 6 pixels of ink-muted.
        assertEquals(DayPaper.edge, disabled.getPixel(WIDTH / 2, HEIGHT - 4))
        assertEquals(PAGE, disabled.getPixel(WIDTH / 2, HEIGHT - 7))
    }

    /** Draws the drawable on a white manga page. */
    private fun Drawable.drawn(): Bitmap {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(PAGE)
        setBounds(0, 0, WIDTH, HEIGHT)
        draw(Canvas(bitmap))
        return bitmap
    }

    private companion object {
        const val WIDTH = 300
        const val HEIGHT = 150
        const val PAGE = Color.WHITE
    }
}
