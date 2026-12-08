package com.yomu.app.ui.theme

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A real [PaperSheet], on a screen wide enough that the sheet stops short of its right edge and its popup shadow
 * shows. Material moves the sheet inside the shadow's modifier, so this catches a Compose update that changes where
 * (#632).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w800dp-h480dp-mdpi")
class PaperSheetTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `a sheet's shadow runs down its side from just below its top to its bottom`() {
        compose.setContent { YomuTheme { PaperSheet("About", onDismiss = {}) { Text("Yomu v1.0", Modifier.padding(16.dp)) } } }

        val window = sheetWindow()
        val middle = window.width / 2
        val top = (0 until window.height).first { window.getPixel(middle, it) == DayPaper.paperRaised }
        val bottom = (top until window.height).last { window.getPixel(middle, it) == DayPaper.paperRaised }
        val right = (middle until window.width).last { window.getPixel(it, top + 40) == DayPaper.paperRaised }

        // At one pixel a dp the popup level's shadow lies 2.5 pixels right of the sheet and starts 5 below its top.
        window.assertShaded(right + 2, top + 40)
        window.assertShaded(right + 2, bottom - 2)
        assertNear(window.scrim(top + 2), window.getPixel(right + 2, top + 2))
    }

    /** The sheet's popup window over white, so its scrim, and the shadow over it, read as opaque colours. */
    private fun sheetWindow(): Bitmap {
        compose.waitForIdle()
        val root = compose.onNodeWithText("About").fetchSemanticsNode().root as ViewRootForTest
        return root.view.drawn(Color.WHITE)
    }

    /** The scrim alone on row [y], at the window's right edge, far from the sheet and its shadow. */
    private fun Bitmap.scrim(y: Int): Int = getPixel(width - 2, y)

    private fun Bitmap.assertShaded(x: Int, y: Int) = assertNear(over(DayPaper.shadow, scrim(y)), getPixel(x, y))
}
