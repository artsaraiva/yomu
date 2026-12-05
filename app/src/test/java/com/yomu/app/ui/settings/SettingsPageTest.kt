package com.yomu.app.ui.settings

import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yomu.app.ui.theme.YomuTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A settings screen's header follows that screen's own scrolling (#629). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h640dp")
class SettingsPageTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `the title shrinks when a settings page scrolls`() {
        compose.setContent {
            YomuTheme {
                SettingsPage("Settings", "What these change.", onBack = {}) {
                    repeat(ROWS) { Text("Row $it", Modifier.height(48.dp)) }
                }
            }
        }
        val atRest = titleHeight()
        compose.onNodeWithText("Row ${ROWS - 1}").performScrollTo()
        compose.waitForIdle()
        val scrolled = titleHeight()
        assertTrue("scrolled $scrolled, at rest $atRest", scrolled < atRest)
    }

    private fun titleHeight(): Dp =
        compose.onNode(hasText("Settings") and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
            .getBoundsInRoot().let { it.bottom - it.top }

    private companion object {
        const val ROWS = 60
    }
}
