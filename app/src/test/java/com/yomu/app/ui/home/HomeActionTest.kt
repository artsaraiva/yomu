package com.yomu.app.ui.home

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.yomu.app.ui.theme.DayPaper
import com.yomu.app.ui.theme.NightPaper
import com.yomu.app.ui.theme.YomuTheme
import com.yomu.app.ui.theme.contrast
import com.yomu.app.ui.theme.drawn
import com.yomu.app.ui.theme.pixels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A translator's Home action, such as Set up server, is a quiet ink action beside the title (#640). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h640dp-xhdpi")
class HomeActionTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `the action is ink on paper with no accent, so Start reading stays Home's one accent, by day and by night`() {
        var palette by mutableStateOf(DayPaper)
        compose.setContent {
            YomuTheme(palette) { Box(Modifier.background(Color(palette.paper)).testTag("action")) { HomeAction("Set up server") {} } }
        }
        for (colors in listOf(DayPaper, NightPaper)) {
            palette = colors
            val pixels = compose.drawn("action").pixels()
            assertFalse(pixels.any { it == colors.accent })
            val label = pixels.maxOf { contrast(it, colors.paper) }
            assertTrue("label at $label:1", label >= 4.5)
        }
    }

    @Test
    fun `the action is a button with a 48 dp target that opens its destination`() {
        var opened = 0
        compose.setContent { YomuTheme { HomeAction("Set up server") { opened++ } } }
        val action = compose.onNodeWithText("Set up server", useUnmergedTree = false)
        action.assertHeightIsAtLeast(48.dp)
        action.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        action.performClick()
        assertEquals(1, opened)
    }
}
