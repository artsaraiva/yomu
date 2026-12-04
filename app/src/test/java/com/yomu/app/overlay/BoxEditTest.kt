package com.yomu.app.overlay

import android.graphics.RectF
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A 1080 × 2400 screen at 2.75 density: 32 dp is 88 px, a 48 dp handle reaches 66 px from its corner, the slop is 22 px. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class BoxEditTest {

    private fun edit(box: RectF = RectF(200f, 600f, 700f, 1100f)) =
        BoxEdit(box, screen = RectF(0f, 0f, 1080f, 2400f), minSide = 88f, reach = 66f, slop = 22f)

    private fun BoxEdit.drag(fromX: Float, fromY: Float, toX: Float, toY: Float): Boolean {
        down(fromX, fromY)
        move((fromX + toX) / 2, (fromY + toY) / 2)
        move(toX, toY)
        return up(toX, toY)
    }

    @Test
    fun `a drag inside the box moves it, keeping its size`() {
        val edit = edit()

        edit.drag(450f, 850f, 550f, 700f)

        assertEquals(RectF(300f, 450f, 800f, 950f), edit.box)
    }

    @Test
    fun `a moved box stops at the screen's edge, keeping its size`() {
        val edit = edit()

        edit.drag(450f, 850f, -500f, 3000f)

        assertEquals(RectF(0f, 1900f, 500f, 2400f), edit.box)
    }

    /** The handle reaches past the box, so a corner is grabbed from just outside it too. */
    @Test
    fun `a drag on a corner resizes the box from it, the opposite corner staying put`() {
        val topLeft = edit()
        val bottomRight = edit()

        topLeft.drag(180f, 580f, 80f, 480f)
        bottomRight.drag(690f, 1090f, 990f, 1190f)

        assertEquals(RectF(100f, 500f, 700f, 1100f), topLeft.box)
        assertEquals(RectF(200f, 600f, 1000f, 1200f), bottomRight.box)
    }

    /** A box under 32 dp a side is no box (#575), so a corner dragged past the one opposite stops short of it. */
    @Test
    fun `a resize stops at 32 dp a side and at the screen's edge`() {
        val shrunk = edit()
        val grown = edit()

        shrunk.drag(700f, 1100f, 100f, 300f)
        grown.drag(200f, 600f, -300f, -300f)

        assertEquals(RectF(200f, 600f, 288f, 688f), shrunk.box)
        assertEquals(RectF(0f, 0f, 700f, 1100f), grown.box)
    }

    /** Four 48 dp handles would cover a 32 dp box whole, leaving nowhere to grab it to move it. */
    @Test
    fun `the middle of the smallest box still moves it`() {
        val edit = edit(RectF(200f, 600f, 288f, 688f))

        edit.drag(244f, 644f, 344f, 744f)

        assertEquals(RectF(300f, 700f, 388f, 788f), edit.box)
    }

    /** A finger shakes a little on any tap, so a touch that stays within the slop moves nothing. */
    @Test
    fun `a tap outside the box finishes the edit, and a tap inside leaves the box where it was`() {
        val edit = edit()

        assertFalse(edit.drag(450f, 850f, 460f, 860f))
        assertEquals(RectF(200f, 600f, 700f, 1100f), edit.box)
        assertTrue(edit.drag(900f, 300f, 905f, 310f))
        assertEquals(RectF(200f, 600f, 700f, 1100f), edit.box)
    }

    /** As on the box layer before any box is kept, so a box far off is redrawn rather than dragged across the page. */
    @Test
    fun `a drag outside the box draws a fresh one in its place, cut to the screen`() {
        val edit = edit()

        assertFalse(edit.drag(600f, 2000f, 1200f, 1500f))

        assertEquals(RectF(600f, 1500f, 1080f, 2000f), edit.box)
    }

    /** Before Android 11 the layer can leave out a cutout the kept box reaches into, so the box can start wider than it. */
    @Test
    fun `a box reaching past the screen is cut to it, and still moves and resizes`() {
        val wide = edit(RectF(-100f, 600f, 1200f, 1100f))
        val narrow = edit(RectF(-200f, 600f, 30f, 1100f))

        wide.drag(500f, 850f, 500f, 950f)
        narrow.drag(0f, 600f, 40f, 500f)

        assertEquals(RectF(0f, 700f, 1080f, 1200f), wide.box)
        assertEquals(RectF(0f, 500f, 30f, 1100f), narrow.box)
    }

    @Test
    fun `a fresh box under 32 dp on either side leaves the box as it was`() {
        val edit = edit()

        edit.drag(100f, 1500f, 187f, 2000f)

        assertEquals(RectF(200f, 600f, 700f, 1100f), edit.box)
    }
}
