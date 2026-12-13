package com.yomu.app.ui.home

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.yomu.app.db.entities.TranslationEntity
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

/** Robolectric for the headings, whose date patterns come from Android's locale data. */
@RunWith(RobolectricTestRunner::class)
class RecentDaysTest {
    private val resources = ApplicationProvider.getApplicationContext<Context>().resources
    private val lisbon = ZoneId.of("Europe/Lisbon")
    private val tokyo = ZoneId.of("Asia/Tokyo")
    private val saoPaulo = ZoneId.of("America/Sao_Paulo")
    private val now = 1_800_000_000_000L

    private fun page(id: Long, savedAt: ZonedDateTime) = TranslationEntity(
        id = id, sourceImagePath = "", translatedText = "[0] あ → Ah.", sourceLanguage = "ja", targetLanguage = "en",
        bubbleCount = 1, translationTimeMs = 10L, createdAt = savedAt.toInstant().toEpochMilli()
    )

    private fun at(zone: ZoneId, month: Int, day: Int, hour: Int, minute: Int = 0) =
        ZonedDateTime.of(2026, month, day, hour, minute, 0, 0, zone)

    @Test
    fun `pages are grouped by the day they were saved on, newest day first, each day newest first`() {
        val pages = listOf(
            page(4, at(lisbon, 12, 5, 18)),
            page(3, at(lisbon, 12, 5, 9)),
            page(2, at(lisbon, 12, 3, 22)),
            page(1, at(lisbon, 11, 28, 8))
        )

        assertEquals(
            listOf(
                RecentDay(LocalDate.of(2026, 12, 5), pages.subList(0, 2)),
                RecentDay(LocalDate.of(2026, 12, 3), listOf(pages[2])),
                RecentDay(LocalDate.of(2026, 11, 28), listOf(pages[3]))
            ),
            recentDays(pages, lisbon)
        )
    }

    @Test
    fun `a page saved just after midnight and one just before fall on different days`() {
        val pages = listOf(page(2, at(lisbon, 12, 5, 0, 1)), page(1, at(lisbon, 12, 4, 23, 59)))

        assertEquals(listOf(LocalDate.of(2026, 12, 5), LocalDate.of(2026, 12, 4)), recentDays(pages, lisbon).map { it.date })
    }

    @Test
    fun `a page falls on the day it was where the reader is`() {
        // 01:30 on the 5th in Tokyo is 13:30 on the 4th in São Paulo, the same day as the page before it.
        val pages = listOf(page(2, at(tokyo, 12, 5, 1, 30)), page(1, at(tokyo, 12, 4, 20)))

        assertEquals(listOf(LocalDate.of(2026, 12, 5), LocalDate.of(2026, 12, 4)), recentDays(pages, tokyo).map { it.date })
        assertEquals(listOf(LocalDate.of(2026, 12, 4)), recentDays(pages, saoPaulo).map { it.date })
    }

    @Test
    fun `no pages make no days`() {
        assertEquals(emptyList<RecentDay>(), recentDays(emptyList(), lisbon))
    }

    @Test
    fun `today and yesterday are named, and an earlier day this year is dated without its year`() {
        val today = LocalDate.of(2026, 12, 5)

        assertEquals("Today", recentDayHeading(resources, today, today, Locale.US))
        assertEquals("Yesterday", recentDayHeading(resources, LocalDate.of(2026, 12, 4), today, Locale.US))
        assertEquals("Wednesday, December 2", recentDayHeading(resources, LocalDate.of(2026, 12, 2), today, Locale.US))
        assertEquals("Wednesday 2 December", recentDayHeading(resources, LocalDate.of(2026, 12, 2), today, Locale.UK))
    }

    @Test
    fun `yesterday is named across the new year, and a day in an earlier year carries its year`() {
        assertEquals("Yesterday", recentDayHeading(resources, LocalDate.of(2025, 12, 31), LocalDate.of(2026, 1, 1), Locale.US))
        assertEquals("December 30, 2025", recentDayHeading(resources, LocalDate.of(2025, 12, 30), LocalDate.of(2026, 1, 1), Locale.US))
    }

    @Test
    fun `a page saved today says how long ago, in minutes and then hours`() {
        assertEquals("Just now", recentAgo(resources, now - 59_000, now))
        assertEquals("1 min ago", recentAgo(resources, now - 60_000, now))
        assertEquals("59 min ago", recentAgo(resources, now - 59 * 60_000 - 59_000, now))
        assertEquals("1 hr ago", recentAgo(resources, now - 60 * 60_000, now))
        assertEquals("5 hr ago", recentAgo(resources, now - 5 * 3_600_000 - 59 * 60_000, now))
    }

    @Test
    fun `a page saved after now, as when the clock was set back, reads as just now`() {
        assertEquals("Just now", recentAgo(resources, now + 120_000, now))
    }
}
