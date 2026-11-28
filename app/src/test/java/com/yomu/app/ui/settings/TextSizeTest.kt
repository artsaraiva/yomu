package com.yomu.app.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class TextSizeTest {
    @Test
    fun `a step moves the text size by ten percent`() {
        assertEquals(1.1f, TextSize.step(1.0f, up = true), 0.0001f)
        assertEquals(0.9f, TextSize.step(1.0f, up = false), 0.0001f)
    }

    @Test
    fun `the size stops at fifty and two hundred percent`() {
        assertEquals(0.5f, TextSize.step(0.5f, up = false), 0.0001f)
        assertEquals(2.0f, TextSize.step(2.0f, up = true), 0.0001f)
    }

    @Test
    fun `a size between steps, from the old slider or float drift, lands on a step`() {
        assertEquals(1.3f, TextSize.step(1.1999f, up = true), 0.0001f)
        assertEquals(1.2f, TextSize.step(1.2999f, up = false), 0.0001f)
    }

    @Test
    fun `the label reads as a whole percentage`() {
        assertEquals("120%", TextSize.label(1.2f))
        assertEquals("70%", TextSize.label(0.7f))
    }

    @Test
    fun `each end says it can step no further`() {
        assertEquals(false, TextSize.canStep(0.5f, up = false))
        assertEquals(true, TextSize.canStep(0.5f, up = true))
        assertEquals(false, TextSize.canStep(2.0f, up = true))
    }
}
