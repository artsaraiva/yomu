package com.yomu.app.ui.theme

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A paper button casts the card level's hard shadow and lies flat while pressed or disabled (#632). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h640dp-xhdpi")
class PaperActionTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private var clicks = 0

    @Test
    fun `an enabled paper button casts a hard shadow below it, with no blur past it`() {
        show()

        // At 2 pixels a dp the card level's shadow runs 6 pixels below the button.
        assertNear(over(DayPaper.shadow, DayPaper.paper), pixelBelow(2))
        assertNear(over(DayPaper.shadow, DayPaper.paper), pixelBelow(5))
        assertEquals(DayPaper.paper, pixelBelow(7))
    }

    @Test
    fun `a pressed paper button loses its shadow`() {
        show()

        compose.onNodeWithTag(BUTTON).performTouchInput { down(center) }

        assertEquals(DayPaper.paper, pixelBelow(2))
    }

    @Test
    fun `a disabled paper button lies flat`() {
        show(enabled = false)

        assertEquals(DayPaper.paper, pixelBelow(2))
    }

    @Test
    fun `a paper button is a finger tall and still runs its action`() {
        show()

        compose.onNodeWithTag(BUTTON).assertHeightIsAtLeast(48.dp).performClick()

        assertEquals(1, clicks)
    }

    private fun show(enabled: Boolean = true) {
        compose.setContent {
            YomuTheme {
                Box(Modifier.background(Color(DayPaper.paper)).padding(24.dp)) {
                    PaperButton("Connect", { clicks++ }, Modifier.testTag(BUTTON), enabled = enabled)
                }
            }
        }
    }

    /** The screen's pixel [distance] pixels under the middle of the button's bottom edge. */
    private fun pixelBelow(distance: Int): Int {
        compose.waitForIdle()
        val bounds = compose.onNodeWithTag(BUTTON).fetchSemanticsNode().boundsInWindow
        return compose.activity.window.decorView.drawn().getPixel(bounds.center.x.toInt(), bounds.bottom.toInt() + distance - 1)
    }

    private companion object {
        const val BUTTON = "button"
    }
}
