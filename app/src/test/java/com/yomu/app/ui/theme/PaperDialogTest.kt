package com.yomu.app.ui.theme

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.annotation.GraphicsMode

/** Every dialog is one [PaperDialog]: its buttons are paper and ink, never the accent (#632). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h640dp-xhdpi")
class PaperDialogTest {
    @get:Rule val compose = createComposeRule()
    private val ran = mutableListOf<String>()

    @Test
    fun `the title is a heading and each button runs its own action`() {
        show()

        compose.onNodeWithText("Delete the model in use?").assert(isHeading())
        compose.onNodeWithText("Keep").performClick()
        compose.onNodeWithText("Delete").performClick()

        assertEquals(listOf("Keep", "Delete"), ran)
    }

    @Test
    fun `the dismissing buttons come before the confirming one`() {
        show(dismiss = listOf(DialogAction("Delete name") { }, DialogAction("Cancel") { }))

        val order = listOf("Delete name", "Cancel", "Delete").map { compose.onNodeWithText(it).getBoundsInRoot().left }

        assertEquals(order.sorted(), order)
    }

    @Test
    fun `a confirm that can't be used yet is disabled`() {
        compose.setContent {
            YomuTheme { PaperDialog("Add name", {}, DialogAction("Save", enabled = false) { }) { Text("Japanese") } }
        }

        compose.onNodeWithText("Save").assertIsNotEnabled()
    }

    /** Material's dialog buttons were accent 14 sp text, 3.05:1 on day paper (#632). */
    @Test
    fun `button labels are ink, never the accent, by day and by night`() {
        var theme by mutableStateOf(DayPaper)
        compose.setContent { YomuTheme(theme) { Dialog() } }
        listOf(DayPaper, NightPaper).forEach { colors ->
            theme = colors
            listOf("Keep", "Delete").forEach { label ->
                val pixels = pixelsOf(label)
                assertTrue("$label has ink", pixels.any { near(colors.ink, it, LABEL_TOLERANCE) })
                assertFalse("$label has no accent", pixels.any { near(colors.accent, it, LABEL_TOLERANCE) })
            }
        }
    }

    private fun show(dismiss: List<DialogAction> = listOf(DialogAction("Keep") { ran += "Keep" })) {
        compose.setContent { YomuTheme { Dialog(dismiss) } }
    }

    @Composable
    private fun Dialog(dismiss: List<DialogAction> = listOf(DialogAction("Keep") { ran += "Keep" })) {
        PaperDialog(
            title = "Delete the model in use?",
            onDismissRequest = {},
            confirm = DialogAction("Delete") { ran += "Delete" },
            dismiss = dismiss
        ) { Text("Yomu can't translate until you pick a model.") }
    }

    /** The pixels of the button labelled [label], as the dialog's window draws them. */
    private fun pixelsOf(label: String): List<Int> {
        compose.waitForIdle()
        val bounds = compose.onNodeWithText(label).fetchSemanticsNode().boundsInWindow
        val window = checkNotNull(ShadowDialog.getLatestDialog().window).decorView.drawn()
        val (left, top) = bounds.left.toInt() to bounds.top.toInt()
        val (width, height) = bounds.width.toInt() to bounds.height.toInt()
        return IntArray(width * height).also { window.getPixels(it, 0, width, left, top, width, height) }.toList()
    }

    private companion object {
        /** Wide enough for a label's anti-aliased edge, still far short of the accent's distance from ink. */
        const val LABEL_TOLERANCE = 24
    }
}
