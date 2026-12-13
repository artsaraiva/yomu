package com.yomu.app.ui.home

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RecentTextTest {
    private val resources = ApplicationProvider.getApplicationContext<Context>().resources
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
    fun `a page that reads the same Japanese again, in any order, rereads the earlier one`() {
        assertTrue(rereads("[4] い → Right.\n[3] あ → Oh.", "[0] あ → Ah.\n[1] い → Yes."))
    }

    @Test
    fun `a read that finds one more bubble in five rereads the earlier page`() {
        assertTrue(rereads("[0] あ → A\n[1] い → I\n[2] う → U\n[3] え → E\n[4] お → O", "[0] あ → A\n[1] い → I\n[2] う → U\n[3] え → E"))
    }

    @Test
    fun `a read that drops a bubble of the earlier page, or reads it differently, doesn't reread it`() {
        val page = "[0] あ → A\n[1] い → I\n[2] う → U\n[3] え → E\n[4] ほぉ → Huh"

        assertFalse(rereads("[0] あ → A\n[1] い → I\n[2] う → U\n[3] え → E", page))
        assertFalse(rereads("[0] あ → A\n[1] い → I\n[2] う → U\n[3] え → E\n[4] ほお → Huh", page))
    }

    @Test
    fun `a page with more than a quarter more bubbles doesn't reread a box of a few of them`() {
        assertFalse(rereads("[0] あ → Ah.\n[1] い → Yes.", "[0] あ → Ah."))
        assertFalse(rereads("[0] あ → A\n[1] い → I\n[2] う → U\n[3] え → E", "[0] あ → A\n[1] い → I\n[2] う → U"))
    }

    @Test
    fun `text that isn't in the saved form never rereads anything`() {
        assertFalse(rereads("Just some text", "Just some text"))
        assertFalse(rereads("[0]  → Hello", "[0]  → Hello"))
    }

    @Test
    fun `the row previews the translations alone, in reading order`() {
        assertEquals(
            "I told you not to open that door. It's too late.",
            recentPreview("[0] 開けるなと言っただろ → I told you not to open that door.\n[1] もう遅い → It's too late.")
        )
    }

    @Test
    fun `the row's detail line gives the time, the bubble count and the language pair`() {
        assertEquals("14:32 · 9 bubbles · Japanese → English", recentDetail(resources, "14:32", 9, "ja", "en"))
        assertEquals("14:30 · 1 bubble · Korean → English", recentDetail(resources, "14:30", 1, "ko", "en"))
        assertEquals("14:30 · 1 bubble · Japanese → Spanish", recentDetail(resources, "14:30", 1, "ja", "es"))
    }

    @Test
    fun `an unknown source code defaults to Japanese while an unknown target language is left off`() {
        assertEquals("14:32 · 9 bubbles · Japanese → English", recentDetail(resources, "14:32", 9, "xx", "en"))
        assertEquals("14:32 · 9 bubbles", recentDetail(resources, "14:32", 9, "ja", "xx"))
    }

    @Test
    fun `today's count reads as pages`() {
        assertEquals("12 pages today", pagesTodayLabel(resources, 12))
        assertEquals("1 page today", pagesTodayLabel(resources, 1))
    }

    @Test
    fun `no count shows before the first page of the day`() {
        assertNull(pagesTodayLabel(resources, 0))
    }
}
