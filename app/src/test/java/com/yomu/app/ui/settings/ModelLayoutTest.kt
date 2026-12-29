package com.yomu.app.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.yomu.app.service.SlotDeliverable
import com.yomu.app.ui.theme.YomuTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ModelLayoutTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `on a narrow phone large text gets the full row above the download action`() {
        var picked = false
        var opened = false
        val model = SlotDeliverable("test", "Reader model", 508L * 1024 * 1024, "Apache-2.0", multilingual = true)
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.3f)) {
                YomuTheme {
                    Box(Modifier.width(288.dp)) {
                        DownloadRow(model, true, null, null, true, "Check memory", { picked = true }, {}, { opened = true })
                    }
                }
            }
        }
        val download = compose.onNodeWithText("508 MB")
        val note = compose.onNodeWithText("Check memory", useUnmergedTree = true)
        assertTrue(download.getUnclippedBoundsInRoot().top >= note.getUnclippedBoundsInRoot().bottom)
        compose.onNodeWithText(model.name).performClick()
        download.performClick()
        assertTrue(opened && picked)
    }
}
