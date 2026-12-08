package com.yomu.app.ui.theme

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertRangeInfoEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Every slider is a [PaperSlider], whose thumb is flat paint rather than Material's shadowed one (#632). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h640dp-mdpi")
class PaperSliderTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private var value by mutableFloatStateOf(0f)
    private var released = 0

    @Test
    fun `a paper slider moves by its steps and says where it is`() {
        show()

        compose.onNodeWithTag(SLIDER).performSemanticsAction(SemanticsActions.SetProgress) { it(3f) }

        assertEquals(3f, value)
        assertEquals(1, released)
        compose.onNodeWithTag(SLIDER).assertRangeInfoEquals(ProgressBarRangeInfo(3f, 0f..4f, steps = 3))
    }

    @Test
    fun `the thumb is a flat ink disc where Material puts its thumb`() {
        show()

        // At a value of 0 the thumb's centre is 10 dp in from the start, on the slider's middle line; it is 20 dp across.
        val drawn = drawnSlider()
        assertEquals(DayPaper.controls.on, drawn.fromThumb(0, 0))
        assertEquals(DayPaper.paper, drawn.fromThumb(0, 13))
    }

    @Test
    fun `a faint ink halo shows round the thumb while it is dragged`() {
        show()
        // 15 dp above the thumb's centre: inside the halo, clear of the thumb and the track.
        assertEquals(DayPaper.paper, drawnSlider().fromThumb(0, -15))

        compose.onNodeWithTag(SLIDER).performTouchInput {
            down(Offset(10f, centerY))
            moveBy(Offset(30f, 0f))
        }

        val drawn = drawnSlider()
        assertNear(HALO, drawn.fromThumb(drawn.thumbCentre(), -15))
    }

    /** Material's ripple showed focus too; the halo stands in for it, so a keyboard or switch user sees the thumb. */
    @Test
    fun `the halo shows while the slider has focus`() {
        show()

        compose.onNodeWithTag(SLIDER).requestFocus()

        assertNear(HALO, drawnSlider().fromThumb(0, -15))
    }

    private fun show() {
        compose.setContent {
            YomuTheme {
                Box(Modifier.background(Color(DayPaper.paper)).padding(24.dp)) {
                    PaperSlider(value, { value = it }, 0f..4f, steps = 3, onValueChangeFinished = { released++ }, Modifier.width(200.dp).testTag(SLIDER))
                }
            }
        }
    }

    private fun drawnSlider(): Bitmap = compose.drawn(SLIDER, around = AROUND)

    /** The pixel [dx], [dy] dp from where the thumb sits at a value of 0, on the slider's middle line, at one pixel a dp. */
    private fun Bitmap.fromThumb(dx: Int, dy: Int): Int = getPixel(AROUND + 10 + dx, height / 2 + dy)

    /** How far the thumb's centre now is, in dp, from where it sits at a value of 0: its ink 6 dp below the track's line. */
    private fun Bitmap.thumbCentre(): Int {
        val ink = (-10..190).filter { fromThumb(it, 6) == DayPaper.controls.on }
        return (ink.first() + ink.last()) / 2
    }

    private companion object {
        const val SLIDER = "slider"
        const val AROUND = 16
        val HALO = over((DayPaper.controls.on and 0xFFFFFF) or (31 shl 24), DayPaper.paper)
    }
}
