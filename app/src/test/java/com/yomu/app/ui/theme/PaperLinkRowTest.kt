package com.yomu.app.ui.theme

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.yomu.app.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The About sheet's rows: lined up with the sheet's edge, and marked when they leave the app (#632). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h640dp")
class PaperLinkRowTest {
    @get:Rule val compose = createComposeRule()
    private var opened = 0

    @Test
    fun `a screen reader hears a button that leaves the app, with the row`() {
        show()

        compose.onNode(hasClickAction()).assertContentDescriptionEquals(RuntimeEnvironment.getApplication().getString(OPENS_OUTSIDE_YOMU))
        compose.onNodeWithText("Report a problem")
            .assertContentDescriptionEquals(RuntimeEnvironment.getApplication().getString(OPENS_OUTSIDE_YOMU))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
    }

    /** The app sets `supportsRtl`, so the arrow turns to point out of the page in a right-to-left language. */
    @Test
    fun `the external-link icon mirrors in a right-to-left layout`() {
        assertTrue(checkNotNull(RuntimeEnvironment.getApplication().getDrawable(R.drawable.ic_external_link)).isAutoMirrored)
    }

    @Test
    fun `the title starts at the sheet's edge, with no room kept for a check`() {
        show()

        assertEquals(16.dp, compose.onNodeWithText("Report a problem", useUnmergedTree = true).getBoundsInRoot().left)
        assertEquals(16.dp, compose.onNodeWithText("Opens a new issue on GitHub", useUnmergedTree = true).getBoundsInRoot().left)
    }

    @Test
    fun `a tap opens the link`() {
        show()

        compose.onNodeWithText("Report a problem").performClick()

        assertEquals(1, opened)
    }

    private fun show() {
        compose.setContent {
            YomuTheme { Column { PaperLinkRow("Report a problem", "Opens a new issue on GitHub") { opened++ } } }
        }
    }
}
