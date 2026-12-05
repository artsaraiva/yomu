package com.yomu.app.ui.home

import android.icu.text.DateTimePatternGenerator
import com.yomu.app.db.entities.TranslationEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** A day of Recent: the [date] its [pages] were saved on, newest first. */
data class RecentDay(val date: LocalDate, val pages: List<TranslationEntity>)

/** Splits [translations], newest first, into the days they were saved on where the reader is, in [zone]. */
fun recentDays(translations: List<TranslationEntity>, zone: ZoneId): List<RecentDay> =
    translations.groupBy { Instant.ofEpochMilli(it.createdAt).atZone(zone).toLocalDate() }
        .map { (date, pages) -> RecentDay(date, pages) }

/**
 * A day's heading: Today or Yesterday as of [today], else its date in [locale]'s order, with the year only when it isn't
 * [today]'s.
 */
fun recentDayHeading(date: LocalDate, today: LocalDate, locale: Locale): String = when (date) {
    today -> "Today"
    today.minusDays(1) -> "Yesterday"
    else -> {
        val skeleton = if (date.year == today.year) "EEEEMMMMd" else "MMMMdyyyy"
        DateTimeFormatter.ofPattern(DateTimePatternGenerator.getInstance(locale).getBestPattern(skeleton), locale).format(date)
    }
}

/** How long before [now] a page saved today was saved: just now, then minutes, then hours. */
fun recentAgo(savedAt: Long, now: Long): String {
    // A page saved after now, as when the clock was set back, has only just been saved.
    val minutes = (now - savedAt).coerceAtLeast(0) / MINUTE_MS
    return when {
        minutes < 1 -> "Just now"
        minutes < MINUTES_PER_HOUR -> "$minutes min ago"
        else -> "${minutes / MINUTES_PER_HOUR} hr ago"
    }
}

internal const val MINUTE_MS = 60_000L
private const val MINUTES_PER_HOUR = 60
