package com.yomu.app.ui.theme

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Every text field is one [PaperTextField]: focus draws its label, outline and cursor in ink, never the accent (#648). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h640dp-xhdpi")
class PaperTextFieldTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private var theme by mutableStateOf(DayPaper)
    private var error by mutableStateOf(false)

    /** Material's focused field took `primary`: a small accent label on paper and a second accent spot on screen. */
    @Test
    fun `a focused field is drawn in ink, never the accent, by day and by night`() {
        show()
        compose.onNodeWithText("Japanese").performClick()
        listOf(DayPaper, NightPaper).forEach { colors ->
            theme = colors
            val pixels = compose.drawn(FIELD, around = 4).pixels()
            assertTrue("${colors.name} focused field has ink", pixels.count { near(colors.ink, it, TOLERANCE) } > OUTLINE_PIXELS)
            assertFalse("${colors.name} focused field has no accent", pixels.any { near(colors.accent, it, TOLERANCE) })
        }
    }

    /** Material's unfocused outline is `outline`, which is `edge`: 1.4–1.6:1 on paper, short of WCAG's 3:1 (#667). */
    @Test
    fun `an unfocused field is outlined in muted ink, by day and by night`() {
        show()
        listOf(DayPaper, NightPaper).forEach { colors ->
            theme = colors
            val pixels = compose.drawn(FIELD, around = 4).pixels()
            assertTrue("${colors.name} unfocused field has a muted-ink outline", pixels.count { near(colors.inkMuted, it, TOLERANCE) } > OUTLINE_PIXELS)
            assertFalse("${colors.name} unfocused outline is not ink", pixels.count { near(colors.ink, it, TOLERANCE) } > OUTLINE_PIXELS)
        }
    }

    @Test
    fun `a field in error still draws the error colour`() {
        error = true
        show()
        compose.onNodeWithText("Japanese").performClick()
        listOf(DayPaper, NightPaper).forEach { colors ->
            theme = colors
            val pixels = compose.drawn(FIELD, around = 4).pixels()
            assertTrue("${colors.name} error field has the error colour", pixels.count { near(colors.error, it, TOLERANCE) } > OUTLINE_PIXELS)
        }
    }

    private fun show() {
        compose.setContent {
            YomuTheme(theme) {
                Box(Modifier.background(Color(theme.paper)).padding(16.dp)) {
                    PaperTextField("ルフィ", {}, "Japanese", Modifier.testTag(FIELD), isError = error)
                }
            }
        }
    }

    private val YomuColors.name get() = if (this == NightPaper) "night" else "day"

    private companion object {
        const val FIELD = "field"
        /** Wide enough for an anti-aliased edge, still far short of the accent's distance from ink. */
        const val TOLERANCE = 24
        /** More than the text's own pixels could make up alone: the outline runs the field's whole edge. */
        const val OUTLINE_PIXELS = 1500
    }
}
