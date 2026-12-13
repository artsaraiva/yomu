package com.yomu.app.ui.home

import android.content.res.Resources
import com.yomu.app.R
import com.yomu.app.ui.label
import com.yomu.core.SourceLanguage
import com.yomu.core.TargetLanguage

/** One bubble of a saved page: the source text Yomu read and what it became. */
data class RecentBubble(val original: String, val translated: String)

private val BUBBLE_START = Regex("""^\[[^\]]+] """)
private const val ARROW = " → "

/**
 * The bubbles of a saved page, which is stored as one `[id] source → translation` entry per bubble. A line that
 * opens no bubble continues the one before it, so source text or a translation with line breaks stays whole.
 */
fun recentBubbles(saved: String): List<RecentBubble> {
    val entries = mutableListOf<String>()
    saved.lines().forEach { line ->
        if (entries.isEmpty() || BUBBLE_START.containsMatchIn(line)) entries += line else entries[entries.lastIndex] += "\n$line"
    }
    return entries.map { entry ->
        val body = entry.replaceFirst(BUBBLE_START, "")
        if (ARROW in body) RecentBubble(body.substringBefore(ARROW), body.substringAfter(ARROW)) else RecentBubble("", entry)
    }
}

/**
 * Whether saved page [later] is the region [earlier] read again (#628): every bubble of [earlier] reads the same
 * source text in [later], in any order and whatever it became, and [later] has at most a quarter more bubbles. So [later]
 * in place of [earlier] loses none of its bubbles, and a page never takes the place of a box of a few of them. A bubble
 * read differently the second time makes them different pages. Text that isn't in the saved form never rereads anything.
 */
fun rereads(later: String, earlier: String): Boolean {
    val before = sourceText(earlier)
    val after = sourceText(later)
    if (before.isEmpty() || after.isEmpty()) return false
    val afterCounts = after.groupingBy { it }.eachCount()
    val allKept = before.groupingBy { it }.eachCount().all { (text, count) -> (afterCounts[text] ?: 0) >= count }
    return allKept && before.size * 5 >= after.size * 4
}

/** A saved page's source text, bubble by bubble; none when a bubble has none, as in text that isn't in the saved form. */
private fun sourceText(saved: String): List<String> =
    recentBubbles(saved).map { it.original }.takeIf { bubbles -> bubbles.none { it.isBlank() } }.orEmpty()

/** The translations of a saved page as one run of text, for a row that shows its first lines. */
fun recentPreview(saved: String): String = recentBubbles(saved).joinToString(" ") { it.translated.replace('\n', ' ') }

/**
 * A Recent row's small print: [time], the bubble count and the language pair [sourceLanguageCode] and
 * [targetLanguageCode] name, when Yomu knows the target language (ADR-0027).
 */
fun recentDetail(resources: Resources, time: String, bubbleCount: Int, sourceLanguageCode: String, targetLanguageCode: String): String =
    listOfNotNull(
        time,
        resources.getQuantityString(R.plurals.home_recent_bubbles, bubbleCount, bubbleCount),
        TargetLanguage.fromCode(targetLanguageCode)?.let { target ->
            resources.getString(
                R.string.home_recent_language_pair,
                resources.getString(SourceLanguage.fromCode(sourceLanguageCode).label),
                resources.getString(target.label)
            )
        }
    ).joinToString(" · ")

/** Today's count of saved pages, or null before the first, so Home shows no "0 pages today" over older pages (#631). */
fun pagesTodayLabel(resources: Resources, pages: Int): String? =
    if (pages == 0) null else resources.getQuantityString(R.plurals.home_pages_today, pages, pages)
