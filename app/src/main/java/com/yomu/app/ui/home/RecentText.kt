package com.yomu.app.ui.home

import com.yomu.core.TargetLanguage

/** One bubble of a saved page: the Japanese Yomu read and what it became. */
data class RecentBubble(val original: String, val translated: String)

private val BUBBLE_START = Regex("""^\[[^\]]+] """)
private const val ARROW = " → "

/**
 * The bubbles of a saved page, which is stored as one `[id] Japanese → translation` entry per bubble. A line that
 * opens no bubble continues the one before it, so Japanese or a translation with line breaks stays whole.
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
 * Whether two saved pages are of the same region (#628): at least four in five of the larger one's bubbles read the same
 * Japanese in the other, in any order and whatever it became. Reading the same box again can drift by a character or
 * miss a bubble, so an exact match would keep both. Text that isn't in the saved form is never the same region.
 */
fun sameRegion(saved: String, other: String): Boolean {
    val mine = japanese(saved)
    val theirs = japanese(other)
    if (mine.isEmpty() || theirs.isEmpty()) return false
    val theirCounts = theirs.groupingBy { it }.eachCount()
    val shared = mine.groupingBy { it }.eachCount().entries.sumOf { (text, count) -> minOf(count, theirCounts[text] ?: 0) }
    return shared * 5 >= maxOf(mine.size, theirs.size) * 4
}

/**
 * The bubble counts a saved page can have and still be [sameRegion] as one with [bubbles]: from four fifths of it, rounded
 * up, to five fourths, rounded down.
 */
fun sameRegionBubbleCounts(bubbles: Int): IntRange = (bubbles * 4 + 4) / 5..bubbles * 5 / 4

/** A saved page's Japanese, bubble by bubble; none when a bubble has none, as in text that isn't in the saved form. */
private fun japanese(saved: String): List<String> =
    recentBubbles(saved).map { it.original }.takeIf { bubbles -> bubbles.none { it.isBlank() } }.orEmpty()

/** The translations of a saved page as one run of text, for a row that shows its first lines. */
fun recentPreview(saved: String): String = recentBubbles(saved).joinToString(" ") { it.translated.replace('\n', ' ') }

/** A Recent row's small print: [time], the bubble count and the language [languageCode] names, when Yomu knows it. */
fun recentDetail(time: String, bubbleCount: Int, languageCode: String): String = listOfNotNull(
    time,
    "$bubbleCount ${if (bubbleCount == 1) "bubble" else "bubbles"}",
    TargetLanguage.fromCode(languageCode)?.promptName
).joinToString(" · ")

fun pagesTodayLabel(pages: Int): String = "$pages ${if (pages == 1) "page" else "pages"} today"
