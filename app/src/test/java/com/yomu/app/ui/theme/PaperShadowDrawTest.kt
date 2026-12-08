package com.yomu.app.ui.theme

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Where [paperShadow] falls: right of and below a surface, or only right of a grounded one (#632). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h640dp-xhdpi")
class PaperShadowDrawTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `a popup's shadow lies below it and down its side`() {
        show(grounded = false)

        // At 2 pixels a dp the popup level's shadow lies 5 pixels right and 10 below.
        assertNear(SHADE, pixel(dx = 20, dy = HEIGHT + 4))
        assertNear(SHADE, pixel(dx = WIDTH + 2, dy = 20))
    }

    @Test
    fun `a grounded sheet's shadow shows down its side and never below it`() {
        show(grounded = true)

        assertEquals(DayPaper.paper, pixel(dx = 20, dy = HEIGHT + 4))
        assertNear(SHADE, pixel(dx = WIDTH + 2, dy = 20))
    }

    @Test
    fun `a grounded shadow follows its surface as it slides`() {
        show(grounded = true, slide = 40f)

        assertNear(SHADE, pixel(dx = WIDTH + 2, dy = 60))
        assertEquals(DayPaper.paper, pixel(dx = WIDTH + 2, dy = 10))
    }

    private fun show(grounded: Boolean, slide: Float = 0f) {
        compose.setContent {
            Box(Modifier.background(Color(DayPaper.paper)).padding(16.dp)) {
                Box(
                    Modifier.testTag(SURFACE).size((WIDTH / 2).dp, (HEIGHT / 2).dp)
                        .paperShadow(PaperElevation.Popup, RoundedCornerShape(0.dp), DayPaper, slide = { slide }, grounded = grounded)
                )
            }
        }
    }

    /** The pixel [dx] right of and [dy] below the surface's top left corner, in pixels. */
    private fun pixel(dx: Int, dy: Int): Int {
        val bounds = compose.onNodeWithTag(SURFACE).fetchSemanticsNode().boundsInWindow
        return compose.activity.window.decorView.drawn().getPixel(bounds.left.toInt() + dx, bounds.top.toInt() + dy)
    }

    private companion object {
        const val SURFACE = "surface"
        const val WIDTH = 100
        const val HEIGHT = 60
        val SHADE = over(DayPaper.shadow, DayPaper.paper)
    }
}
