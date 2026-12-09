package com.yomu.app.overlay

import android.animation.ValueAnimator
import android.graphics.Color
import android.view.View
import com.yomu.app.ui.theme.DayPaper
import com.yomu.app.ui.theme.assertNear
import com.yomu.app.ui.theme.drawn
import com.yomu.app.ui.theme.over
import com.yomu.app.ui.theme.shadow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The capsule that carries the stage message out of the floating button (#552). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class ProgressCapsuleViewTest {
    private val capsule = ProgressCapsuleView(RuntimeEnvironment.getApplication())

    @After
    fun restoreAnimations() = setAnimationScale(1f)

    @Test
    fun `the capsule grows out of the button when it first shows`() {
        capsule.show("Finding text bubbles", step = 1)

        assertTrue(capsule.growing)
    }

    @Test
    fun `with animations off the capsule appears without motion`() {
        setAnimationScale(0f)

        capsule.show("Finding text bubbles", step = 1)

        assertEquals(View.VISIBLE, capsule.visibility)
        assertFalse(capsule.growing)
    }

    @Test
    fun `a later stage does not grow the capsule again`() {
        setAnimationScale(0f)
        capsule.show("Finding text bubbles", step = 1)
        setAnimationScale(1f)

        capsule.show("Reading Japanese text", step = 2)

        assertFalse(capsule.growing)
        assertEquals("Reading Japanese text. Step 2 of 3", capsule.contentDescription)
    }

    @Test
    fun `a hidden capsule stops growing`() {
        capsule.show("Finding text bubbles", step = 1)

        capsule.hide()

        assertEquals(View.GONE, capsule.visibility)
        assertFalse(capsule.growing)
    }

    @Test
    fun `the capsule never asks for more width than it is offered`() {
        capsule.show("Translating on your server", step = 3)

        assertTrue(capsule.sizeWithin(120).x <= 120)
    }

    @Test
    @Config(qualifiers = "xxhdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `the capsule casts the overlay's hard shadow along its far end and bottom, inside its own bounds`() {
        setAnimationScale(0f)
        capsule.show("Finding text bubbles", step = 1)
        val size = capsule.sizeWithin(2000)
        capsule.measure(View.MeasureSpec.makeMeasureSpec(size.x, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(size.y, View.MeasureSpec.EXACTLY))
        capsule.layout(0, 0, size.x, size.y)
        capsule.setBackgroundColor(Color.WHITE)

        val drawn = capsule.drawn()

        val shade = over(DayPaper.shadow, Color.WHITE)
        assertNear(shade, drawn.getPixel(size.x / 2, size.y - 1))
        assertNear(shade, drawn.getPixel(size.x - 1, size.y / 2))
        // The paper's outline ends where the shadow's 3 px start.
        assertNear(DayPaper.inkMuted, drawn.getPixel(size.x / 2, size.y - 4))
    }

    /** The system's "animator duration scale"; zero is what "Remove animations" sets. The setter is hidden from apps. */
    private fun setAnimationScale(scale: Float) {
        ValueAnimator::class.java.getMethod("setDurationScale", Float::class.javaPrimitiveType).invoke(null, scale)
    }
}
