package com.yomu.app.overlay

import android.graphics.Point
import android.graphics.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Where the box layer's instruction sits: clear of the bars, the cutout and the gesture areas (#618). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class RegionInstructionPlacementTest {
    private val margin = 16
    private val maxWidth = 360

    /** A capsule that wants 300 x 120 and gives way to the room it is offered. */
    private fun place(layer: Point, taken: Rect, wanted: Point = Point(300, 120)) =
        instructionFrame(layer, taken, margin, maxWidth) { room -> Point(minOf(room, wanted.x), wanted.y) }

    @Test
    fun `upright, the capsule sits under the status bar, centred`() {
        val frame = place(Point(1080, 2400), taken = Rect(0, 100, 0, 60))

        assertEquals(InstructionFrame(x = 390, y = 116, width = 300, height = 120), frame)
    }

    @Test
    fun `sideways, the capsule is centred between a cutout and the navigation bar`() {
        val frame = place(Point(2400, 1080), taken = Rect(130, 60, 90, 0))

        assertEquals(InstructionFrame(x = 1070, y = 76, width = 300, height = 120), frame)
    }

    @Test
    fun `a capsule that wants more than its widest is held to it`() {
        val frame = place(Point(1080, 2400), taken = Rect(0, 100, 0, 60), wanted = Point(5000, 120))

        assertEquals(360, frame.width)
        assertEquals(360, frame.x)
    }

    @Test
    fun `on a narrow screen the capsule keeps its margin from what the system takes`() {
        val frame = place(Point(320, 640), taken = Rect(40, 50, 40, 30), wanted = Point(5000, 120))

        assertEquals(InstructionFrame(x = 56, y = 66, width = 208, height = 120), frame)
    }

    @Test
    fun `the capsule never reaches what the system takes, upright or sideways`() {
        for (layer in listOf(Point(1080, 2400), Point(2400, 1080))) {
            for (taken in listOf(Rect(0, 100, 0, 60), Rect(130, 60, 0, 60), Rect(0, 60, 130, 60), Rect(90, 100, 90, 90))) {
                val frame = place(layer, taken, wanted = Point(5000, 5000))
                val at = "${layer.x}x${layer.y} with $taken taken"

                assertTrue(at, frame.x >= taken.left + margin && frame.x + frame.width <= layer.x - taken.right - margin)
                assertTrue(at, frame.y >= taken.top + margin && frame.y + frame.height <= layer.y - taken.bottom - margin)
            }
        }
    }
}
