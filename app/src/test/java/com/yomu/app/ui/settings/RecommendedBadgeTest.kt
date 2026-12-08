package com.yomu.app.ui.settings

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.yomu.app.ui.theme.DayPaper
import com.yomu.app.ui.theme.NightPaper
import com.yomu.app.ui.theme.YomuColors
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

/** The recommended model's badge is a tag like the model's other tags, not a second accent on Translator (#631). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h640dp-xhdpi")
class RecommendedBadgeTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `the badge is ink on base paper inside an edge line, with no accent, by day and by night`() {
        var palette by mutableStateOf(DayPaper)
        compose.setContent { YomuTheme(palette) { Box(Modifier.testTag("badge")) { RecommendedBadge() } } }
        for (colors in listOf(DayPaper, NightPaper)) {
            palette = colors
            compose.onNodeWithText("Recommended for this phone").assertExists()
            val badge = compose.drawn("badge")
            val pixels = badge.pixels()
            val middle = badge.height / 2
            assertFalse("accent in ${colors.name()}", pixels.any { it == colors.accent })
            assertEquals("edge in ${colors.name()}", colors.edge, badge.getPixel(1, middle))
            assertEquals("paper in ${colors.name()}", colors.paper, badge.getPixel(6, middle))
            val text = pixels.maxOf { contrast(it, colors.paper) }
            assertTrue("text at $text:1 in ${colors.name()}", text >= 4.5)
        }
    }

    private fun YomuColors.name() = if (this == DayPaper) "day" else "night"
}
