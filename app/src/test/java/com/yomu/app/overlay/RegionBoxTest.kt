package com.yomu.app.overlay

import android.graphics.PointF
import android.graphics.RectF
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The phone is 1080 × 2400 at 2.75 density, so 32 dp is 88 px. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class RegionBoxTest {

    private fun box(start: PointF, end: PointF, scale: Float = 1f) =
        RegionBox.inCapture(start, end, scaleX = scale, scaleY = scale, frameWidth = 1080, frameHeight = 2400, density = 2.75f)

    @Test
    fun `a drag in either direction gives the same box`() {
        val downRight = box(PointF(200f, 600f), PointF(700f, 1100f))
        val upLeft = box(PointF(700f, 1100f), PointF(200f, 600f))
        val upRight = box(PointF(200f, 1100f), PointF(700f, 600f))

        assertEquals(RectF(200f, 600f, 700f, 1100f), downRight)
        assertEquals(downRight, upLeft)
        assertEquals(downRight, upRight)
    }

    @Test
    fun `a box on a display twice the capture's size is halved`() {
        assertEquals(RectF(100f, 300f, 350f, 550f), box(PointF(200f, 600f), PointF(700f, 1100f), scale = 2f))
    }

    @Test
    fun `a box is grown to whole capture pixels, so its crop starts where it does`() {
        assertEquals(RectF(200f, 600f, 701f, 1101f), box(PointF(200.4f, 600.6f), PointF(700.2f, 1100.5f)))
    }

    @Test
    fun `a box dragged past the frame's edge stops at it`() {
        assertEquals(RectF(900f, 2300f, 1080f, 2400f), box(PointF(900f, 2300f), PointF(1200f, 2600f)))
        assertEquals(RectF(0f, 0f, 300f, 300f), box(PointF(-40f, -40f), PointF(300f, 300f)))
    }

    @Test
    fun `a box under 32 dp on either side, or a tap, is no box`() {
        assertNull(box(PointF(200f, 600f), PointF(287f, 1100f)))
        assertNull(box(PointF(200f, 600f), PointF(700f, 687f)))
        assertNull(box(PointF(200f, 600f), PointF(200f, 600f)))
        assertNotNull(box(PointF(200f, 600f), PointF(288f, 688f)))
    }

    /** Only the part inside the frame is read, so it is what must be big enough. */
    @Test
    fun `a box that leaves under 32 dp inside the frame is no box`() {
        assertNull(box(PointF(1000f, 600f), PointF(1300f, 1100f)))
    }
}
