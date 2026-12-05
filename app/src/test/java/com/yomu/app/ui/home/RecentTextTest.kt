package com.yomu.app.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentTextTest {
    @Test
    fun `a saved page reads back as its bubbles, Japanese beside translation`() {
        val saved = "[0] 開けるなと言っただろ → I told you not to open that door.\n[1] もう遅い → It's too late."

        assertEquals(
            listOf(RecentBubble("開けるなと言っただろ", "I told you not to open that door."), RecentBubble("もう遅い", "It's too late.")),
            recentBubbles(saved)
        )
    }

    @Test
    fun `a translation that runs over several lines stays in its bubble`() {
        assertEquals(
            listOf(RecentBubble("あ", "Ah.\nWait."), RecentBubble("い", "Yes.")),
            recentBubbles("[0] あ → Ah.\nWait.\n[1] い → Yes.")
        )
    }

    @Test
    fun `Japanese read over several lines stays in its bubble too`() {
        assertEquals(
            listOf(RecentBubble("開ける\nな", "Don't open it."), RecentBubble("い", "Yes.")),
            recentBubbles("[0] 開ける\nな → Don't open it.\n[1] い → Yes.")
        )
    }

    @Test
    fun `text that isn't in the saved form is shown as it is`() {
        assertEquals(listOf(RecentBubble("", "Just some text")), recentBubbles("Just some text"))
    }

    @Test
    fun `two saves that read the same Japanese are the same region, whatever it became and in any order`() {
        assertTrue(sameRegion("[0] あ → Ah.\n[1] い → Yes.", "[4] い → Right.\n[3] あ → Oh."))
    }

    @Test
    fun `a region read again is still the same region when one bubble in five drifts or goes missing`() {
        val page = "[0] あ → A\n[1] い → I\n[2] う → U\n[3] え → E\n[4] ほぉ → Huh"

        assertTrue(sameRegion(page, "[0] あ → A\n[1] い → I\n[2] う → U\n[3] え → E\n[4] ほお → Huh"))
        assertTrue(sameRegion(page, "[0] あ → A\n[1] い → I\n[2] う → U\n[3] え → E"))
    }

    @Test
    fun `saves that share less than four in five of their bubbles are different regions`() {
        assertFalse(sameRegion("[0] あ → Ah.\n[1] い → Yes.", "[0] あ → Ah.\n[1] う → Yes."))
        assertFalse(sameRegion("[0] あ → Ah.\n[1] い → Yes.", "[0] あ → Ah."))
        assertFalse(sameRegion("[0] あ → A\n[1] い → I\n[2] う → U", "[0] あ → A\n[1] い → I\n[2] お → O"))
    }

    @Test
    fun `text that isn't in the saved form is never the same region as anything`() {
        assertFalse(sameRegion("Just some text", "Just some text"))
        assertFalse(sameRegion("[0]  → Hello", "[0]  → Hello"))
    }

    @Test
    fun `a page can only be the same region as pages with close to as many bubbles`() {
        assertEquals(1..1, sameRegionBubbleCounts(1))
        assertEquals(2..2, sameRegionBubbleCounts(2))
        assertEquals(4..6, sameRegionBubbleCounts(5))
        assertEquals(13..20, sameRegionBubbleCounts(16))
    }

    @Test
    fun `the row previews the translations alone, in reading order`() {
        assertEquals(
            "I told you not to open that door. It's too late.",
            recentPreview("[0] 開けるなと言っただろ → I told you not to open that door.\n[1] もう遅い → It's too late.")
        )
    }

    @Test
    fun `the row's detail line gives the time, the bubble count and the language`() {
        assertEquals("14:32 · 9 bubbles · English", recentDetail("14:32", 9, "en"))
        assertEquals("14:30 · 1 bubble · Spanish", recentDetail("14:30", 1, "es"))
    }

    @Test
    fun `a language Yomu no longer knows is left off the detail line`() {
        assertEquals("14:32 · 9 bubbles", recentDetail("14:32", 9, "xx"))
    }

    @Test
    fun `today's count reads as pages`() {
        assertEquals("12 pages today", pagesTodayLabel(12))
        assertEquals("1 page today", pagesTodayLabel(1))
        assertEquals("0 pages today", pagesTodayLabel(0))
    }
}
