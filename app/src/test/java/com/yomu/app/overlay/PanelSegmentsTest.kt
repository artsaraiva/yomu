package com.yomu.app.overlay

import android.graphics.drawable.ColorDrawable
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioButton
import com.yomu.app.ui.theme.DayPaper
import com.yomu.app.ui.theme.NightPaper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class PanelSegmentsTest {
    private val picked = mutableListOf<String>()
    private val segments = PanelSegments(RuntimeEnvironment.getApplication(), listOf("Fewer", "Default", "More"), { it }) { picked += it }

    private fun LinearLayout.segment(label: String): Button =
        (0 until childCount).map(::getChildAt).filterIsInstance<Button>().single { it.text.toString() == label }

    @Test
    fun `the chosen segment is inked in and the others are bare paper`() {
        val bar = segments.createView()

        segments.show("Default", DayPaper)

        val chosen = bar.segment("Default")
        assertTrue(chosen.isSelected)
        assertEquals(DayPaper.ink, (chosen.background as ColorDrawable).color)
        assertEquals(DayPaper.paperRaised, chosen.currentTextColor)
        val other = bar.segment("More")
        assertFalse(other.isSelected)
        assertNull(other.background)
        assertEquals(DayPaper.ink, other.currentTextColor)
    }

    @Test
    fun `no segment is chosen when the value is none of them`() {
        val bar = segments.createView()

        segments.show(null, NightPaper)

        assertTrue(listOf("Fewer", "Default", "More").none { bar.segment(it).isSelected })
    }

    @Test
    fun `a tap reports the segment and every segment is a finger tall`() {
        val bar = segments.createView()
        segments.show("Default", DayPaper)

        bar.segment("More").performClick()

        assertEquals(listOf("More"), picked)
        assertTrue(listOf("Fewer", "Default", "More").all { bar.segment(it).minimumHeight >= 48 })
    }

    /** The role the app's `PaperSegments` has, so TalkBack says "radio button, checked" and not just "button". */
    @Test
    fun `each segment is announced as a radio button, checked when chosen`() {
        val bar = segments.createView()
        segments.show("Default", DayPaper)

        val chosen = bar.segment("Default").createAccessibilityNodeInfo()
        val other = bar.segment("More").createAccessibilityNodeInfo()

        assertEquals(RadioButton::class.java.name, chosen.className)
        assertTrue(chosen.isCheckable)
        assertTrue(chosen.isChecked)
        assertEquals(RadioButton::class.java.name, other.className)
        assertFalse(other.isChecked)
    }
}
